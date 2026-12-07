package com.asd.plume.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.di.AppContainer
import com.asd.plume.domain.Note
import com.asd.plume.domain.Topic
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.navigation.DraftRequests
import com.asd.plume.navigation.NoteDraft
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.BrandMark
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import kotlinx.coroutines.flow.SharedFlow
import com.asd.plume.ui.wiki.WikiGraphScreen
import com.asd.plume.ui.wiki.WikiLintScreen
import com.asd.plume.ui.wiki.WikiOrbitScreen
import com.asd.plume.wiki.ReferenceType

/** 详情区的标签页：一篇笔记 / 一篇文档 / 一篇尚未保存的草稿。 */
private sealed interface DesktopTab {
    val key: String

    data class Note(val id: String) : DesktopTab {
        override val key: String get() = "note:$id"
    }

    data class Page(val path: String) : DesktopTab {
        override val key: String get() = "page:$path"
    }

    /** 草稿用 composerKey 区分，同一时刻最多一个。 */
    data class Draft(val composerKey: Int) : DesktopTab {
        override val key: String get() = "draft"
    }
}

/** 桌面工具页：在内容区整屏接管，返回后回到三栏。 */
private sealed interface DesktopTool {
    data object Graph : DesktopTool
    data object Lint : DesktopTool
    data class Orbit(val topicId: String?) : DesktopTool
}

/**
 * Windows 桌面工作区：左导航 / 中列表 / 右详情 + 可开关信息侧栏。
 *
 * 设计取向与手机版相反：
 * - 手机是「一屏一件事」的栈式导航；桌面是「三栏常驻、只换内容」的编辑器范式。
 * - 选择发生在列表里，详情区不提供返回；关掉详情不是离开页面，只是取消选中。
 * - 侧栏承载导航（标签/知识网络）与工具（图谱/体检/3D），不抢占主内容宽度。
 */
