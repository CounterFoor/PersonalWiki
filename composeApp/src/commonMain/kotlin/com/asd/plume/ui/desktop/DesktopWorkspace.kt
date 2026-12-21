package com.asd.plume.ui.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import com.asd.plume.i18n.I18n
import com.asd.plume.navigation.Screen
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.BrandMark
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Border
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
    data object Sources : DesktopTool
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
    handleExternalDrafts: Boolean = true,
    /** 仅预览/截图用：`PLUME_START` 指定的起始屏；正常启动是笔记列表。 */
    initialScreen: Screen = Screen.Notes
) {
    val scheme = MaterialTheme.colorScheme
    val notes by container.noteRepository.observeNotes().collectAsState(initial = emptyList())
    val pages by container.wikiRepository.observePages().collectAsState()
    val graph by container.wikiRepository.observeGraph().collectAsState()
    val topics by container.topicRepository.observeTopics().collectAsState(initial = emptyList())

    var paneWidths by remember { mutableStateOf(loadDesktopPaneWidths()) }
    val initialPage = (initialScreen as? Screen.WikiPage)?.path
    var section by remember {
        mutableStateOf(
            when (initialScreen) {
                Screen.Wiki, is Screen.WikiPage -> DesktopSectionView.Wiki
                Screen.Settings -> DesktopSectionView.Settings
                else -> DesktopSectionView.Notes
            }
        )
    }
    var sidebarOpen by remember { mutableStateOf(true) }
    var inspectorOpen by remember { mutableStateOf(false) }

    var selectedNoteId by remember { mutableStateOf<String?>(null) }
    var composerKey by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf<NoteDraft?>(null) }

    // 标签页：打开过的笔记/文档都留在条上，关闭才移除（D32）。
    var tabs by remember {
        mutableStateOf(if (initialPage != null) listOf<DesktopTab>(DesktopTab.Page(initialPage)) else emptyList())
    }
    var activeTab by remember {
        mutableStateOf<DesktopTab?>(if (initialPage != null) DesktopTab.Page(initialPage) else null)
    }

    var selectedPage by remember { mutableStateOf(initialPage) }
    var selectedTopic by remember { mutableStateOf<String?>(null) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }

    var tool by remember {
        mutableStateOf<DesktopTool?>(
            when (initialScreen) {
                Screen.WikiGraph -> DesktopTool.Graph
                Screen.WikiLint -> DesktopTool.Lint
                is Screen.WikiOrbit -> DesktopTool.Orbit(initialScreen.topicId)
                else -> null
            }
        )
    }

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

    // 侧栏切换分区时让页签高亮与详情内容保持一致：优先激活该分区最近的一个页签。
    fun showSection(next: DesktopSectionView) {
        if (next == DesktopSectionView.Settings) {
            section = next
            return
        }
        val match = when (next) {
            DesktopSectionView.Notes -> tabs.lastOrNull { it is DesktopTab.Note || it is DesktopTab.Draft }
            DesktopSectionView.Wiki -> tabs.lastOrNull { it is DesktopTab.Page }
            else -> null
        }
        if (match != null) activate(match) else { section = next; activeTab = null }
        if (next != DesktopSectionView.Notes) draft = null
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

                AppCommand.ToggleSidebar -> { sidebarOpen = !sidebarOpen }

                AppCommand.OpenGraph -> tool = DesktopTool.Graph

                AppCommand.OpenLint -> tool = DesktopTool.Lint

                AppCommand.OpenOrbit -> tool = DesktopTool.Orbit(selectedTopic)

                AppCommand.OpenSources -> tool = DesktopTool.Sources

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

                DesktopTool.Sources -> DesktopSourcesScreen(
                    repository = container.wikiRepository,
                    onBack = { tool = null }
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
        // 窗口变窄时先压信息栏、再压列表栏，保证正文至少 440dp：
        // 否则标题会被挤成竖排、表格只剩一个字宽，还不如把侧栏收起来。
        val sidebarWidth = if (sidebarOpen) paneWidths.sidebar else 0.dp
        val inspectorVisible = inspectorOpen && section != DesktopSectionView.Settings
        val maxInspector = (maxWidth - sidebarWidth - paneWidths.list - 440.dp)
            .coerceAtLeast(240.dp)
        val inspectorWidth = paneWidths.inspector.coerceAtMost(maxInspector)
        val maxList = (maxWidth - sidebarWidth -
            (if (inspectorVisible) inspectorWidth else 0.dp) - 440.dp).coerceAtLeast(280.dp)
        val listWidth = paneWidths.list.coerceAtMost(maxList)
        val dark = scheme.background.luminance() < 0.25f
        // 列表是「索引纸」：比详情稿纸深一档、带一点沙色；深色主题下比详情更暗。
        val listPaper = if (dark) scheme.surfaceContainerLow else Color(0xFFF7F3EB)
        // 侧栏与顶栏都落在 background 这一档，和索引纸、稿纸形成一条连续的暖色明度台阶。
        val railBg = SideRail.background

        // 侧栏 + 索引纸 + 稿纸：三块同族暖色平铺相接，1dp 发丝线就是唯一的分栏线，不再有浮起的卡片。
        Row(modifier = Modifier.fillMaxSize().background(scheme.surface)) {
            if (sidebarOpen) {
                DesktopSidebar(
                    section = section,
                    onSection = { next -> showSection(next) },
                    onNewNote = { startNewNote() },
                    notes = notes,
                    topics = topics,
                    selectedTopic = selectedTopic,
                    onSelectTopic = { selectedTopic = it; showSection(DesktopSectionView.Wiki) },
                    noteTags = notes.flatMap { it.tags }.distinct().sorted(),
                    tagFilter = tagFilter,
                    onTag = { tag -> tagFilter = tag; showSection(DesktopSectionView.Notes) },
                    onOpenGraph = { tool = DesktopTool.Graph },
                    onOpenLint = { tool = DesktopTool.Lint },
                    onOpenOrbit = { tool = DesktopTool.Orbit(selectedTopic) },
                    onOpenSources = { tool = DesktopTool.Sources },
                    onCollapse = { sidebarOpen = false },
                    width = sidebarWidth
                )
                ResizeHandle(backdrop = railBg, line = SideRail.divider, onDelta = { delta ->
                    paneWidths = paneWidths.copy(sidebar = paneWidths.sidebar + delta).clamped()
                }, onDragEnd = { saveDesktopPaneWidths(paneWidths) })
            }

            if (section != DesktopSectionView.Settings) {
                Box(
                    modifier = Modifier
                        .width(listWidth)
                        .fillMaxHeight()
                        .background(listPaper)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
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
                }
                ResizeHandle(backdrop = listPaper, onDelta = { delta ->
                    paneWidths = paneWidths.copy(list = paneWidths.list + delta).clamped()
                }, onDragEnd = { saveDesktopPaneWidths(paneWidths) })
            }

            if (section == DesktopSectionView.Settings) {
                // 设置是独立一页：整张稿纸铺满，不参与三栏的挤压计算。
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(scheme.surface)
                ) {
                    DesktopSettingsPane(container)
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(scheme.surface)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // 页签贴在纸面顶上；没有打开的页签时不占位置。
                            DesktopTabStrip(
                                tabs = tabs,
                                activeTab = activeTab,
                                titleOf = { tab ->
                                    when (tab) {
                                        is DesktopTab.Note -> notes.firstOrNull { it.id == tab.id }?.title ?: I18n.t("笔记", "Note")
                                        is DesktopTab.Page -> pages.firstOrNull { it.path == tab.path }?.title ?: I18n.t("文档", "Document")
                                        is DesktopTab.Draft -> draft?.title?.takeIf { it.isNotBlank() } ?: I18n.t("新笔记", "New note")
                                    }
                                },
                                onActivate = { tab -> if (tab.key != activeTab?.key) activate(tab) },
                                onClose = { tab -> closeTab(tab) }
                            )

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                when (section) {
                                    DesktopSectionView.Notes -> DesktopNotesDetail(
                                        container = container,
                                        selectedNoteId = selectedNoteId,
                                        draft = draft,
                                        composerKey = composerKey,
                                        creatingDraft = activeTab is DesktopTab.Draft && draft == null,
                                        onSaved = { id ->
                                            selectedNoteId = id
                                            draft = null
                                            tabs = tabs.map { if (it is DesktopTab.Draft) DesktopTab.Note(id) else it }
                                            activeTab = DesktopTab.Note(id)
                                        },
                                        onDeleted = {
                                            val tab = activeTab
                                            if (tab != null) {
                                                closeTab(tab)
                                            } else {
                                                selectedNoteId = null
                                                composerKey += 1
                                            }
                                        },
                                        onDraftConsumed = { draft = null },
                                        onNewNote = { startNewNote() }
                                    )

                                    // 百科详情是只读的，切换文档时淡入淡出即可；
                                    // 笔记详情持有编辑状态（草稿 / 光标 / 未保存内容），不能被动画拆掉重建，所以不包。
                                    DesktopSectionView.Wiki -> Crossfade(
                                        targetState = selectedPage,
                                        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
                                        label = "wikiDetail"
                                    ) { path ->
                                        if (path == null) {
                                            DesktopEmptyDetail(
                                                icon = AppIconKind.Wiki,
                                                title = I18n.t("选择一篇文档", "Select a document"),
                                                message = I18n.t("在中间列表选一篇文档，阅读全文、引用与反链。", "Pick a document from the list to read it with citations and backlinks."),
                                                hint = I18n.t("Ctrl+F 搜索文档 · Ctrl+2 切到百科", "Ctrl+F Search documents · Ctrl+2 Go to Wiki")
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

                                    DesktopSectionView.Settings -> Unit
                                }
                            }
                        }
                    }
                }

                if (inspectorVisible) {
                    ResizeHandle(backdrop = listPaper, onDelta = { delta ->
                        paneWidths = paneWidths.copy(inspector = paneWidths.inspector - delta).clamped()
                    }, onDragEnd = { saveDesktopPaneWidths(paneWidths) })
                    Box(
                        modifier = Modifier
                            .width(inspectorWidth)
                            .fillMaxHeight()
                            .background(listPaper)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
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
                                onToggle = { inspectorOpen = false }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 可拖拽的分栏手柄：静止时是两块台面之间的一条 1dp 发丝线（[line]），
 * 底色跟随左侧台面（[backdrop]），所以缝隙看起来就是纸与纸的接缝而不是一条透明沟。
 *
 * - 悬停 / 拖动时接缝中央浮出一枚 3×56dp 的圆角竖条（浅色台面用主色，深色侧栏用浅靛）。
 * - 每个拖动结束才写偏好，避免拖动过程里频繁 flush。
 */
@Composable
private fun ResizeHandle(
    backdrop: Color,
    line: Color? = null,
    onDelta: (Dp) -> Unit,
    onDragEnd: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    // pointerInput 的 key 只有 density：拖拽期间 UI 重组不会重建手势块，
    // 所以回调必须经过 rememberUpdatedState，否则读到的是首次组合时旧宽度。
    val latestDelta by rememberUpdatedState(onDelta)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val accent = if (backdrop.luminance() < 0.3f) SideRail.accent else scheme.primary
    val bar by animateColorAsState(
        targetValue = if (hovered) accent.copy(alpha = 0.7f) else Color.Transparent,
        animationSpec = tween(140),
        label = "resizeHandleBar"
    )
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(DesktopMetrics.handleWidth)
            .background(backdrop)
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
        // 静止的发丝接缝：贯穿全高。
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(line ?: scheme.outlineVariant.copy(alpha = 0.9f))
        )
        Box(
            modifier = Modifier
                .height(56.dp)
                .width(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(bar)
        )
    }
}

@Composable
private fun DesktopSidebar(
    section: DesktopSectionView,
    onSection: (DesktopSectionView) -> Unit,
    notes: List<Note>,
    topics: List<Topic>,
    selectedTopic: String?,
    onSelectTopic: (String?) -> Unit,
    onNewNote: () -> Unit,
    noteTags: List<String>,
    tagFilter: String?,
    onTag: (String) -> Unit,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit,
    onOpenOrbit: () -> Unit,
    onOpenSources: () -> Unit,
    onCollapse: () -> Unit,
    width: Dp
) {
    val railBg = SideRail.background
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(railBg)
    ) {
        // v6：左上角品牌块删掉，让位给「新建笔记」；折叠键并排放在按钮右侧。
        // v7：去掉整块靛蓝实心，改成一张与选中导航同材质的白纸卡（发丝线 + 墨色字 + 小加号）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SidebarNewNoteButton(
                onClick = onNewNote,
                modifier = Modifier.weight(1f)
            )
            RailIconButton(kind = AppIconKind.Back, onClick = onCollapse)
        }

        SidebarItem(
            icon = AppIconKind.Notes,
            label = I18n.t("笔记", "Notes"),
            trailing = notes.size.toString(),
            selected = section == DesktopSectionView.Notes,
            onClick = { onSection(DesktopSectionView.Notes) }
        )
        SidebarItem(
            icon = AppIconKind.Wiki,
            label = I18n.t("百科", "Wiki"),
            trailing = null,
            selected = section == DesktopSectionView.Wiki,
            onClick = { onSection(DesktopSectionView.Wiki) }
        )
        SidebarItem(
            icon = AppIconKind.Settings,
            label = I18n.t("设置", "Settings"),
            trailing = null,
            selected = section == DesktopSectionView.Settings,
            onClick = { onSection(DesktopSectionView.Settings) }
        )

        // 标签与知识网络共用一段滚动区：标签少时不会把知识网络顶到窗口中部留下空洞。
        Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            RailLabel(I18n.t("标签", "Tags"))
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
                    text = I18n.t("还没有标签", "No tags yet"),
                    style = MaterialTheme.typography.labelSmall,
                    color = SideRail.dim,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }

            RailLabel(I18n.t("知识网络", "Networks"))
            SidebarItem(
                icon = null,
                label = I18n.t("全部网络", "All networks"),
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

        Box(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(SideRail.divider)
        )
        SidebarAction(icon = AppIconKind.Source, label = I18n.t("资料库", "Sources"), onClick = onOpenSources)
        SidebarAction(icon = AppIconKind.Graph, label = I18n.t("引用图谱", "Citation Graph"), onClick = onOpenGraph)
        SidebarAction(icon = AppIconKind.Lint, label = I18n.t("结构体检", "Structure Lint"), onClick = onOpenLint)
        SidebarAction(icon = AppIconKind.Sparkle, label = I18n.t("3D 知识网络", "3D Network"), onClick = onOpenOrbit)
        Spacer(modifier = Modifier.height(6.dp))
    }
}

/**
 * 侧栏顶部的「新建笔记」：一张安静的白纸卡，和选中导航同一材质（白底 + 发丝线）。
 * 墨色文字配一个小靛蓝加号，右侧是快捷键提示；悬停/按下时描边转为主色，不再用整块饱和底色。
 */
@Composable
private fun SidebarNewNoteButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(Radius.sm)
    val accent = SideRail.accent
    val outline = when {
        pressed || hovered -> accent.copy(alpha = 0.45f)
        else -> scheme.outlineVariant.copy(alpha = 0.9f)
    }
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(if (pressed) SideRail.hover else scheme.surface)
            .border(Border.hairline, outline, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        AppIcon(kind = AppIconKind.Plus, size = 14.dp, tint = accent)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = I18n.t("新建笔记", "New Note"),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = SideRail.text,
            maxLines = 1
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "Ctrl N",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = SideRail.dim,
            maxLines = 1
        )
    }
}

