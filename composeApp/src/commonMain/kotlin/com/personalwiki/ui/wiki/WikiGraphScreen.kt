package com.personalwiki.ui.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalwiki.ui.components.AppBadge
import com.personalwiki.ui.components.AppIcon
import com.personalwiki.ui.components.AppIconKind
import com.personalwiki.ui.components.Hairline
import com.personalwiki.ui.components.IconAction
import com.personalwiki.ui.components.SectionHeader
import com.personalwiki.ui.components.StatPill
import com.personalwiki.ui.theme.Radius
import com.personalwiki.ui.theme.Spacing
import com.personalwiki.wiki.ReferenceType
import com.personalwiki.wiki.SourceKind
import com.personalwiki.wiki.WikiGraph
import com.personalwiki.wiki.WikiNode
import com.personalwiki.wiki.WikiRepository
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 引用图谱：页面与源文件同图，边为脚注引用 / 跨页链接。
 *
 * 移动端不引入力导向库——节点通常在 10 个量级，固定圆环布局已经足够看清结构；
 * 边的透明度与宽度按「脚注引用 > 跨页链接」区分，节点大小按度数（连接的边数）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiGraphScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val graph by repository.observeGraph().collectAsState()
    val scheme = MaterialTheme.colorScheme
    val wikiColor = scheme.primary
    val sourceColor = scheme.tertiary

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = { Text("引用图谱", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = { IconAction(kind = AppIconKind.Back, onClick = onBack) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Spacing.screenHorizontal,
                end = Spacing.screenHorizontal,
                top = Spacing.sm,
                bottom = Spacing.xxl
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(Radius.card),
                    color = scheme.surface
                ) {
                    GraphCanvas(
                        graph = graph,
                        wikiColor = wikiColor,
                        sourceColor = sourceColor,
                        surface = scheme.surface
                    )
                }
            }
            item {
                GraphSummary(graph = graph, wikiColor = wikiColor, sourceColor = sourceColor)
            }
            item {
                SectionHeader(title = "节点", count = graph.nodes.size)
            }
            items(graph.nodes, key = { it.id }) { node -> GraphNodeRow(node, onOpenPage) }
        }
    }
}

@Composable
private fun GraphCanvas(
    graph: WikiGraph,
    wikiColor: Color,
    sourceColor: Color,
    surface: Color
) {
    val nodes = remember(graph) { graph.nodes }
    val degrees = remember(graph) {
        graph.nodes.associate { node ->
            node.id to (graph.edges.count { it.sourceId == node.id || it.targetId == node.id })
        }
    }
    val maxDegree = remember(degrees) { (degrees.values.maxOrNull() ?: 1).coerceAtLeast(1) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .padding(Spacing.lg)
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = (minOf(size.width, size.height) / 2f) - 22.dp.toPx()
        val wikiNodes = nodes.filter { it.sourceKind == SourceKind.Wiki }
        val sourceNodes = nodes.filter { it.sourceKind == SourceKind.Source }

        fun positions(group: List<WikiNode>, offset: Float): Map<String, Offset> =
            group.mapIndexed { index, node ->
                val angle = (index.toFloat() / group.size.coerceAtLeast(1)) * 2 * PI + offset
                node.id to Offset(
                    x = center.x + (radius * cos(angle)).toFloat(),
                    y = center.y + (radius * sin(angle)).toFloat()
                )
            }.toMap()

        // 页面在内环、源文件在外环：内环小半径，外环大半径
        val inner = positions(wikiNodes, -PI.toFloat() / 2f)
            .mapValues { (_, p) ->
                Offset(center.x + (p.x - center.x) * 0.62f, center.y + (p.y - center.y) * 0.62f)
            }
        val outer = positions(sourceNodes, -PI.toFloat() / 2f + 0.4f)
            .mapValues { (_, p) ->
                Offset(center.x + (p.x - center.x) * 1.0f, center.y + (p.y - center.y) * 1.0f)
            }
        val positions = inner + outer

        graph.edges.forEach { edge ->
            val from = positions[edge.sourceId] ?: return@forEach
            val to = positions[edge.targetId] ?: return@forEach
            val isCitation = edge.type == ReferenceType.Citation
            val mid = Offset((from.x + to.x) / 2f, (from.y + to.y) / 2f)
            // 对中点做一点偏移，得到轻微的弧线，避免边挤在圆心
            val normal = Offset(-(to.y - from.y), to.x - from.x)
            val length = kotlin.math.sqrt(normal.x * normal.x + normal.y * normal.y)
                .coerceAtLeast(1f)
            val bend = if (isCitation) 0.14f else 0.24f
            val control = Offset(
                mid.x + normal.x / length * size.minDimension * bend,
                mid.y + normal.y / length * size.minDimension * bend
            )
            val path = Path().apply {
                moveTo(from.x, from.y)
                quadraticTo(control.x, control.y, to.x, to.y)
            }
            drawPath(
                path = path,
                color = if (isCitation) {
                    lerp(wikiColor, surface, 0.45f)
                } else {
                    lerp(wikiColor, surface, 0.72f).copy(alpha = 0.55f)
                },
                style = Stroke(width = if (isCitation) 1.6.dp.toPx() else 1.0.dp.toPx())
            )
        }

        nodes.forEach { node ->
            val position = positions[node.id] ?: return@forEach
            val degree = degrees[node.id] ?: 0
            val base = 4.5.dp.toPx()
            val nodeRadius = base + (degree.toFloat() / maxDegree) * 3.5.dp.toPx()
            val color = if (node.sourceKind == SourceKind.Source) sourceColor else wikiColor
            // 光晕：让高连接度节点更醒目
            drawCircle(
                color = color.copy(alpha = 0.18f),
                radius = nodeRadius * 2.3f,
                center = position
            )
            drawCircle(color = color, radius = nodeRadius, center = position)
            if (node.sourceKind == SourceKind.Wiki) {
                drawCircle(
                    color = surface.copy(alpha = 0.9f),
                    radius = nodeRadius,
                    center = position,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun GraphSummary(graph: WikiGraph, wikiColor: Color, sourceColor: Color) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                LegendDot("页面", wikiColor)
                LegendDot("源文件", sourceColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                AppBadge(text = "${graph.nodes.size} 节点")
                AppBadge(
                    text = "${graph.edges.size} 边",
                    container = scheme.secondaryContainer,
                    content = scheme.onSecondaryContainer
                )
                if (graph.dangling.isNotEmpty()) {
                    AppBadge(
                        text = "${graph.dangling.size} 悬空",
                        container = scheme.errorContainer,
                        content = scheme.onErrorContainer
                    )
                }
            }
            Hairline()
            Text(
                text = "边越粗表示脚注引用（带页码），越细越淡是跨页链接；" +
                    "节点大小按连接数缩放。",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GraphNodeRow(node: WikiNode, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isWiki = node.sourceKind == SourceKind.Wiki
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .clickable(enabled = isWiki) { onOpenPage(node.path) },
        shape = RoundedCornerShape(Radius.md),
        color = scheme.surface
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (isWiki) scheme.primary else scheme.tertiary)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isWiki) node.path else "源文件 · ${node.path}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppBadge(
                text = if (isWiki) "页面" else "源",
                container = if (isWiki) scheme.primaryContainer else scheme.tertiaryContainer,
                content = if (isWiki) scheme.onPrimaryContainer else scheme.onTertiaryContainer
            )
            if (isWiki) {
                AppIcon(
                    kind = AppIconKind.Forward,
                    size = 12.dp,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            } else {
                Spacer(modifier = Modifier.size(12.dp))
            }
        }
    }
}