@Composable
fun DesktopWorkspace(
    container: AppContainer,
    modifier: Modifier = Modifier,
    commands: SharedFlow<AppCommand> = AppCommands.commands,
    handleExternalDrafts: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val notes by container.noteRepository.observeNotes().collectAsState(initial = emptyList())
    val pages by container.wikiRepository.observePages().collectAsState()
    val graph by container.wikiRepository.observeGraph().collectAsState()
    val topics by container.topicRepository.observeTopics().collectAsState(initial = emptyList())

    var paneWidths by remember { mutableStateOf(loadDesktopPaneWidths()) }
    var section by remember { mutableStateOf(DesktopSectionView.Notes) }
    var sidebarOpen by remember { mutableStateOf(true) }
    var inspectorOpen by remember { mutableStateOf(false) }

    var selectedNoteId by remember { mutableStateOf<String?>(null) }
    var composerKey by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf<NoteDraft?>(null) }

    // 标签页：打开过的笔记/文档都留在条上，关闭才移除（D32）。
    var tabs by remember { mutableStateOf<List<DesktopTab>>(emptyList()) }
    var activeTab by remember { mutableStateOf<DesktopTab?>(null) }

    var selectedPage by remember { mutableStateOf<String?>(null) }
    var selectedTopic by remember { mutableStateOf<String?>(null) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }

    var tool by remember { mutableStateOf<DesktopTool?>(null) }

    fun activate(tab: DesktopTab) {
        if (tabs.none { it.key == tab.key }) tabs = tabs + tab
        activeTab = tab
        when (tab) {
            is DesktopTab.Note -> {
                section = DesktopSectionView.Notes
                selectedNoteId = tab.id
                selectedPage = null
                draft = null
            }

            is DesktopTab.Page -> {
                section = DesktopSectionView.Wiki
                selectedPage = tab.path
            }

            is DesktopTab.Draft -> {
                section = DesktopSectionView.Notes
                selectedNoteId = null
                selectedPage = null
            }
        }
    }

    fun openNote(id: String) = activate(DesktopTab.Note(id))

    fun openPage(path: String) = activate(DesktopTab.Page(path))

    fun openDraft(incoming: NoteDraft) {
        composerKey += 1
        draft = incoming
        activate(DesktopTab.Draft(composerKey))
    }

    fun startNewNote() {
        composerKey += 1
        draft = null
        activate(DesktopTab.Draft(composerKey))
    }

    fun closeTab(tab: DesktopTab) {
        val remaining = tabs.filterNot { it.key == tab.key }
        tabs = remaining
        if (activeTab?.key != tab.key) return
        val next = remaining.lastOrNull()
        activeTab = next
        when (next) {
            null -> {
                selectedNoteId = null
                selectedPage = null
                draft = null
            }

            is DesktopTab.Note -> {
                section = DesktopSectionView.Notes
                selectedNoteId = next.id
                selectedPage = null
                draft = null
            }

            is DesktopTab.Page -> {
                section = DesktopSectionView.Wiki
                selectedPage = next.path
            }

            is DesktopTab.Draft -> {
                selectedNoteId = null
                selectedPage = null
            }
        }
    }

    LaunchedEffect(commands) {
        commands.collect { command ->
            when (command) {
                AppCommand.ToggleInspector -> {
                    inspectorOpen = !inspectorOpen
                }

                AppCommand.NewNote -> startNewNote()

                AppCommand.CloseTab -> activeTab?.let { closeTab(it) }

                else -> Unit
            }
        }
    }

    // 首屏自动选中最新笔记：桌面范式是「列表 + 详情」常驻，空白详情会让窗口显得没加载完。
    var autoSelected by remember { mutableStateOf(false) }
    LaunchedEffect(notes) {
        if (!autoSelected && selectedNoteId == null && draft == null && section == DesktopSectionView.Notes) {
            notes.firstOrNull()?.let {
                openNote(it.id)
                autoSelected = true
            }
        }
    }

    LaunchedEffect(handleExternalDrafts) {
        if (!handleExternalDrafts) return@LaunchedEffect
        DraftRequests.requests.collect { drafts ->
            if (drafts.isEmpty()) return@collect
            DraftRequests.consume()
            drafts.firstOrNull()?.let { incoming -> openDraft(incoming) }
        }
    }

    val current = tool
    if (current != null) {
        Box(modifier = modifier.fillMaxSize().background(scheme.background)) {
            when (current) {
                DesktopTool.Graph -> WikiGraphScreen(
                    repository = container.wikiRepository,
                    onBack = { tool = null },
                    onOpenPage = { path ->
                        openPage(path)
                        tool = null
                    }
                )

                DesktopTool.Lint -> WikiLintScreen(
                    repository = container.wikiRepository,
                    onBack = { tool = null },
                    onOpenPage = { path ->
                        openPage(path)
                        tool = null
                    }
                )

                is DesktopTool.Orbit -> WikiOrbitScreen(
                    repository = container.wikiRepository,
                    topics = topics,
                    topicId = current.topicId,
                    onBack = { tool = null },
                    onOpenPage = { path ->
                        openPage(path)
                        tool = null
                    }
                )
            }
        }
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 窗口变窄时先压信息栏、再压列表栏，保证正文至少 380dp：
        // 否则标题会被挤成竖排、表格只剩一个字宽，还不如把侧栏收起来。
        val sidebarWidth = if (sidebarOpen) paneWidths.sidebar else 0.dp
        val inspectorVisible = inspectorOpen && section != DesktopSectionView.Settings
        val maxInspector = (maxWidth - sidebarWidth - paneWidths.list - 440.dp)
            .coerceAtLeast(240.dp)
        val inspectorWidth = paneWidths.inspector.coerceAtMost(maxInspector)
        val maxList = (maxWidth - sidebarWidth -
            (if (inspectorVisible) inspectorWidth else 0.dp) - 440.dp).coerceAtLeast(280.dp)
        val listWidth = paneWidths.list.coerceAtMost(maxList)

        Row(modifier = Modifier.fillMaxSize().background(scheme.background)) {
        if (sidebarOpen) {
            DesktopSidebar(
                section = section,
                onSection = { next ->
                    section = next
                    if (next != DesktopSectionView.Notes) draft = null
                },
                notes = notes,
                topics = topics,
                selectedTopic = selectedTopic,
                onSelectTopic = { selectedTopic = it; section = DesktopSectionView.Wiki },
                noteTags = notes.flatMap { it.tags }.distinct().sorted(),
                tagFilter = tagFilter,
                onTag = { tag -> tagFilter = tag; section = DesktopSectionView.Notes },
                onOpenGraph = { tool = DesktopTool.Graph },
                onOpenLint = { tool = DesktopTool.Lint },
                onOpenOrbit = { tool = DesktopTool.Orbit(selectedTopic) },
                onCollapse = { sidebarOpen = false },
                width = sidebarWidth
            )
            ResizeHandle(onDelta = { delta ->
                paneWidths = paneWidths.copy(sidebar = paneWidths.sidebar + delta).clamped()
            }, onDragEnd = { saveDesktopPaneWidths(paneWidths) })
        }

        if (section != DesktopSectionView.Settings) {
            Column(modifier = Modifier.width(listWidth).fillMaxHeight()) {
                DesktopListPane(
                    section = section,
                    notes = notes,
                    pages = pages,
                    topics = topics,
                    selectedNoteId = selectedNoteId,
                    selectedPage = selectedPage,
                    selectedTopic = selectedTopic,
                    tagFilter = tagFilter,
                    search = search,
                    onSearch = { search = it },
                    onOpenSidebar = { sidebarOpen = true },
                    onPickNote = { note -> openNote(note.id) },
                    onPickPage = { page -> openPage(page.path) },
                    onNewNote = { startNewNote() },
                    onClearFilters = { selectedTopic = null; tagFilter = null; search = "" },
                    onToggleInspector = { inspectorOpen = !inspectorOpen },
                    sidebarCollapsed = !sidebarOpen
                )
            }
            ResizeHandle(onDelta = { delta ->
                paneWidths = paneWidths.copy(list = paneWidths.list + delta).clamped()
            }, onDragEnd = { saveDesktopPaneWidths(paneWidths) })
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            // 设置是全屏页，没有「文档/笔记」概念；留一排标签只会让右上角显得空。
            if (section != DesktopSectionView.Settings) {
            DesktopTabStrip(
                tabs = tabs,
                activeTab = activeTab,
                titleOf = { tab ->
                    when (tab) {
                        is DesktopTab.Note -> notes.firstOrNull { it.id == tab.id }?.title ?: "笔记"
                        is DesktopTab.Page -> pages.firstOrNull { it.path == tab.path }?.title ?: "文档"
                        is DesktopTab.Draft -> draft?.title?.takeIf { it.isNotBlank() } ?: "新笔记"
                    }
                },
                onActivate = { tab -> if (tab.key != activeTab?.key) activate(tab) },
                onClose = { tab -> closeTab(tab) }
            )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (section) {
                DesktopSectionView.Notes -> DesktopNotesDetail(
                    container = container,
                    selectedNoteId = selectedNoteId,
                    draft = draft,
                    composerKey = composerKey,
                    onSaved = { id ->
                        selectedNoteId = id
                        draft = null
                        tabs = tabs.map { if (it is DesktopTab.Draft) DesktopTab.Note(id) else it }
                        activeTab = DesktopTab.Note(id)
                    },
                    onDeleted = {
                        val tab = activeTab
                        if (tab != null) closeTab(tab) else { selectedNoteId = null; composerKey += 1 }
                    },
                    onDraftConsumed = { draft = null },
                    onNewNote = { startNewNote() }
                )

                DesktopSectionView.Wiki -> {
                    val path = selectedPage
                    if (path == null) {
                        DesktopEmptyDetail(
                            icon = AppIconKind.Wiki,
                            title = "选择一篇文档",
                            message = "左侧是知识网络，中间是文档列表；选中后在这里阅读全文、引用与反链。"
                        )
                    } else {
                        DesktopWikiPagePane(
                            repository = container.wikiRepository,
                            path = path,
                            shareService = container.shareService,
                            onOpenPage = { target -> openPage(target) }
                        )
                    }
                }

                DesktopSectionView.Settings -> DesktopSettingsPane(container)
            }
            }
        }

        if (inspectorOpen && section != DesktopSectionView.Settings) {
            ResizeHandle(onDelta = { delta ->
                paneWidths = paneWidths.copy(inspector = paneWidths.inspector - delta).clamped()
            }, onDragEnd = { saveDesktopPaneWidths(paneWidths) })
            DesktopInspector(
                section = section,
                note = notes.firstOrNull { it.id == selectedNoteId },
                page = pages.firstOrNull { it.path == selectedPage },
                pageCount = pages.size,
                edgeCount = graph.edges.size,
                citationCount = if (selectedPage == null) {
                    0
                } else {
                    graph.edges.count { it.sourceId == selectedPage && it.type == ReferenceType.Citation }
                },
                backlinkCount = if (selectedPage == null) {
                    0
                } else {
                    graph.edges.count { it.targetId == selectedPage }
                },
                topics = topics,
                width = inspectorWidth,
                onToggle = { inspectorOpen = false }
            )
        }
        }
    }
}

