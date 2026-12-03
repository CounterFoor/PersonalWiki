package com.asd.plume.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.util.relativeTimeLabel
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.WikiPage

@Composable
internal fun DesktopEmptyDetail(icon: AppIconKind, title: String, message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(icon = icon, title = title, message = message, modifier = Modifier.width(420.dp))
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
    onToggleInspector: () -> Unit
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
            modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            DesktopIconButton(kind = AppIconKind.Forward, onClick = onOpenSidebar)
            Text(
                text = when (section) {
                    DesktopSectionView.Notes -> "笔记"
                    DesktopSectionView.Wiki -> topics.firstOrNull { it.id == selectedTopic }?.name ?: "全部文档"
                    DesktopSectionView.Settings -> "设置"
                },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = (if (section == DesktopSectionView.Notes) visibleNotes.size else visiblePages.size).toString(),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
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
                Surface(
                    onClick = onNewNote,
                    shape = RoundedCornerShape(50),
                    color = scheme.primary,
                    contentColor = scheme.onPrimary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(kind = AppIconKind.Plus, size = 12.dp, tint = scheme.onPrimary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("新建", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        PillSearchField(
            value = search,
            onValueChange = onSearch,
            placeholder = if (section == DesktopSectionView.Notes) "搜索笔记" else "搜索文档",
            modifier = Modifier.padding(horizontal = Spacing.md)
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

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.3f))

        LazyColumn(modifier = Modifier.fillMaxSize()) {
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.sm, vertical = 2.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (selected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = note.title.ifBlank { "无标题" },
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
        val snippet = note.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        if (snippet.isNotBlank()) {
            Text(
                text = snippet,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        if (note.tags.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                note.tags.take(3).forEach { TagPill(text = "#$it") }
            }
        }
    }
}

@Composable
private fun PageRow(page: WikiPage, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.sm, vertical = 2.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (selected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                .background(pageKindContainer(page.kind)),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                kind = AppIconKind.Wiki,
                size = 12.dp,
                tint = pageKindContent(page.kind)
            )
        }
        Spacer(modifier = Modifier.width(Spacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = page.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = page.listSubtitle(),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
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

/** 右侧信息栏：随选中对象变化，保持「上下文常驻」。 */
@Composable
internal fun DesktopInspector(
    section: DesktopSectionView,
    note: Note?,
    page: WikiPage?,
    pageCount: Int,
    edgeCount: Int,
    topics: List<Topic>,
    width: Dp,
    onToggle: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(scheme.surfaceContainerLow)
            .padding(Spacing.md)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "信息",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            DesktopIconButton(kind = AppIconKind.Close, onClick = onToggle)
        }
        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.sm),
            color = scheme.outlineVariant.copy(alpha = 0.3f)
        )
        when (section) {
            DesktopSectionView.Notes -> if (note == null) {
                InspectorHint("未选中笔记")
            } else {
                InspectorField("标题", note.title.ifBlank { "无标题" })
                InspectorField("字数", "${note.content.length} 字符")
                InspectorField("更新时间", relativeTimeLabel(nowMillis(), note.updatedAt))
                InspectorField("标识", note.id)
                if (note.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(Spacing.sm))
                    Text("标签", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(Spacing.xs))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        note.tags.forEach { TagPill(text = "#$it") }
                    }
                }
            }

            DesktopSectionView.Wiki -> {
                InspectorField("文档", pageCount.toString())
                InspectorField("引用边", edgeCount.toString())
                InspectorField("知识网络", topics.size.toString())
                Spacer(modifier = Modifier.height(Spacing.sm))
                if (page == null) {
                    InspectorHint("未选中文档")
                } else {
                    Text("当前文档", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(Spacing.xs))
                    Text(page.title, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(Spacing.xs))
                    Text(
                        text = page.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    AppBadge(text = page.kind.label, modifier = Modifier.padding(top = Spacing.xs))
                }
            }

            DesktopSectionView.Settings -> {
                InspectorField("平台", "Windows / desktop")
                InspectorField("本地优先", "是")
                InspectorText("数据只存在本机；不联网也能用。")
            }
        }
    }
}

@Composable
private fun InspectorField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 48.dp, vertical = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        Text(
            text = "设置",
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold)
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

@Composable
private fun SettingsRow(
    title: String,
    description: String,
    control: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().widthIn(max = 900.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(Spacing.lg))
            control()
        }
    }
}

/** 列表/侧栏/详情共用的分区标识（避免把私有枚举暴露到 App.kt）。 */
internal enum class DesktopSectionView { Notes, Wiki, Settings }
