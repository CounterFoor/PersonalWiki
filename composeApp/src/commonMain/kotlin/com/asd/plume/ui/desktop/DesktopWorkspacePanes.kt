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
import com.asd.plume.settings.ThemeMode
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.TagPill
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
            add("网络 · " + (topics.firstOrNull { it.id == selectedTopic }?.name ?: selectedTopic))
        }
        if (section == DesktopSectionView.Notes && tagFilter != null) add("标签 · #$tagFilter")
        if (search.isNotBlank()) add("搜索 · ${search.trim()}")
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
                    DesktopSectionView.Notes -> "笔记"
                    DesktopSectionView.Wiki -> topics.firstOrNull { it.id == selectedTopic }?.name ?: "全部文档"
                    DesktopSectionView.Settings -> "设置"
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
                    contentDescription = "信息栏"
                )
            }
            if (section == DesktopSectionView.Notes) {
                Spacer(modifier = Modifier.width(6.dp))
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
                    text = "清除",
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
        selectedContainer = scheme.surface,
        selectedBorder = true,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = note.title.ifBlank { "无标题" },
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
            title = "选择一篇笔记",
            message = "从左侧列表选择，或点「新建」。也可以把 .md 文件拖进窗口。",
            hint = "Ctrl+N 新建笔记 · Ctrl+F 搜索"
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
                text = "信息",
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
                    InspectorHint("未选中笔记")
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        DesktopStat(value = note.content.length.toString(), label = "字符")
                        DesktopStat(value = note.tags.size.toString(), label = "标签")
                        DesktopStat(
                            value = note.content.lines().count { it.isNotBlank() }.toString(),
                            label = "段落"
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                        DesktopKeyValue(
                            label = "更新时间",
                            value = relativeTimeLabel(now, note.updatedAt)
                        )
                    }
                    if (note.tags.isNotEmpty()) {
                        DesktopSectionLabel("标签")
                        FlowRow(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            note.tags.forEach { TagPill(text = "#$it") }
                        }
                    }
                    DesktopSectionLabel("标识")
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
                        DesktopStat(value = pageCount.toString(), label = "文档")
                        DesktopStat(value = edgeCount.toString(), label = "引用边")
                        DesktopStat(value = topics.size.toString(), label = "网络")
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        color = scheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    if (page == null) {
                        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            InspectorHint("未选中文档")
                        }
                    } else {
                        DesktopSectionLabel("当前文档")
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
                                DesktopKeyValue(label = "引用", value = "$citationCount 条")
                                DesktopKeyValue(label = "被引用", value = "$backlinkCount 条")
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                DesktopSectionView.Settings -> {
                    Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                        Column {
                            DesktopKeyValue(label = "平台", value = "Windows / desktop")
                            DesktopKeyValue(label = "本地优先", value = "是")
                            Spacer(modifier = Modifier.height(10.dp))
                            InspectorText("数据只存在本机；不联网也能用。")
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
    val themeMode by container.settings.themeMode.collectAsState()
    val motionPreference by container.settings.motion.collectAsState()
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
                text = "设置",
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
                text = "偏好、数据位置与版本信息。所有内容只保存在这台电脑上。",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 20.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.8f))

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

            SettingsRow(title = "减少动态效果", description = "开启后页面直接切换、头图静止、卡片按下不再缩放；颜色渐变保留。") {
                DesktopSegmented(
                    options = listOf("跟随系统", "开启", "关闭"),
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

            SettingsRow(title = "数据位置", description = "笔记、百科与图片都在本机；卸载应用不会自动删除。") {
                MonoValue("%APPDATA%\\ASD\\Plume")
            }

            SettingsRow(title = "文件关联", description = "双击 .md 用羽记打开；也可用 scripts\\associate-windows.cmd 注册或取消。") {
                MonoValue("HKCU\\Software\\Classes\\Plume.md")
            }

            SettingsRow(title = "关于", description = "羽记 Plume · KMP + Compose Multiplatform。") {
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
