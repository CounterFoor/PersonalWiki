package com.asd.plume.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.di.AppContainer
import com.asd.plume.domain.Note
import com.asd.plume.domain.Topic
import com.asd.plume.navigation.NoteDraft
import com.asd.plume.platform.nowMillis
import com.asd.plume.settings.ThemeMode
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.PillSearchField
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.wiki.pageKindContainer
import com.asd.plume.ui.wiki.pageKindContent
import com.asd.plume.util.relativeTimeLabel
import com.asd.plume.wiki.WikiPage

@Composable
internal fun DesktopEmptyDetail(
    icon: AppIconKind,
    title: String,
    message: String,
    hint: String? = null
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            icon = icon,
            title = title,
            message = message,
            hint = hint,
            modifier = Modifier.width(360.dp)
        )
    }
}

/** 中间列表：标题栏 + 搜索 + 行。 */
@Composable
internal fun DesktopListPane(
    section: DesktopSectionView,
    notes: List<Note>,
    pages: List<WikiPage>,
    topics: List<Topic>,
    selectedNoteId: String?,
    selectedPage: String?,
    selectedTopic: String?,
    tagFilter: String?,
    search: String,
    onSearch: (String) -> Unit,
    onOpenSidebar: () -> Unit,
    onPickNote: (Note) -> Unit,
    onPickPage: (WikiPage) -> Unit,
    onNewNote: () -> Unit,
    onClearFilters: () -> Unit,
    onToggleInspector: () -> Unit,
    sidebarCollapsed: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val now = remember(notes, pages) { nowMillis() }

    val visibleNotes = remember(notes, search, tagFilter) {
        notes.filter { note ->
            val tagOk = tagFilter == null || tagFilter in note.tags
            val queryOk = search.isBlank() ||
                note.title.contains(search, ignoreCase = true) ||
                note.content.contains(search, ignoreCase = true)
            tagOk && queryOk
        }
    }
    val visiblePages = remember(pages, search, selectedTopic) {
        pages.filter { page ->
            val topicOk = selectedTopic == null || page.topicId == selectedTopic
            val queryOk = search.isBlank() ||
                page.title.contains(search, ignoreCase = true) ||
                page.description.contains(search, ignoreCase = true) ||
                page.body.contains(search, ignoreCase = true) ||
                page.tags.any { it.contains(search, ignoreCase = true) }
            topicOk && queryOk
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.headerHeight)
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 「展开侧栏」只在侧栏真的收起时出现；常驻会让栏头看起来像有两条返回路径。
            if (sidebarCollapsed) {
                DesktopIconButton(kind = AppIconKind.Forward, onClick = onOpenSidebar)
                Spacer(modifier = Modifier.width(Spacing.xs))
            }
            Text(
                text = when (section) {
                    DesktopSectionView.Notes -> "笔记"
                    DesktopSectionView.Wiki -> topics.firstOrNull { it.id == selectedTopic }?.name ?: "全部文档"
                    DesktopSectionView.Settings -> "设置"
                },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = (if (section == DesktopSectionView.Notes) visibleNotes.size else visiblePages.size).toString(),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
            Spacer(modifier = Modifier.weight(1f))
            if (section != DesktopSectionView.Settings) {
                DesktopIconButton(
                    kind = AppIconKind.Info,
                    onClick = onToggleInspector,
                    contentDescription = "信息栏"
                )
            }
            if (section == DesktopSectionView.Notes) {
                Spacer(modifier = Modifier.width(Spacing.xs))
                DesktopPrimaryButton(
                    text = "新建",
                    icon = AppIconKind.Plus,
                    onClick = onNewNote
                )
            }
        }

        DesktopSearchField(
            value = search,
            onValueChange = onSearch,
            placeholder = if (section == DesktopSectionView.Notes) "搜索笔记" else "搜索文档",
            modifier = Modifier.padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm)
        )

        if (section == DesktopSectionView.Wiki && (selectedTopic != null || search.isNotBlank())) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "筛选生效中",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "清除",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onClearFilters)
                )
            }
        }

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            when (section) {
                DesktopSectionView.Notes -> {
                    items(visibleNotes, key = { "note-${it.id}" }) { note ->
                        NoteRow(
                            note = note,
                            selected = note.id == selectedNoteId,
                            timeLabel = relativeTimeLabel(now, note.updatedAt),
                            onClick = { onPickNote(note) }
                        )
                    }
                    if (visibleNotes.isEmpty()) {
                        item(key = "notes-empty") { ListPaneEmpty("没有匹配的笔记") }
                    }
                }

                DesktopSectionView.Wiki -> {
                    items(visiblePages, key = { "page-${it.path}" }) { page ->
                        PageRow(page = page, selected = page.path == selectedPage, onClick = { onPickPage(page) })
                    }
                    if (visiblePages.isEmpty()) {
                        item(key = "pages-empty") { ListPaneEmpty("这个网络下还没有文档") }
                    }
                }

                DesktopSectionView.Settings -> Unit
            }
        }
    }
}

