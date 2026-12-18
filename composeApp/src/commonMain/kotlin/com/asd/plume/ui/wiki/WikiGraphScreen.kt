package com.asd.plume.ui.wiki

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppCard
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.Hairline
import com.asd.plume.ui.components.IconAction
import com.asd.plume.ui.components.SectionHeader
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.theme.pressableClick
import com.asd.plume.wiki.SourceKind
import com.asd.plume.wiki.WikiGraph
import com.asd.plume.wiki.WikiNode
import com.asd.plume.wiki.WikiRepository

/**
 * 引用图谱：页面与源文件同图，边为脚注引用 / 跨页链接。
 *
 * v6：顶部换成可拖拽旋转的小型 3D 知识网络（页面 + 源文件全在球面上），
 * 节点名称常显，悬停高亮、点击在右侧（窄屏在下方）展开节点对应的文档信息，
 * 右上角有全屏按钮可进入沉浸式大图。下方保留汇总卡与节点列表作为可检索的清单。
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
    var selectedId by remember { mutableStateOf<String?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    val selected = graph.nodes.firstOrNull { it.id == selectedId }

    if (fullscreen) {
        GraphFullscreen(
            graph = graph,
            selected = selected,
            onSelect = { selectedId = it?.id },
            onExit = { fullscreen = false },
            onOpenPage = { path ->
                fullscreen = false
                onOpenPage(path)
            }
        )
        return
    }

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = { Text(I18n.t("引用图谱", "Citation Graph"), style = MaterialTheme.typography.headlineSmall) },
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
                GraphCard(
                    graph = graph,
                    selected = selected,
                    onSelect = { selectedId = it?.id },
                    onFullscreen = { fullscreen = true },
                    onOpenPage = onOpenPage
                )
            }
            item {
                GraphSummary(graph = graph)
            }
            item {
                SectionHeader(title = I18n.t("节点", "Nodes"), count = graph.nodes.size)
            }
            items(graph.nodes, key = { it.id }) { node ->
                GraphNodeRow(
                    node = node,
                    selected = node.id == selectedId,
                    onSelect = { selectedId = if (selectedId == node.id) null else node.id },
                    onOpenPage = onOpenPage
                )
            }
        }
    }
}

@Composable
private fun GraphCard(
    graph: WikiGraph,
    selected: WikiNode?,
    onSelect: (WikiNode?) -> Unit,
    onFullscreen: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.md, end = Spacing.sm, top = Spacing.sm, bottom = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = I18n.t("3D 知识网络", "3D Knowledge Network"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = I18n.t("拖动旋转 · 点击节点查看文档信息", "Drag to rotate · click a node for its document"),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LegendDot(label = I18n.t("页面", "Page"), color = NetworkColors.page, dark = false)
                LegendDot(label = I18n.t("源文件", "Source"), color = NetworkColors.source, dark = false)
                FullscreenButton(onClick = onFullscreen)
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.sm, end = Spacing.sm, bottom = Spacing.sm)
            ) {
                val wide = maxWidth >= 700.dp
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        WikiNetwork3D(
                            graph = graph,
                            modifier = Modifier
                                .weight(1f)
                                .height(380.dp),
                            selectedId = selected?.id,
                            onSelect = onSelect
                        )
                        NodeDetailPanel(
                            node = selected,
                            graph = graph,
                            onOpenPage = { onOpenPage(it) },
                            modifier = Modifier
                                .width(248.dp)
                                .height(380.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        WikiNetwork3D(
                            graph = graph,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(310.dp),
                            selectedId = selected?.id,
                            onSelect = onSelect
                        )
                        if (selected != null) {
                            NodeDetailPanel(
                                node = selected,
                                graph = graph,
                                onOpenPage = { onOpenPage(it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 320.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 全屏 3D 视图：同一套渲染铺满内容区，顶部浮一条退出条，选中节点时右侧浮一张纸卡详情。 */
@Composable
private fun GraphFullscreen(
    graph: WikiGraph,
    selected: WikiNode?,
    onSelect: (WikiNode?) -> Unit,
    onExit: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070914))
    ) {
        WikiNetwork3D(
            graph = graph,
            modifier = Modifier.fillMaxSize(),
            selectedId = selected?.id,
            onSelect = onSelect,
            fullscreen = true
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable { onExit() }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppIcon(kind = AppIconKind.Back, size = 14.dp, tint = Color.White)
                Text(
                    text = I18n.t("退出全屏", "Exit fullscreen"),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = I18n.t("引用图谱 · 3D 知识网络", "Citation Graph · 3D Knowledge Network"),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = I18n.t("${graph.nodes.size} 个节点 · ${graph.edges.size} 条引用边 · 拖动旋转，点击节点查看详情", "${graph.nodes.size} nodes · ${graph.edges.size} citation edges · drag to rotate, click a node for details"),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            LegendDot(label = I18n.t("页面", "Page"), color = NetworkColors.page, dark = true)
            LegendDot(label = I18n.t("源文件", "Source"), color = NetworkColors.source, dark = true)
        }

        if (selected != null) {
            NodeDetailPanel(
                node = selected,
                graph = graph,
                onOpenPage = { path ->
                    onExit()
                    onOpenPage(path)
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp)
                    .width(288.dp)
                    .heightIn(max = 560.dp)
            )
        }
    }
}

