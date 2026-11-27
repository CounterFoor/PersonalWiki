package com.asd.plume.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asd.plume.domain.TopicRepository
import com.asd.plume.navigation.Screen
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppBottomBar
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.ChipRow
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.Hairline
import com.asd.plume.ui.components.IconAction
import com.asd.plume.ui.components.PillSearchField
import com.asd.plume.ui.components.SectionHeader
import com.asd.plume.ui.components.StatPill
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.components.TopicChip
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.SearchHit
import com.asd.plume.wiki.SourceKind
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository
import kotlinx.coroutines.launch

/**
 * 百科首页：渐变头图（页数/节点/边）+ 胶囊搜索 + 总览枢纽卡 + 分类列表。
 *
 * 搜索同时覆盖 wiki 页与源文件，命中结果带匹配类型标签（对应 llmwiki 的 search 工具）。
 */
@Composable
fun WikiListScreen(
    repository: WikiRepository,
    topicRepository: TopicRepository,
    onOpenPage: (String) -> Unit,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit,
    onOpenOrbit: (String?) -> Unit,
    onSelectTab: (Screen) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val topics by topicRepository.observeTopics().collectAsState(initial = emptyList())
    val graph by repository.observeGraph().collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var showNewNetwork by remember { mutableStateOf(false) }
    var newNetworkName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val hits = remember(query, pages, graph) {
        if (query.isBlank()) emptyList() else repository.search(query)
    }
    val overview = pages.firstOrNull { it.kind == PageKind.Overview }
    val sourceCount = graph.nodes.count { it.sourceKind == SourceKind.Source }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { AppBottomBar(selected = Screen.Wiki, onSelect = onSelectTab) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Spacing.screenHorizontal,
                end = Spacing.screenHorizontal,
                top = Spacing.md,
                bottom = Spacing.listBottom
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item(key = "hero") {
                WikiHero(
                    pageCount = pages.size,
                    sourceCount = sourceCount,
                    edgeCount = graph.edges.size,
                    onOpenGraph = onOpenGraph,
                    onOpenLint = onOpenLint,
                    onOpenOrbit = { onOpenOrbit(selectedTopicId) }
                )
            }
            item(key = "search") {
                PillSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索页面、源文件与批注"
                )
            }

            if (query.isNotBlank()) {
                item(key = "search-header") {
                    SectionHeader(title = "搜索结果", count = hits.size)
                }
                if (hits.isEmpty()) {
                    item(key = "search-empty") {
                        EmptyState(
                            icon = AppIconKind.Search,
                            title = "没有命中",
                            message = "「$query」在页面正文、源文件与批注里都没有出现"
                        )
                    }
                } else {
                    items(hits, key = { it.id }) { hit -> SearchHitCard(hit, onOpenPage) }
                }
                return@LazyColumn
            }

            overview?.let { page ->
                item(key = "hub") { HubCard(page, onOpenPage) }
            }

            // 知识网络：一个网络 = 一个图谱空间（点右上角 3D 进入沉浸式视图）
            item(key = "networks") {
                ChipRow {
                    item {
                        TopicChip(
                            text = "全部网络",
                            selected = selectedTopicId == null,
                            onClick = { selectedTopicId = null; selectedTag = null }
                        )
                    }
                    topics.forEach { topic ->
                        item(key = topic.id) {
                            TopicChip(
                                text = topic.name,
                                selected = selectedTopicId == topic.id,
                                onClick = {
                                    selectedTopicId = if (selectedTopicId == topic.id) null else topic.id
                                    selectedTag = null
                                }
                            )
                        }
                    }
                    item {
                        TopicChip(
                            text = "+ 新建网络",
                            selected = false,
                            onClick = { showNewNetwork = true }
                        )
                    }
                }
            }

            // 标签：文档的归类方式，一份文档可以有多个标签
            val allTags = pages.flatMap { it.tags }.distinct().sorted()
            if (allTags.isNotEmpty()) {
                item(key = "tags") {
                    ChipRow {
                        item {
                            TopicChip(
                                text = "全部标签",
                                selected = selectedTag == null,
                                onClick = { selectedTag = null }
                            )
                        }
                        allTags.forEach { tag ->
                            item(key = "tag-$tag") {
                                TopicChip(
                                    text = "#$tag",
                                    selected = selectedTag == tag,
                                    onClick = { selectedTag = if (selectedTag == tag) null else tag }
                                )
                            }
                        }
                    }
                }
            }

            val body = pages
                .filter { it.kind != PageKind.Overview }
                .filter { page -> selectedTopicId == null || page.topicId == selectedTopicId }
                .filter { page -> selectedTag == null || selectedTag in page.tags }
                .sortedByDescending { it.updatedAt }

            item(key = "header") {
                val networkName = topics.firstOrNull { it.id == selectedTopicId }?.name
                SectionHeader(
                    title = buildString {
                        append(networkName ?: "全部文档")
                        if (selectedTag != null) append(" · #").append(selectedTag)
                    },
                    count = body.size,
                    modifier = Modifier.padding(top = Spacing.xs)
                )
            }
            if (body.isEmpty()) {
                item(key = "body-empty") {
                    EmptyState(
                        icon = AppIconKind.Search,
                        title = "这个范围还没有文档",
                        message = "换个知识网络或标签看看"
                    )
                }
            } else {
                items(body, key = { it.path }) { page -> PageCard(page, onOpenPage) }
            }

            item(key = "sources") {
                SourcesSummaryCard(
                    sourceCount = sourceCount,
                    edgeCount = graph.edges.size,
                    danglingCount = graph.dangling.size,
                    onOpenGraph = onOpenGraph
                )
            }
        }
    }

    if (showNewNetwork) {
        AlertDialog(
            onDismissRequest = { showNewNetwork = false; newNetworkName = "" },
            title = { Text("新建知识网络") },
            text = {
                OutlinedTextField(
                    value = newNetworkName,
                    onValueChange = { newNetworkName = it },
                    singleLine = true,
                    label = { Text("网络名") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newNetworkName.isNotBlank(),
                    onClick = {
                        val name = newNetworkName.trim()
                        showNewNetwork = false
                        newNetworkName = ""
                        scope.launch {
                            val created = topicRepository.ensure(name)
                            selectedTopicId = created.id
                            selectedTag = null
                        }
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewNetwork = false; newNetworkName = "" }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun WikiHero(
    pageCount: Int,
    sourceCount: Int,
    edgeCount: Int,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit,
    onOpenOrbit: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val brush = Brush.linearGradient(
        listOf(scheme.secondary, lerp(scheme.secondary, scheme.primary, 0.65f))
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.hero))
            .background(brush)
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(kind = AppIconKind.Wiki, size = 18.dp, tint = scheme.onSecondary)
            Text(
                text = "  百科",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSecondary
            )
            Spacer(modifier = Modifier.weight(1f))
            IconAction(
                kind = AppIconKind.Sparkle,
                label = "3D",
                onClick = onOpenOrbit,
                tint = scheme.onSecondary,
                container = scheme.onSecondary.copy(alpha = 0.18f)
            )
            IconAction(
                kind = AppIconKind.Graph,
                label = "图谱",
                onClick = onOpenGraph,
                tint = scheme.onSecondary,
                container = scheme.onSecondary.copy(alpha = 0.18f)
            )
            IconAction(
                kind = AppIconKind.Lint,
                label = "体检",
                onClick = onOpenLint,
                tint = scheme.onSecondary,
                container = scheme.onSecondary.copy(alpha = 0.18f)
            )
        }
        Text(
            text = "知识网络",
            style = MaterialTheme.typography.displaySmall,
            color = scheme.onSecondary
        )
        Text(
            text = "页面之间靠脚注引用与跨页链接相连，写入即更新图谱。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSecondary.copy(alpha = 0.85f)
        )
        Row(
            modifier = Modifier.padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            StatPill(
                value = pageCount.toString(),
                label = "页面",
                container = scheme.onSecondary.copy(alpha = 0.18f),
                content = scheme.onSecondary
            )
            StatPill(
                value = sourceCount.toString(),
                label = "源文件",
                container = scheme.onSecondary.copy(alpha = 0.18f),
                content = scheme.onSecondary
            )
            StatPill(
                value = edgeCount.toString(),
                label = "引用边",
                container = scheme.onSecondary.copy(alpha = 0.18f),
                content = scheme.onSecondary
            )
        }
    }
}

@Composable
private fun HubCard(page: WikiPage, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable { onOpenPage(page.path) },
        shape = RoundedCornerShape(Radius.card),
        color = scheme.primaryContainer
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            AppBadge(
                text = "总览 · 枢纽页",
                container = scheme.primary,
                content = scheme.onPrimary
            )
            Text(
                text = page.title,
                style = MaterialTheme.typography.headlineSmall,
                color = scheme.onPrimaryContainer
            )
            if (page.description.isNotBlank()) {
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Text(
                    text = "进入枢纽页",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
                AppIcon(
                    kind = AppIconKind.Forward,
                    size = 12.dp,
                    tint = scheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun PageCard(page: WikiPage, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable { onOpenPage(page.path) },
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surface
    ) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(kindContainer(page.kind)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(
                    kind = if (page.kind == PageKind.Entity) {
                        AppIconKind.Tag
                    } else {
                        AppIconKind.Notes
                    },
                    size = IconSize.sm,
                    tint = kindContent(page.kind)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (page.description.isNotBlank()) {
                    Text(
                        text = page.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = page.date,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = page.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (page.tags.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        page.tags.take(3).forEach { tag -> TagPill(text = "#$tag") }
                    }
                }
            }
            AppIcon(
                kind = AppIconKind.Forward,
                size = 14.dp,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun SearchHitCard(hit: SearchHit, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable { onOpenPage(hit.path) },
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surface
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Text(
                    text = hit.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                AppBadge(
                    text = if (hit.kind == SourceKind.Wiki) "页面" else "源文件",
                    container = if (hit.kind == SourceKind.Wiki) {
                        scheme.secondaryContainer
                    } else {
                        scheme.tertiaryContainer
                    },
                    content = if (hit.kind == SourceKind.Wiki) {
                        scheme.onSecondaryContainer
                    } else {
                        scheme.onTertiaryContainer
                    }
                )
            }
            Text(
                text = hit.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hit.matchKind.label,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary
            )
        }
    }
}

@Composable
private fun SourcesSummaryCard(
    sourceCount: Int,
    edgeCount: Int,
    danglingCount: Int,
    onOpenGraph: () -> Unit
) {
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
            SectionHeader(
                title = "引用网络",
                actionLabel = "看图谱",
                onAction = onOpenGraph
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                NetworkMetric("源文件", sourceCount.toString())
                NetworkMetric("引用边", edgeCount.toString())
                NetworkMetric("悬空引用", danglingCount.toString())
            }
            Hairline()
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                TagPill(text = "脚注引用")
                TagPill(text = "跨页链接")
                TagPill(text = "自动反链")
            }
        }
    }
}

@Composable
private fun NetworkMetric(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 页面类型 → 图标底色（概念=主色、实体=赭色、对比=青色）。 */
@Composable
private fun kindContainer(kind: PageKind) = when (kind) {
    PageKind.Entity -> MaterialTheme.colorScheme.tertiaryContainer
    PageKind.Comparison -> MaterialTheme.colorScheme.secondaryContainer
    else -> MaterialTheme.colorScheme.primaryContainer
}

@Composable
private fun kindContent(kind: PageKind) = when (kind) {
    PageKind.Entity -> MaterialTheme.colorScheme.onTertiaryContainer
    PageKind.Comparison -> MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.onPrimaryContainer
}
