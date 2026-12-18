package com.asd.plume.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.image.rememberImageStore
import com.asd.plume.platform.ShareService
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.wiki.MarkdownBody
import com.asd.plume.ui.wiki.pageKindContainer
import com.asd.plume.ui.wiki.pageKindContent
import com.asd.plume.wiki.WikiPage
import com.asd.plume.i18n.I18n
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
    onOpenPage: (String) -> Unit,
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
            Text(I18n.t("找不到页面", "Page not found"), style = MaterialTheme.typography.titleMedium)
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
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.headerHeight)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppBadge(text = page.kind.label)
            Text(
                text = page.path.displayPath(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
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
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.8f))
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            ReadingColumn(modifier = Modifier.padding(top = 30.dp, bottom = 40.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = page.title,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            lineHeight = 40.sp,
                            letterSpacing = (-0.4).sp
                        ),
                        color = scheme.onSurface
                    )
                    if (page.description.isNotBlank()) {
                        Text(
                            text = page.description,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 26.sp
                            ),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.92f)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = page.date,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, letterSpacing = 0.3.sp),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.62f)
                        )
                        if (page.tags.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                page.tags.forEach { TagPill(text = "#$it") }
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.8f)
                    )
                    MarkdownBody(
                        body = page.body,
                        modifier = Modifier.fillMaxWidth(),
                        imageStore = imageStore,
                        bodyStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp,
                            lineHeight = 29.sp,
                            letterSpacing = 0.15.sp
                        )
                    )
                    if (citations.isNotEmpty()) {
                        DesktopSection(I18n.t("引用来源", "Citations"), citations.size)
                        citations.forEach { edge ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AppBadge(text = "[${edge.label}]")
                                    Text(
                                        text = edge.sourceId,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (edge.page != null) {
                                        Text(
                                            text = "p.${edge.page}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
                            }
                        }
                    }
                    if (backlinks.isNotEmpty()) {
                        DesktopSection(I18n.t("被引用", "Backlinks"), backlinks.size)
                        backlinks.forEach { edge ->
                            DesktopRow(
                                onClick = { onOpenPage(edge.sourceId) },
                                contentPadding = PaddingValues(
                                    horizontal = 10.dp,
                                    vertical = 7.dp
                                )
                            ) {
                                AppIcon(
                                    kind = AppIconKind.Forward,
                                    size = 12.dp,
                                    tint = scheme.primary.copy(alpha = 0.85f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = sourceNames[edge.sourceId] ?: edge.sourceId,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

/** 详情头只留路径末两段：三栏里完整路径既占宽又难扫。 */
private fun String.displayPath(): String {
    val parts = split('/').filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> this
        parts.size <= 2 -> parts.joinToString("/")
        else -> parts.takeLast(2).joinToString("/")
    }
}

@Composable
private fun DesktopSection(title: String, count: Int) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 13.sp,
                letterSpacing = 0.3.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = scheme.onSurface
        )
        Spacer(modifier = Modifier.width(8.dp))
        DesktopCount(text = count.toString())
        Spacer(modifier = Modifier.width(10.dp))
        // 一条延伸到行尾的发丝线，把「引用来源 / 被引用」收成一个安静的小节。
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .clip(RoundedCornerShape(50))
                .background(scheme.outlineVariant.copy(alpha = 0.65f))
        )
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
