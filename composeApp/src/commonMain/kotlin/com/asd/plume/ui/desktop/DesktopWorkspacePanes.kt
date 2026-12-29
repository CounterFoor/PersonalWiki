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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.di.AppContainer
import com.asd.plume.domain.Note
import com.asd.plume.domain.Topic
import com.asd.plume.navigation.NoteDraft
import com.asd.plume.platform.nowMillis
import com.asd.plume.settings.MotionPreference
import com.asd.plume.i18n.I18n
import com.asd.plume.settings.ThemeMode
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.settings.CloudSyncPanel
import com.asd.plume.ui.theme.DesktopMetrics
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
            modifier = Modifier.width(380.dp)
        )
    }
}

/** 中间列表纸面：栏头 + 搜索 + 筛选提示 + 行。 */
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
    val filterLabel = buildList {
        if (section == DesktopSectionView.Wiki && selectedTopic != null) {
            add(I18n.t("网络 · ", "Network · ") + (topics.firstOrNull { it.id == selectedTopic }?.name ?: selectedTopic))
        }
        if (section == DesktopSectionView.Notes && tagFilter != null) add(I18n.t("标签 · ", "Tag · ") + "#$tagFilter")
        if (search.isNotBlank()) add(I18n.t("搜索 · ", "Search · ") + search.trim())
    }.joinToString("  ")

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.headerHeight)
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 「展开侧栏」只在侧栏真的收起时出现；常驻会让栏头看起来像有两条返回路径。
            if (sidebarCollapsed) {
                DesktopIconButton(kind = AppIconKind.Forward, onClick = onOpenSidebar)
                Spacer(modifier = Modifier.width(2.dp))
            }
            Text(
                text = when (section) {
                    DesktopSectionView.Notes -> I18n.t("笔记", "Notes")
                    DesktopSectionView.Wiki -> topics.firstOrNull { it.id == selectedTopic }?.name ?: I18n.t("全部文档", "All documents")
                    DesktopSectionView.Settings -> I18n.t("设置", "Settings")
                },
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.1).sp
                ),
                color = scheme.onSurface
            )
            Spacer(modifier = Modifier.width(7.dp))
            DesktopCount(
                text = (if (section == DesktopSectionView.Notes) visibleNotes.size else visiblePages.size).toString()
            )
            Spacer(modifier = Modifier.weight(1f))
            if (section != DesktopSectionView.Settings) {
                DesktopIconButton(
                    kind = AppIconKind.Info,
                    onClick = onToggleInspector,
                    contentDescription = I18n.t("信息栏", "Inspector")
                )
            }
            if (section == DesktopSectionView.Notes) {
                Spacer(modifier = Modifier.width(6.dp))
                DesktopPrimaryButton(
                    text = I18n.t("新建", "New"),
                    icon = AppIconKind.Plus,
                    onClick = onNewNote
                )
            }
        }

        DesktopSearchField(
            value = search,
            onValueChange = onSearch,
            placeholder = if (section == DesktopSectionView.Notes) I18n.t("搜索笔记", "Search notes") else I18n.t("搜索文档", "Search documents"),
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
        )

        if (filterLabel.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(7.dp))
                        .background(scheme.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 3.5.dp)
                ) {
                    Text(
                        text = filterLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = I18n.t("清除", "Clear"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    color = scheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .clickable(onClick = onClearFilters)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }

        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.8f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp)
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
                        item(key = "notes-empty") { ListPaneEmpty(I18n.t("没有匹配的笔记", "No matching notes")) }
                    }
                }

                DesktopSectionView.Wiki -> {
                    items(visiblePages, key = { "page-${it.path}" }) { page ->
                        PageRow(page = page, selected = page.path == selectedPage, onClick = { onPickPage(page) })
                    }
                    if (visiblePages.isEmpty()) {
                        item(key = "pages-empty") { ListPaneEmpty(I18n.t("这个网络下还没有文档", "No documents in this network yet")) }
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
        selectedContainer = scheme.surface,
        selectedBorder = true,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = note.title.ifBlank { I18n.t("无标题", "Untitled") },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) scheme.primary else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(Spacing.sm))
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.55f),
                    maxLines = 1
                )
            }
            val snippet = note.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            if (snippet.isNotBlank()) {
                Text(
                    text = snippet,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 19.sp),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (note.tags.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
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
        selectedContainer = scheme.surface,
        selectedBorder = true,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                .background(pageKindContainer(page.kind)),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                kind = AppIconKind.Wiki,
                size = 14.dp,
                tint = pageKindContent(page.kind)
            )
        }
        Spacer(modifier = Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = page.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = page.listSubtitle(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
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
    creatingDraft: Boolean,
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

        // 「新建」= 空白草稿：draft 为 null，但活动页签是 Draft，直接进空白编辑器。
        creatingDraft -> key("new-$composerKey") {
            DesktopNoteEditorPane(
                repository = container.noteRepository,
                noteId = null,
                onSaved = onSaved,
                onDeleted = onDeleted
            )
        }

        else -> DesktopEmptyDetail(
            icon = AppIconKind.Notes,
            title = I18n.t("选择一篇笔记", "Select a note"),
            message = I18n.t("从左侧列表选择，或点「新建」。也可以把 .md 文件拖进窗口。", "Pick one from the list, or click New. You can also drop a .md file into the window."),
            hint = I18n.t("Ctrl+N 新建笔记 · Ctrl+F 搜索", "Ctrl+N New note · Ctrl+F Search")
        )
    }
}

