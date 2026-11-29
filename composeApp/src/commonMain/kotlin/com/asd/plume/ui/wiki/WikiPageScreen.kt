package com.asd.plume.ui.wiki

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.ChipRow
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.IconAction
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.components.TopicChip
import com.asd.plume.image.rememberImageStore
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.ReferenceType
import com.asd.plume.wiki.SourceKind
import com.asd.plume.domain.TopicRepository
import com.asd.plume.wiki.WikiMarkdown
import com.asd.plume.platform.ShareService
import com.asd.plume.wiki.WikiRepository

/**
 * 维基页阅读视图：头卡（类型/日期/描述/标签）+ 正文 + 引用来源 + 相关页面 + 反链。
 *
 * 「反链」与「引用」都直接读引用图，因此编辑正文后无需额外维护索引。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiPageScreen(
    repository: WikiRepository,
    topicRepository: TopicRepository,
    shareService: ShareService,
    path: String,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val topics by topicRepository.observeTopics().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val graph by repository.observeGraph().collectAsState()
    val page = pages.firstOrNull { it.path == path }
    val parsed = remember(page) { page?.let { WikiMarkdown.parse(it.path, it.body) } }
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = {
                    Text(
                        text = page?.kind?.label ?: "页面",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurfaceVariant
                    )
                },
                navigationIcon = { IconAction(kind = AppIconKind.Back, onClick = onBack) },
                actions = {
                    if (page != null) {
                        IconAction(
                            kind = AppIconKind.Share,
                            label = "分享本页",
                            onClick = {
                                shareService.share(
                                    page.title,
                                    buildString {
                                        appendLine(page.title)
                                        appendLine()
                                        appendLine(page.body)
                                        if (page.tags.isNotEmpty()) {
                                            appendLine()
                                            append(page.tags.joinToString(" ") { "#$it" })
                                        }
                                    }
                                )
                            }
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        if (page == null) {
            Text(
                text = "找不到页面「$path」",
                modifier = Modifier.padding(innerPadding).padding(Spacing.xl)
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            PageHeadCard(page)

            // 标签：一份文档可以有多个标签，是比知识网络更细的归类
            if (page.tags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(
                        kind = AppIconKind.Tag,
                        size = 13.dp,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                    page.tags.forEach { tag -> TagPill(text = "#$tag") }
                }
            }

            // 所属知识网络：一个网络 = 一个图谱空间，点击即写入本地元数据（不进入 markdown 正文）
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "知识网络",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
            ChipRow {
                item {
                    TopicChip(
                        text = "未归属",
                        selected = page.topicId == null,
                        onClick = { scope.launch { repository.setPageTopic(page.path, null) } }
                    )
                }
                topics.forEach { topic ->
                    item(key = topic.id) {
                        TopicChip(
                            text = topic.name,
                            selected = page.topicId == topic.id,
                            onClick = {
                                scope.launch {
                                    val newTopicId = if (page.topicId == topic.id) null else topic.id
                                    repository.setPageTopic(page.path, newTopicId)
                                    // 「最近归属」也算最近使用：百科列表第一行会优先露出这个网络
                                    if (newTopicId != null) topicRepository.markUsed(newTopicId)
                                }
                            }
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(Radius.card),
                color = scheme.surface
            ) {
                Column(modifier = Modifier.padding(Spacing.lg)) {
                    // 笔记/页面里可能出现 `![alt](image://<id>)` 本地图片引用
                    MarkdownBody(
                        body = page.body,
                        modifier = Modifier.fillMaxWidth(),
                        imageStore = rememberImageStore()
                    )
                }
            }

            val citations = parsed?.citations.orEmpty()
            if (citations.isNotEmpty()) {
                SectionTitle(icon = AppIconKind.Source, text = "引用来源", count = citations.size)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    citations.forEach { citation ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(Radius.md),
                            color = scheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = Spacing.md,
                                    vertical = Spacing.sm
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                            ) {
                                AppBadge(
                                    text = "[${citation.marker}]",
                                    container = scheme.tertiaryContainer,
                                    content = scheme.onTertiaryContainer
                                )
                                Text(
                                    text = citation.filename,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                citation.page?.let {
                                    Text(
                                        text = "p.$it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val links = parsed?.links.orEmpty()
            if (links.isNotEmpty()) {
                SectionTitle(icon = AppIconKind.Forward, text = "相关页面", count = links.size)
                links.forEach { link ->
                    val target = pages.firstOrNull {
                        it.path == link || it.path == "$link.md" || it.path.removeSuffix(".md") == link
                    }
                    LinkRow(
                        title = target?.title ?: link,
                        subtitle = target?.description.orEmpty().ifBlank { link },
                        badge = "页面",
                        onClick = target?.let { { onOpenPage(it.path) } }
                    )
                }
            }

            val backlinks = graph.backlinks(page.path).mapNotNull { edge -> graph.node(edge.sourceId) }
            if (backlinks.isNotEmpty()) {
                SectionTitle(icon = AppIconKind.Graph, text = "被引用", count = backlinks.size)
                backlinks.distinctBy { it.id }.forEach { node ->
                    LinkRow(
                        title = node.title,
                        subtitle = if (node.sourceKind == SourceKind.Wiki) node.path else "源文件",
                        badge = if (node.sourceKind == SourceKind.Wiki) "页面" else "源",
                        onClick = if (node.sourceKind == SourceKind.Wiki) {
                            { onOpenPage(node.path) }
                        } else {
                            null
                        }
                    )
                }
            }

            val citingSources = graph.forwardLinks(page.path).filter { it.type == ReferenceType.Citation }
            if (citingSources.isNotEmpty()) {
                SectionTitle(icon = AppIconKind.Source, text = "本页引用的源", count = citingSources.size)
                citingSources.forEach { edge ->
                    Text(
                        text = "${edge.targetId.removePrefix("src:")} · 第 ${edge.page ?: 1} 页",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.padding(bottom = Spacing.xxl))
        }
    }
}

@Composable
private fun PageHeadCard(page: com.asd.plume.wiki.WikiPage) {
    val scheme = MaterialTheme.colorScheme
    val container = when (page.kind) {
        PageKind.Entity -> scheme.tertiaryContainer
        PageKind.Comparison -> scheme.secondaryContainer
        else -> scheme.primaryContainer
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.card),
        color = container
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                AppBadge(
                    text = page.kind.label,
                    container = scheme.surface.copy(alpha = 0.55f),
                    content = scheme.onSurface
                )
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
            Text(
                text = page.title,
                style = MaterialTheme.typography.headlineMedium,
                color = scheme.onSurface
            )
            if (page.description.isNotBlank()) {
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: AppIconKind, text: String, count: Int) {
    Row(
        modifier = Modifier.padding(top = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        AppIcon(kind = icon, size = 14.dp, tint = MaterialTheme.colorScheme.primary)
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LinkRow(
    title: String,
    subtitle: String,
    badge: String,
    onClick: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(Radius.md),
        color = scheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AppBadge(
                text = badge,
                container = scheme.surfaceContainerHighest,
                content = scheme.onSurfaceVariant
            )
            if (onClick != null) {
                AppIcon(
                    kind = AppIconKind.Forward,
                    size = 12.dp,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
    }
}