@Composable
private fun FullscreenButton(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(scheme.surfaceContainerHigh)
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        AppIcon(kind = AppIconKind.Expand, size = 12.dp, tint = scheme.onSurfaceVariant)
        Text(
            text = I18n.t("全屏", "Fullscreen"),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurface
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NodeDetailPanel(
    node: WikiNode?,
    graph: WikiGraph,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = I18n.t("节点信息", "Node info"),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = scheme.onSurfaceVariant
            )
            if (node == null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = I18n.t("点击星图里的任意节点，查看它对应的文档、分类与引用关系。", "Click any node in the map to see its document, kind and citations."),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = I18n.t("${graph.nodes.size} 个节点 · ${graph.edges.size} 条边", "${graph.nodes.size} nodes · ${graph.edges.size} edges"),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            } else {
                val isWiki = node.sourceKind == SourceKind.Wiki
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppBadge(
                        text = if (isWiki) I18n.t("页面", "Page") else I18n.t("源文件", "Source"),
                        container = if (isWiki) scheme.primaryContainer else scheme.secondaryContainer,
                        content = if (isWiki) scheme.onPrimaryContainer else scheme.onSecondaryContainer
                    )
                    node.pageKind?.let { kind ->
                        AppBadge(
                            text = kind.label,
                            container = scheme.surfaceContainerHigh,
                            content = scheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = node.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = node.path,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (node.description.isNotBlank()) {
                    Text(
                        text = node.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (node.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        node.tags.take(4).forEach { tag ->
                            AppBadge(
                                text = "#$tag",
                                container = scheme.secondaryContainer,
                                content = scheme.onSecondaryContainer
                            )
                        }
                    }
                }
                val outCount = graph.edges.count { it.sourceId == node.id }
                val inCount = graph.edges.count { it.targetId == node.id }
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    StatCell(label = I18n.t("引用", "Citations"), value = outCount)
                    StatCell(label = I18n.t("被引用", "Backlinks"), value = inCount)
                }
                Spacer(modifier = Modifier.weight(1f))
                if (isWiki) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(scheme.primary)
                            .clickable { onOpenPage(node.path) }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = I18n.t("打开文档", "Open document"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onPrimary
                        )
                        AppIcon(kind = AppIconKind.Forward, size = 12.dp, tint = scheme.onPrimary)
                    }
                } else {
                    Text(
                        text = I18n.t("源文件节点没有可打开的页面", "Source nodes have no page to open"),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GraphSummary(graph: WikiGraph) {
    val scheme = MaterialTheme.colorScheme
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                LegendDot(label = I18n.t("页面", "Page"), color = NetworkColors.page, dark = false)
                LegendDot(label = I18n.t("源文件", "Source"), color = NetworkColors.source, dark = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                AppBadge(text = I18n.t("${graph.nodes.size} 节点", "${graph.nodes.size} nodes"))
                AppBadge(
                    text = I18n.t("${graph.edges.size} 边", "${graph.edges.size} edges"),
                    container = scheme.secondaryContainer,
                    content = scheme.onSecondaryContainer
                )
                if (graph.dangling.isNotEmpty()) {
                    AppBadge(
                        text = I18n.t("${graph.dangling.size} 悬空", "${graph.dangling.size} dangling"),
                        container = scheme.errorContainer,
                        content = scheme.onErrorContainer
                    )
                }
            }
            Hairline()
            Text(
                text = I18n.t("边越粗表示脚注引用（带页码），越细越淡是跨页链接；", "Thicker edges are footnote citations (with page numbers); thinner, fainter ones are cross-page links; ") +
                    I18n.t("节点大小按连接数缩放。", "Node size scales with the number of connections."),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color, dark: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (dark) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GraphNodeRow(
    node: WikiNode,
    selected: Boolean,
    onSelect: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isWiki = node.sourceKind == SourceKind.Wiki
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            // 源文件节点不可点（enabled = false）：不响应、也不下沉，避免「看起来能点」的假反馈
            .pressableClick(RoundedCornerShape(Radius.md), enabled = isWiki) { onOpenPage(node.path) },
        shape = RoundedCornerShape(Radius.md),
        color = if (selected) scheme.surfaceContainerLow else scheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) NetworkColors.page.copy(alpha = 0.75f) else scheme.outlineVariant
        )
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
                    .background(networkNodeColor(node))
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
                    text = if (isWiki) node.path else I18n.t("源文件 · ${node.path}", "Source · ${node.path}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AppBadge(
                text = if (isWiki) I18n.t("页面", "Page") else I18n.t("源", "SRC"),
                container = if (isWiki) scheme.primaryContainer else scheme.secondaryContainer,
                content = if (isWiki) scheme.onPrimaryContainer else scheme.onSecondaryContainer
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