/** 侧栏里的小节标题：微型大写字，颜色压到最轻的一档。 */
@Composable
private fun RailLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 18.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.2.sp
        ),
        color = SideRail.dim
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
    val hasHash = label.startsWith("#")
    val labelStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = if (dense) 12.5.sp else 13.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
    )
    val labelColor = when {
        selected -> SideRail.text
        dense -> SideRail.secondary
        else -> SideRail.secondary.copy(alpha = 0.95f)
    }
    RailRow(
        onClick = onClick,
        selected = selected,
        dense = dense,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
    ) {
        if (icon != null) {
            AppIcon(
                kind = icon,
                size = 16.dp,
                tint = if (selected) SideRail.accent else SideRail.faint
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasHash) {
                Text(
                    text = "#",
                    style = MaterialTheme.typography.labelMedium,
                    color = SideRail.dim
                )
                Text(
                    text = label.removePrefix("#"),
                    style = labelStyle,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = label,
                    style = labelStyle,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = if (selected) {
                    SideRail.accent.copy(alpha = 0.85f)
                } else {
                    SideRail.dim
                }
            )
        }
    }
}

@Composable
private fun SidebarAction(icon: AppIconKind, label: String, onClick: () -> Unit) {
    RailRow(
        onClick = onClick,
        dense = true,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
    ) {
        AppIcon(kind = icon, size = 15.dp, tint = SideRail.faint)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
            color = SideRail.secondary.copy(alpha = 0.92f)
        )
    }
}