@Composable
private fun ListPaneEmpty(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.padding(Spacing.xl)
    )
}

@Composable
private fun NoteRow(note: Note, selected: Boolean, timeLabel: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DesktopRow(
        onClick = onClick,
        selected = selected,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 7.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = note.title.ifBlank { "无标题" },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.62f),
                    maxLines = 1
                )
            }
            val snippet = note.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            if (snippet.isNotBlank()) {
                Text(
                    text = snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (note.tags.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    note.tags.take(3).forEach { TagPill(text = "#$it") }
                }
            }
        }
    }
}

@Composable
private fun PageRow(page: WikiPage, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DesktopRow(
        onClick = onClick,
        selected = selected,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(7.dp))
                .background(pageKindContainer(page.kind)),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                kind = AppIconKind.Wiki,
                size = 13.dp,
                tint = pageKindContent(page.kind)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = page.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = page.listSubtitle(),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 笔记详情：新建立即编辑，已有则加载；切换笔记时整块重建（key）。 */
@Composable
internal fun DesktopNotesDetail(
    container: AppContainer,
    selectedNoteId: String?,
    draft: NoteDraft?,
    composerKey: Int,
    onSaved: (String) -> Unit,
    onDeleted: () -> Unit,
    onDraftConsumed: () -> Unit,
    onNewNote: () -> Unit
) {
    when {
        selectedNoteId != null -> key(selectedNoteId) {
            DesktopNoteEditorPane(
                repository = container.noteRepository,
                noteId = selectedNoteId,
                onSaved = onSaved,
                onDeleted = onDeleted
            )
        }

        draft != null -> key("draft-${draft.sourcePath}-$composerKey") {
            DesktopNoteEditorPane(
                repository = container.noteRepository,
                noteId = null,
                draftTitle = draft.title,
                draftBody = draft.body,
                draftSource = draft.sourcePath,
                onSaved = { id -> onDraftConsumed(); onSaved(id) },
                onDeleted = onDeleted
            )
        }

        else -> DesktopEmptyDetail(
            icon = AppIconKind.Notes,
            title = "选择一篇笔记",
            message = "从左侧列表选择，或点「新建笔记」。也可以把 .md 文件拖进窗口。"
        )
    }
}

/** 右侧信息栏：先给「一眼能扫的数字」，再给当前对象的细节。 */
@Composable
internal fun DesktopInspector(
    section: DesktopSectionView,
    note: Note?,
    page: WikiPage?,
    pageCount: Int,
    edgeCount: Int,
    citationCount: Int,
    backlinkCount: Int,
    topics: List<Topic>,
    width: Dp,
    onToggle: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val now = remember(note, page) { nowMillis() }
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(scheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.headerHeight)
                .padding(start = Spacing.md, end = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "信息",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.6.sp),
                color = scheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            DesktopIconButton(kind = AppIconKind.Close, onClick = onToggle)
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.md, vertical = Spacing.xs)
        ) {
            when (section) {
                DesktopSectionView.Notes -> if (note == null) {
                    InspectorHint("未选中笔记")
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                    ) {
                        DesktopStat(value = note.content.length.toString(), label = "字符")
                        DesktopStat(value = note.tags.size.toString(), label = "标签")
                        DesktopStat(
                            value = note.content.lines().count { it.isNotBlank() }.toString(),
                            label = "段落"
                        )
                    }
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                    DesktopKeyValue(
                        label = "更新时间",
                        value = relativeTimeLabel(now, note.updatedAt)
                    )
                    if (note.tags.isNotEmpty()) {
                        DesktopSectionLabel("标签")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            note.tags.forEach { TagPill(text = "#$it") }
                        }
                    }
                    DesktopSectionLabel("标识")
                    Text(
                        text = note.id,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(Spacing.md))
                }

                DesktopSectionView.Wiki -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                    ) {
                        DesktopStat(value = pageCount.toString(), label = "文档")
                        DesktopStat(value = edgeCount.toString(), label = "引用边")
                        DesktopStat(value = topics.size.toString(), label = "网络")
                    }
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                    if (page == null) {
                        InspectorHint("未选中文档")
                    } else {
                        DesktopSectionLabel("当前文档")
                        Text(
                            text = page.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = page.path,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        AppBadge(text = page.kind.label)
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = Spacing.sm),
                            color = scheme.outlineVariant.copy(alpha = 0.45f)
                        )
                        DesktopKeyValue(label = "引用", value = "$citationCount 条")
                        DesktopKeyValue(label = "被引用", value = "$backlinkCount 条")
                        Spacer(modifier = Modifier.height(Spacing.md))
                    }
                }

                DesktopSectionView.Settings -> {
                    DesktopKeyValue(label = "平台", value = "Windows / desktop")
                    DesktopKeyValue(label = "本地优先", value = "是")
                    Spacer(modifier = Modifier.height(Spacing.sm))
                    InspectorText("数据只存在本机；不联网也能用。")
                }
            }
        }
    }
}