/**
 * 可拖拽的分栏手柄：视觉上是 1dp 线，命中区 7dp，方便鼠标抓住。
 *
 * - 悬停时线变主色，给出「这里能拖」的提示（桌面端没有触屏的按下反馈）。
 * - 每个拖动结束才写偏好，避免拖动过程里频繁 flush。
 */
@Composable
private fun ResizeHandle(onDelta: (Dp) -> Unit, onDragEnd: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    // pointerInput 的 key 只有 density：拖拽期间 UI 重组不会重建手势块，
    // 所以回调必须经过 rememberUpdatedState，否则读到的是首次组合时旧宽度。
    val latestDelta by rememberUpdatedState(onDelta)
    val latestEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(7.dp)
            .hoverable(interaction)
            .pointerInput(density) {
                detectHorizontalDragGestures(
                    onDragEnd = { latestEnd() },
                    onDragCancel = { latestEnd() }
                ) { change, dragAmount ->
                    change.consume()
                    latestDelta(with(density) { dragAmount.toDp() })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (hovered) 2.dp else 1.dp)
                .background(
                    if (hovered) scheme.primary.copy(alpha = 0.55f)
                    else scheme.outlineVariant.copy(alpha = 0.35f)
                )
        )
    }
}

@Composable
private fun VerticalRule() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    )
}