/**
 * 信息栏纸面：先给「一眼能扫的数字」，再给当前对象的细节。
 *
 * 内部留 6dp 再让 [DesktopSectionLabel] 自带 10dp 起始内距，所有元素的左缘对齐在纸面 16dp。
 */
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
    onToggle: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val now = remember(note, page) { nowMillis() }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.headerHeight)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = I18n.t("信息", "Info"),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 10.5.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = scheme.onSurfaceVariant.copy(alpha = 0.66f)
            )
            Spacer(modifier = Modifier.weight(1f))
            DesktopIconButton(kind = AppIconKind.Close, onClick = onToggle)
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.8f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            when (section) {
                DesktopSectionView.Notes -> if (note == null) {
                    InspectorHint(I18n.t("未选中笔记", "No note selected"))
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        DesktopStat(value = note.content.length.toString(), label = I18n.t("字符", "chars"))
                        DesktopStat(value = note.tags.size.toString(), label = I18n.t("标签", "tags"))
                        DesktopStat(
                            value = note.content.lines().count { it.isNotBlank() }.toString(),
                            label = I18n.t("段落", "paragraphs")
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                        DesktopKeyValue(
                            label = I18n.t("更新时间", "Updated"),
                            value = relativeTimeLabel(now, note.updatedAt)
                        )
                    }
                    if (note.tags.isNotEmpty()) {
                        DesktopSectionLabel(I18n.t("标签", "Tags"))
                        FlowRow(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            note.tags.forEach { TagPill(text = "#$it") }
                        }
                    }
                    DesktopSectionLabel(I18n.t("标识", "ID"))
                    Text(
                        text = note.id,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                        color = scheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                DesktopSectionView.Wiki -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        DesktopStat(value = pageCount.toString(), label = I18n.t("文档", "docs"))
                        DesktopStat(value = edgeCount.toString(), label = I18n.t("引用边", "citations"))
                        DesktopStat(value = topics.size.toString(), label = I18n.t("网络", "networks"))
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    if (page == null) {
                        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            InspectorHint(I18n.t("未选中文档", "No document selected"))
                        }
                    } else {
                        DesktopSectionLabel(I18n.t("当前文档", "Current document"))
                        Column(modifier = Modifier.padding(horizontal = 10.dp)) {
                            Text(
                                text = page.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = scheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = page.path,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                                color = scheme.onSurfaceVariant.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            AppBadge(text = page.kind.label)
                        }
                        Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                            Column {
                                Spacer(modifier = Modifier.height(4.dp))
                                DesktopKeyValue(label = I18n.t("引用", "Citations"), value = I18n.t("$citationCount 条", "$citationCount"))
                                DesktopKeyValue(label = I18n.t("被引用", "Backlinks"), value = I18n.t("$backlinkCount 条", "$backlinkCount"))
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                DesktopSectionView.Settings -> {
                    Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                        Column {
                            DesktopKeyValue(label = I18n.t("平台", "Platform"), value = "Windows / desktop")
                            DesktopKeyValue(label = I18n.t("本地优先", "Local-first"), value = I18n.t("是", "Yes"))
                            Spacer(modifier = Modifier.height(10.dp))
                            InspectorText(I18n.t("数据只存在本机；不联网也能用。", "Data stays on this device. Works offline."))
                        }
                    }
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

/** 设置：一张 800dp 的独立纸面，左标题 + 右控件的桌面设置页。 */
@Composable
internal fun DesktopSettingsPane(container: AppContainer) {
    val scheme = MaterialTheme.colorScheme
    val t = { zh: String, en: String -> com.asd.plume.i18n.I18n.t(zh, en) }
    val themeMode by container.settings.themeMode.collectAsState()
    val motionPreference by container.settings.motion.collectAsState()
    val languageMode by container.settings.language.collectAsState()
    Box(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 36.dp)
        ) {
            Text(
                text = t("设置", "Settings"),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 30.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                ),
                color = scheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = t(
                    "偏好、数据位置与版本信息。所有内容只保存在这台电脑上。",
                    "Preferences, data location, and version. Everything stays on this computer."
                ),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 20.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.8f))

            SettingsRow(
                title = t("主题", "Theme"),
                description = t("跟随系统时，Windows 切换深色会自动换肤。", "Follow System switches together with Windows dark mode.")
            ) {
                DesktopSegmented(
                    options = listOf(t("跟随系统", "Follow System"), t("浅色", "Light"), t("深色", "Dark")),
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

            SettingsRow(
                title = t("减少动态效果", "Reduce Motion"),
                description = t(
                    "开启后页面直接切换、头图静止、卡片按下不再缩放；颜色渐变保留。",
                    "Pages switch instantly, the hero stays still, and cards stop scaling; colour fades are kept."
                )
            ) {
                DesktopSegmented(
                    options = listOf(t("跟随系统", "Follow System"), t("开启", "On"), t("关闭", "Off")),
                    selectedIndex = when (motionPreference) {
                        MotionPreference.System -> 0
                        MotionPreference.On -> 1
                        MotionPreference.Off -> 2
                    },
                    onSelect = { index ->
                        container.settings.setMotion(
                            when (index) {
                                0 -> MotionPreference.System
                                1 -> MotionPreference.On
                                else -> MotionPreference.Off
                            }
                        )
                    }
                )
            }

            SettingsRow(
                title = t("界面语言", "Language"),
                description = t(
                    "跟随系统时按系统语言显示中文或英文。",
                    "Follow System to use Chinese or English based on your system language."
                )
            ) {
                DesktopSegmented(
                    options = listOf(t("跟随系统", "System"), "中文", "English"),
                    selectedIndex = when (languageMode) {
                        com.asd.plume.i18n.AppLanguage.System -> 0
                        com.asd.plume.i18n.AppLanguage.Chinese -> 1
                        com.asd.plume.i18n.AppLanguage.English -> 2
                    },
                    onSelect = { index ->
                        container.settings.setLanguage(
                            when (index) {
                                0 -> com.asd.plume.i18n.AppLanguage.System
                                1 -> com.asd.plume.i18n.AppLanguage.Chinese
                                else -> com.asd.plume.i18n.AppLanguage.English
                            }
                        )
                    }
                )
            }

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp)) {
                Text(
                    text = t("云同步", "Cloud Sync"),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = t(
                        "本地优先：笔记、百科与主题离线可用；登录后与你自己的服务器双向同步。",
                        "Local-first: notes, wiki and topics work offline; sign in to sync them with your own server."
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 19.sp),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
                Spacer(modifier = Modifier.height(14.dp))
                CloudSyncPanel(cloud = container.cloudSync)
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))

            SettingsRow(
                title = t("数据位置", "Data Location"),
                description = t(
                    "笔记、百科与图片都在本机；卸载应用不会自动删除。",
                    "Notes, wiki, and images stay on this device; uninstalling does not delete them automatically."
                )
            ) {
                MonoValue("%APPDATA%\\ASD\\Plume")
            }

            SettingsRow(
                title = t("文件关联", "File Association"),
                description = t(
                    "双击 .md 用羽记打开；也可用 scripts\\associate-windows.cmd 注册或取消。",
                    "Double-click a .md file to open it in Plume; register or unregister with scripts\\associate-windows.cmd."
                )
            ) {
                MonoValue("HKCU\\Software\\Classes\\Plume.md")
            }

            SettingsRow(title = t("关于", "About"), description = "羽记 Plume · KMP + Compose Multiplatform.") {
                MonoValue("0.1.0")
            }
        }
    }
}

@Composable
private fun MonoValue(text: String) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(scheme.surfaceContainerHigh)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
            color = scheme.onSurfaceVariant.copy(alpha = 0.88f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    description: String,
    control: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 19.sp),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
            Spacer(modifier = Modifier.width(24.dp))
            control()
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))
    }
}

/** 列表/侧栏/详情共用的分区标识（避免把私有枚举暴露到 App.kt）。 */
internal enum class DesktopSectionView { Notes, Wiki, Settings }
