package com.asd.plume.ui.notes

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.domain.Note
import com.asd.plume.domain.NoteRepository
import com.asd.plume.domain.TopicRepository
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.navigation.Screen
import com.asd.plume.platform.nowMillis
import com.asd.plume.ui.components.AppBottomBar
import com.asd.plume.ui.components.AppCard
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.ChipRow
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.BrandMark
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.HeroHeader
import com.asd.plume.ui.components.PillSearchField
import com.asd.plume.ui.components.RoundIconAction
import com.asd.plume.ui.components.SectionHeader
import com.asd.plume.ui.components.TopicChip
import com.asd.plume.ui.components.TagPill
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.theme.Border
import com.asd.plume.ui.theme.LocalPlumePalette
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.theme.pressScale
import com.asd.plume.util.relativeTimeLabel
import kotlinx.coroutines.launch

/**
 * 笔记首页：渐变头图 + 统计 + 胶囊搜索 + 卡片列表。
 *
 * 顶部不再用 TopAppBar：移动端首屏信息密度低，头图能同时承担标题、副标题与统计。
 */
@Composable
fun NotesListScreen(
    repository: NoteRepository,
    onCreateNote: () -> Unit,
    onOpenNote: (String) -> Unit,
    onSelectTab: (Screen) -> Unit
) {
    val notes by repository.observeNotes().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    // 桌面端 Ctrl+F：把焦点送进搜索框（移动端没有这个入口，逻辑无害）
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        AppCommands.commands.collect { if (it == AppCommand.Search) searchFocus.requestFocus() }
    }

    // 标签是文档的归类方式：每条笔记可以有多个标签，列表按标签筛选。
    val allTags = remember(notes) { notes.flatMap { it.tags }.distinct().sorted() }
    val visibleNotes = remember(notes, query, selectedTag) {
        notes.filter { note ->
            val tagOk = selectedTag == null || selectedTag in note.tags
            val queryOk = query.isBlank() ||
                note.title.contains(query, ignoreCase = true) ||
                note.content.contains(query, ignoreCase = true) ||
                note.tags.any { it.contains(query, ignoreCase = true) }
            tagOk && queryOk
        }
    }
    val now = remember(notes) { nowMillis() }
    val tagCount = allTags.size
    // 删除是破坏性操作：卡片右键与垃圾桶图标都走同一个二次确认（D26）。
    var pendingDelete by remember { mutableStateOf<Note?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { AppBottomBar(selected = Screen.Notes, onSelect = onSelectTab) },
        floatingActionButton = { CreateNoteFab(onClick = onCreateNote) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Spacing.screenHorizontal,
                end = Spacing.screenHorizontal,
                top = Spacing.md,
                // 底部导航栏的占位已经由 Scaffold 的 innerPadding 给出；
                // 这里只留一个小间距，最后一张卡片直接贴在导航栏上方，不再留 FAB 的整块空白。
                bottom = Spacing.md
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item(key = "hero") {
                HeroHeader(
                    title = I18n.t("羽记", "Plume"),
                    subtitle = I18n.t("知识，连接成网。", "Knowledge, connected."),
                    stats = listOf(
                        notes.size.toString() to I18n.t("条笔记", "notes"),
                        tagCount.toString() to I18n.t("个标签", "tags"),
                        visibleNotes.count { it.tags.isNotEmpty() }.toString() to I18n.t("有标签", "tagged")
                    ),
                    header = {
                        BrandMark(size = 26.dp, iconSize = 15.dp)
                        Spacer(modifier = Modifier.width(Spacing.sm))
                        Text(
                            text = "PLUME",
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                )
            }
            item(key = "search") {
                PillSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = I18n.t("搜索标题、正文或标签", "Search titles, text or tags"),
                    focusRequester = searchFocus
                )
            }
            if (allTags.isNotEmpty()) {
                item(key = "tags") {
                    ChipRow {
                        item {
                            TopicChip(
                                text = I18n.t("全部", "All"),
                                selected = selectedTag == null,
                                onClick = { selectedTag = null }
                            )
                        }
                        allTags.forEach { tag ->
                            item(key = tag) {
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
            item(key = "section") {
                SectionHeader(
                    title = if (query.isBlank()) I18n.t("最近更新", "Recently updated") else I18n.t("搜索结果", "Search results"),
                    count = visibleNotes.size
                )
            }

            if (visibleNotes.isEmpty()) {
                item(key = "empty") {
                    if (notes.isEmpty()) {
                        EmptyState(
                            icon = AppIconKind.Notes,
                            title = I18n.t("还没有笔记", "No notes yet"),
                            message = I18n.t("点右下角的加号，写下第一条想法", "Tap + in the corner to write your first thought")
                        )
                    } else {
                        EmptyState(
                            icon = AppIconKind.Search,
                            title = I18n.t("没有匹配的笔记", "No matching notes"),
                            message = I18n.t("换个关键词试试，或清空搜索", "Try another keyword or clear the search")
                        )
                    }
                }
            } else {
                items(visibleNotes, key = { it.id }) { note ->
                    NoteCard(
                        note = note,
                        now = now,
                        onOpen = { onOpenNote(note.id) },
                        onRequestDelete = { pendingDelete = note },
                        // 搜索 / 标签筛选时，剩下的卡片滑到新位置，而不是整列瞬间跳变
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(I18n.t("删除这条笔记？", "Delete this note?")) },
            text = { Text(I18n.t("「${target.title}」将从本地数据库删除，无法撤销。", "“${target.title}” will be removed from the local database. This cannot be undone.")) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { repository.delete(target.id) }
                    pendingDelete = null
                }) { Text(I18n.t("删除", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(I18n.t("取消", "Cancel")) }
            }
        )
    }
}

/** 新建按钮：图标里那三档靛蓝做成渐变，白色加号。 */
@Composable
private fun CreateNoteFab(onClick: () -> Unit) {
    val palette = LocalPlumePalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        contentColor = Color.White,
        shadowElevation = 8.dp,
        modifier = Modifier
            .width(56.dp)
            .height(56.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(palette.brandDeep, palette.brand))),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                kind = AppIconKind.Plus,
                size = 24.dp,
                tint = Color.White
            )
        }
    }
}

@Composable
private fun NoteCard(
    note: Note,
    now: Long,
    onOpen: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val palette = LocalPlumePalette.current
    val clipboard = LocalClipboardManager.current
    var menuExpanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Box(modifier = modifier) {
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                // 缩放在 clip 之前：整张卡片连描边一起「按下去」
                .pressScale(interaction)
                .clip(RoundedCornerShape(Radius.card))
                .onSecondaryClick { menuExpanded = true }
                .clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = onOpen)
        ) {
            Row(modifier = Modifier.height(intrinsicSize = androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                // 左侧色条：靛蓝到长春花的竖向渐变，像夹在书里的一枚书签
                Box(
                    modifier = Modifier
                        .width(Border.accent)
                        .fillMaxHeight()
                        .background(Brush.verticalGradient(listOf(palette.brand, palette.brandSoft)))
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = note.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        RoundIconAction(
                            kind = AppIconKind.Trash,
                            contentDescription = I18n.t("删除笔记", "Delete note"),
                            onClick = onRequestDelete,
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                    if (note.content.isNotBlank()) {
                        Text(
                            text = note.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                    ) {
                        note.tags.take(3).forEach { tag -> TagPill(text = "#$tag") }
                        Spacer(modifier = Modifier.weight(1f))
                        AppIcon(
                            kind = AppIconKind.Clock,
                            size = 13.dp,
                            tint = scheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                        Text(
                            text = relativeTimeLabel(now, note.updatedAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 右键菜单（D26）：与页面主题一致的 DropdownMenu，不用 AWT ContextMenuArea。
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(I18n.t("打开", "Open")) },
                onClick = {
                    menuExpanded = false
                    onOpen()
                }
            )
            DropdownMenuItem(
                text = { Text(I18n.t("复制标题", "Copy title")) },
                onClick = {
                    menuExpanded = false
                    clipboard.setText(AnnotatedString(note.title))
                }
            )
            DropdownMenuItem(
                text = { Text(I18n.t("删除…", "Delete…")) },
                onClick = {
                    menuExpanded = false
                    onRequestDelete()
                }
            )
        }
    }
}

/** 桌面右键（次要键按下）：弹卡片上下文菜单；移动端没有右键，事件不会触发。 */
private fun Modifier.onSecondaryClick(onClick: () -> Unit): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onClick()
            }
        }
    }
}