@Composable
private fun DesktopSidebar(
    section: DesktopSectionView,
    onSection: (DesktopSectionView) -> Unit,
    notes: List<Note>,
    topics: List<Topic>,
    selectedTopic: String?,
    onSelectTopic: (String?) -> Unit,
    noteTags: List<String>,
    tagFilter: String?,
    onTag: (String) -> Unit,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit,
    onOpenOrbit: () -> Unit,
    onCollapse: () -> Unit,
    width: Dp
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(scheme.surfaceContainerLow)
            .padding(vertical = Spacing.md)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.headerHeight)
                .padding(start = Spacing.md, end = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrandMark(size = 28.dp, iconSize = 15.dp)
            Spacer(modifier = Modifier.width(Spacing.sm))
            Text(
                text = "羽记",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Spacer(modifier = Modifier.weight(1f))
            DesktopIconButton(kind = AppIconKind.Back, onClick = onCollapse)
        }

        Spacer(modifier = Modifier.height(Spacing.xs))

        SidebarItem(
            icon = AppIconKind.Notes,
            label = "笔记",
            trailing = notes.size.toString(),
            selected = section == DesktopSectionView.Notes,
            onClick = { onSection(DesktopSectionView.Notes) }
        )
        SidebarItem(
            icon = AppIconKind.Wiki,
            label = "百科",
            trailing = null,
            selected = section == DesktopSectionView.Wiki,
            onClick = { onSection(DesktopSectionView.Wiki) }
        )
        SidebarItem(
            icon = AppIconKind.Settings,
            label = "设置",
            trailing = null,
            selected = section == DesktopSectionView.Settings,
            onClick = { onSection(DesktopSectionView.Settings) }
        )

        // 标签与知识网络共用一段滚动区：标签少时不会把知识网络顶到窗口中部留下空洞。
        Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            SidebarGroup("标签")
            noteTags.forEach { tag ->
                SidebarItem(
                    icon = null,
                    label = "#$tag",
                    trailing = notes.count { tag in it.tags }.toString(),
                    selected = tagFilter == tag && section == DesktopSectionView.Notes,
                    onClick = { onTag(tag) },
                    dense = true
                )
            }
            if (noteTags.isEmpty()) {
                Text(
                    text = "还没有标签",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                )
            }

            SidebarGroup("知识网络")
            SidebarItem(
                icon = null,
                label = "全部网络",
                trailing = null,
                selected = selectedTopic == null && section == DesktopSectionView.Wiki,
                onClick = { onSelectTopic(null) },
                dense = true
            )
            topics.forEach { topic ->
                SidebarItem(
                    icon = null,
                    label = topic.name,
                    trailing = null,
                    selected = selectedTopic == topic.id && section == DesktopSectionView.Wiki,
                    onClick = { onSelectTopic(topic.id) },
                    dense = true
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            color = scheme.outlineVariant.copy(alpha = 0.4f)
        )
        SidebarAction(icon = AppIconKind.Graph, label = "引用图谱", onClick = onOpenGraph)
        SidebarAction(icon = AppIconKind.Lint, label = "结构体检", onClick = onOpenLint)
        SidebarAction(icon = AppIconKind.Sparkle, label = "3D 知识网络", onClick = onOpenOrbit)
        Spacer(modifier = Modifier.height(Spacing.xs))
    }
}

