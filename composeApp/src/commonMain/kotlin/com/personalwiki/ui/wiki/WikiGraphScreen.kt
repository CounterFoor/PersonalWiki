package com.personalwiki.ui.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.personalwiki.wiki.SourceKind
import com.personalwiki.wiki.WikiGraph
import com.personalwiki.wiki.WikiNode
import com.personalwiki.wiki.WikiRepository
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 引用图谱：页面与源文件同图，边为脚注引用/跨页链接。
 * 移动端不引入力导向库，用固定圆环布局——节点少时足够看清结构。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiGraphScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val graph by repository.observeGraph().collectAsState()
    val wikiColor = MaterialTheme.colorScheme.primary
    val sourceColor = MaterialTheme.colorScheme.tertiary

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("引用图谱") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    GraphCanvas(graph = graph, wikiColor = wikiColor, sourceColor = sourceColor)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LegendDot("页面", wikiColor)
                    LegendDot("源文件", sourceColor)
                    Text(
                        text = "${graph.nodes.size} 节点 · ${graph.edges.size} 边" +
                            if (graph.dangling.isNotEmpty()) " · ${graph.dangling.size} 悬空" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                Text("节点", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            items(graph.nodes, key = { it.id }) { node -> GraphNodeRow(node, onOpenPage) }
        }
    }
}

@Composable
private fun GraphCanvas(graph: WikiGraph, wikiColor: Color, sourceColor: Color) {
    val nodes = remember(graph) { graph.nodes }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(300.dp)
            .padding(12.dp)
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = (minOf(size.width, size.height) / 2f) - 18.dp.toPx()
        val count = nodes.size.coerceAtLeast(1)
        val positions = nodes.mapIndexed { index, node ->
            val angle = if (node.sourceKind == SourceKind.Source) {
                (index.toDouble() / count) * 2 * PI
            } else {
                (index.toDouble() / count) * 2 * PI + 0.35
            }
            node.id to Offset(
                x = center.x + (radius * cos(angle)).toFloat(),
                y = center.y + (radius * sin(angle)).toFloat()
            )
        }.toMap()

        for (edge in graph.edges) {
            val from = positions[edge.sourceId] ?: continue
            val to = positions[edge.targetId] ?: continue
            drawLine(
                color = wikiColor.copy(alpha = 0.25f),
                start = from,
                end = to,
                strokeWidth = 1.5f
            )
        }

        for (node in nodes) {
            val position = positions[node.id] ?: continue
            val isSource = node.sourceKind == SourceKind.Source
            val nodeRadius = if (node.pageKind == com.personalwiki.wiki.PageKind.Overview) 9.dp.toPx() else 6.dp.toPx()
            drawCircle(
                color = if (isSource) sourceColor.copy(alpha = 0.8f) else wikiColor.copy(alpha = 0.85f),
                radius = nodeRadius,
                center = position
            )
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("●", color = color, style = MaterialTheme.typography.labelSmall)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun GraphNodeRow(node: WikiNode, onOpenPage: (String) -> Unit) {
    val isWiki = node.sourceKind == SourceKind.Wiki
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isWiki) Modifier.clickable { onOpenPage(node.path) } else Modifier)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(node.title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (isWiki) node.path else "源文件 · ${node.tags.joinToString(" ") { "#$it" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
