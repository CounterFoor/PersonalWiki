package com.asd.plume.ui.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.asd.plume.image.rememberImageStore
import com.asd.plume.platform.ShareService
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.wiki.MarkdownBody
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository

/**
 * 桌面阅读区（三栏布局的右栏）：页面头 + 正文 + 引用/反链。
 *
 * 与手机版 `WikiPageScreen` 的差别在「导航发生在列表里」：这里没有返回按钮，
 * 页面切换只重排右栏内容，左中两栏保持不动——这是桌面软件的状态保持范式。
 */
@Composable
internal fun DesktopWikiPagePane(
    repository: WikiRepository,
    path: String,
    shareService: ShareService,
    modifier: Modifier = Modifier
) {
    val pages by repository.observePages().collectAsState()
    val graph by repository.observeGraph().collectAsState()
    val scheme = MaterialTheme.colorScheme
    val imageStore = rememberImageStore()
    val page = pages.firstOrNull { it.path == path }

    if (page == null) {
        Column(
            modifier = modifier.fillMaxSize().padding(Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text("找不到页面", style = MaterialTheme.typography.titleMedium)
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }
        return
    }

    val citations = remember(page.path, graph) {
        graph.edges.filter { it.sourceId == page.path && it.type == com.asd.plume.wiki.ReferenceType.Citation }
    }
    val backlinks = remember(page.path, graph) {
        graph.edges.filter { it.targetId == page.path }
    }
    val sourceNames = remember(pages) { pages.associate { it.path to it.title } }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = Spacing.xl),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppBadge(text = page.kind.label)
            Spacer(modifier = Modifier.width(Spacing.sm))
            Text(
                text = page.path,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            DesktopIconButton(
                kind = AppIconKind.Share,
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
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 48.dp, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            Text(
                text = page.title,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
            )
            if (page.description.isNotBlank()) {
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Text(
                    text = page.date,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                if (page.tags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        page.tags.forEach { TagPill(text = "#$it") }
                    }
                }
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
            MarkdownBody(
                body = page.body,
                modifier = Modifier.fillMaxWidth(),
                imageStore = imageStore
            )
            if (citations.isNotEmpty()) {
                DesktopSection("引用来源", citations.size)
                citations.forEach { edge ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        AppBadge(text = "[${edge.label}]")
                        Text(
                            text = edge.sourceId,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (edge.page != null) {
                            Text(
                                text = "p.${edge.page}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            if (backlinks.isNotEmpty()) {
                DesktopSection("被引用", backlinks.size)
                backlinks.forEach { edge ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(kind = AppIconKind.Forward, size = 12.dp, tint = scheme.primary)
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Text(
                            text = sourceNames[edge.sourceId] ?: edge.sourceId,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.primary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(Spacing.xxl))
        }
    }
}

@Composable
private fun DesktopSection(title: String, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        )
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 列表行里用的小徽章配色：不同页面类型给一点视觉区分。 */
@Composable
internal fun pageKindContainer(kind: PageKind): androidx.compose.ui.graphics.Color {
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        PageKind.Overview -> scheme.primaryContainer
        PageKind.Plan -> scheme.tertiaryContainer
        PageKind.Concept -> scheme.secondaryContainer
        PageKind.Entity -> scheme.surfaceContainerHighest
        PageKind.Comparison -> scheme.primaryContainer
        PageKind.Other -> scheme.surfaceContainerHigh
    }
}

@Composable
internal fun pageKindContent(kind: PageKind): androidx.compose.ui.graphics.Color {
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        PageKind.Overview, PageKind.Comparison -> scheme.onPrimaryContainer
        PageKind.Plan -> scheme.onTertiaryContainer
        PageKind.Concept -> scheme.onSecondaryContainer
        else -> scheme.onSurfaceVariant
    }
}

/** 供列表行复用的副标题：描述为空时退回正文首段。 */
internal fun WikiPage.listSubtitle(): String {
    if (description.isNotBlank()) return description
    return body.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(">") }
        ?.removePrefix("- ")
        .orEmpty()
}