/**
 * 详情纸面顶部的页签条：打开过的笔记/文档留在条上，点一下切回，× 关闭。
 *
 * v3 把它收成编辑式的「下划线页签」：只有字和一条胶印似的靛蓝短线，
 * 不再给每个页签套一块浅色小板，纸面因此更干净。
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
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(DesktopMetrics.tabStripHeight)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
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
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.85f))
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
    val contentColor by animateColorAsState(
        targetValue = when {
            active -> scheme.onSurface
            hovered -> scheme.onSurface.copy(alpha = 0.82f)
            else -> scheme.onSurfaceVariant.copy(alpha = 0.78f)
        },
        animationSpec = tween(120),
        label = "desktopTabText"
    )
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(topStart = Radius.xs, topEnd = Radius.xs))
            .background(if (hovered && !active) scheme.onSurface.copy(alpha = 0.035f) else Color.Transparent)
            // 激活页签的靛蓝下划线：直接画在页签底边，宽度随标题走、不依赖子布局的对齐。
            .drawBehind {
                if (active) {
                    drawRect(
                        color = scheme.primary,
                        topLeft = Offset(0f, size.height - 2.dp.toPx()),
                        size = Size(size.width, 2.dp.toPx())
                    )
                }
            }
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onActivate)
            .padding(start = 12.dp, end = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    letterSpacing = 0.1.sp
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 176.dp)
            )
            Spacer(modifier = Modifier.width(2.dp))
            // 关闭键只在当前标签或悬停时出现；固定占位，悬停时页签不会左右抖动。
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .then(
                        if (active || hovered) Modifier.clickable(onClick = onClose) else Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (active || hovered) {
                    AppIcon(
                        kind = AppIconKind.Close,
                        size = 10.dp,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}