@Composable
private fun SidebarGroup(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier.padding(start = Spacing.lg, top = Spacing.lg, bottom = Spacing.xs)
    )
}

@Composable
private fun SidebarItem(
    icon: AppIconKind?,
    label: String,
    trailing: String?,
    selected: Boolean,
    onClick: () -> Unit,
    dense: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    DesktopRow(
        onClick = onClick,
        selected = selected,
        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 1.dp),
        contentPadding = PaddingValues(
            horizontal = Spacing.sm,
            vertical = if (dense) 6.dp else 7.dp
        )
    ) {
        if (icon != null) {
            AppIcon(
                kind = icon,
                size = 15.dp,
                tint = if (selected) scheme.primary else scheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(Spacing.sm))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun SidebarAction(icon: AppIconKind, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DesktopRow(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 7.dp)
    ) {
        AppIcon(kind = icon, size = 15.dp, tint = scheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
    }
}

/**
 * 详情区的标签条：打开过的笔记/文档留在条上，点一下切回，× 关闭。
 *
 * 视觉上把激活页做成「贴住正文的白色页签」：条底是浅灰，页签是 surface，
 * 下沿不留线，读起来像是纸页直接压在工作台上，而不是又一个彩色胶囊。
 */
@Composable
private fun DesktopTabStrip(
    tabs: List<DesktopTab>,
    activeTab: DesktopTab?,
    titleOf: (DesktopTab) -> String,
    onActivate: (DesktopTab) -> Unit,
    onClose: (DesktopTab) -> Unit
) {
    if (tabs.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(DesktopMetrics.tabStripHeight)
            .background(scheme.surfaceContainerLow)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        tabs.forEach { tab ->
            DesktopTabItem(
                title = titleOf(tab),
                active = tab.key == activeTab?.key,
                onActivate = { onActivate(tab) },
                onClose = { onClose(tab) }
            )
        }
    }
}

@Composable
private fun DesktopTabItem(
    title: String,
    active: Boolean,
    onActivate: () -> Unit,
    onClose: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(topStart = Radius.xs, topEnd = Radius.xs)
    Box(
        modifier = Modifier
            .height(DesktopMetrics.tabStripHeight)
            .clip(shape)
            .background(
                when {
                    active -> scheme.surface
                    hovered -> scheme.onSurface.copy(alpha = 0.045f)
                    else -> Color.Transparent
                }
            )
            // 激活页签顶上一道 2dp 主色线：白底页签在浅色条上不够醒目，这道线给出明确的「当前页」。
            .drawBehind {
                if (active) {
                    drawRect(color = scheme.primary, size = Size(size.width, 2.dp.toPx()))
                }
            }
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onActivate)
    ) {
        Row(
            modifier = Modifier
                .height(DesktopMetrics.tabStripHeight)
                .padding(start = Spacing.md, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 168.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            // 关闭键只在当前标签或悬停时出现：一排常驻的 × 是桌面标签条最吵的东西。
            if (active || hovered) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onClose)
                        .padding(4.dp)
                ) {
                    AppIcon(
                        kind = AppIconKind.Close,
                        size = 12.dp,
                        tint = if (active) {
                            scheme.onSurfaceVariant.copy(alpha = 0.8f)
                        } else {
                            scheme.onSurfaceVariant.copy(alpha = 0.7f)
                        }
                    )
                }
            }
        }
    }
}