@Composable
private fun InspectorText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun InspectorHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    )
}

/** 设置：桌面端把手机的三段卡片重排成「左标题 + 右控件」的桌面设置页。 */
@Composable
internal fun DesktopSettingsPane(container: AppContainer) {
    val scheme = MaterialTheme.colorScheme
    val themeMode by container.settings.themeMode.collectAsState()
    Box(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter
    ) {
    Column(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        Text(
            text = "设置",
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
        )
        Text(
            text = "本地优先的个人知识库",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = Spacing.sm)
        )

        SettingsRow(title = "主题", description = "跟随系统时，Windows 切换深色会自动换肤。") {
            DesktopSegmented(
                options = listOf("跟随系统", "浅色", "深色"),
                selectedIndex = when (themeMode) {
                    ThemeMode.System -> 0
                    ThemeMode.Light -> 1
                    ThemeMode.Dark -> 2
                },
                onSelect = { index ->
                    container.settings.setThemeMode(
                        when (index) {
                            0 -> ThemeMode.System
                            1 -> ThemeMode.Light
                            else -> ThemeMode.Dark
                        }
                    )
                }
            )
        }

        SettingsRow(title = "数据位置", description = "笔记、百科与图片都在本机；卸载应用不会自动删除。") {
            Text(
                text = "%APPDATA%\\ASD\\Plume",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }

        SettingsRow(title = "文件关联", description = "双击 .md 用羽记打开；也可用 scripts\\associate-windows.cmd 注册或取消。") {
            Text(text = "HKCU\\Software\\Classes\\Plume.md", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }

        SettingsRow(title = "关于", description = "羽记 Plume · KMP + Compose Multiplatform。") {
            Text(text = "0.1.0", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    description: String,
    control: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
            Spacer(modifier = Modifier.width(Spacing.xl))
            control()
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
    }
}

/** 列表/侧栏/详情共用的分区标识（避免把私有枚举暴露到 App.kt）。 */
internal enum class DesktopSectionView { Notes, Wiki, Settings }
