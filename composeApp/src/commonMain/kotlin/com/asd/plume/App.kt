package com.asd.plume

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.unit.dp
import com.asd.plume.di.AppContainer
import com.asd.plume.di.rememberAppContainer
import com.asd.plume.i18n.I18n
import com.asd.plume.i18n.resolveUiLanguage
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.navigation.BackDispatcher
import com.asd.plume.navigation.DraftRequests
import com.asd.plume.navigation.NavAction
import com.asd.plume.navigation.Navigator
import kotlinx.coroutines.flow.SharedFlow
import com.asd.plume.navigation.Notices
import com.asd.plume.navigation.Screen
import com.asd.plume.platform.SystemBarsEffect
import com.asd.plume.platform.isDesktopPlatform
import com.asd.plume.platform.systemReducedMotion
import com.asd.plume.settings.MotionPreference
import com.asd.plume.settings.ThemeMode
import com.asd.plume.ui.desktop.DesktopWorkspace
import com.asd.plume.ui.note.NoteEditorScreen
import com.asd.plume.ui.notes.NotesListScreen
import com.asd.plume.ui.settings.SettingsScreen
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.PlumeTheme
import com.asd.plume.ui.wiki.WikiGraphScreen
import com.asd.plume.ui.wiki.WikiLintScreen
import com.asd.plume.ui.wiki.WikiListScreen
import com.asd.plume.ui.wiki.WikiOrbitScreen
import com.asd.plume.ui.wiki.WikiPageScreen

/**
 * 共享根 Composable：Android 的 MainActivity、iOS 的 MainViewController、
 * Desktop 的 Window 都只调用这里的 [App]。
 *
 * [container] 可注入，测试里可以换成假仓库。
 * [startScreen] 只用于预览与截图（桌面端通过 `PLUME_START` 环境变量指定），
 * 正常启动是笔记列表。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(
    container: AppContainer = rememberAppContainer(),
    startScreen: Screen = Screen.Notes,
    /** 桌面端每个窗口一条命令总线；移动端用默认总线。 */
    commands: SharedFlow<AppCommand> = AppCommands.commands,
    /** 外部草稿（双击 .md / 拖拽 / 单实例转发）只投递给主窗口，避免多窗口各开一份。 */
    handleExternalDrafts: Boolean = true
) {
    val themeMode by container.settings.themeMode.collectAsState()
    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    val topics by container.topicRepository.observeTopics().collectAsState(initial = emptyList())

    val motionPreference by container.settings.motion.collectAsState()
    val languageMode by container.settings.language.collectAsState()
    val uiLanguage = resolveUiLanguage(languageMode)
    LaunchedEffect(uiLanguage) { I18n.language = uiLanguage }
    val systemReduced = systemReducedMotion()
    val reducedMotion = when (motionPreference) {
        MotionPreference.System -> systemReduced
        MotionPreference.On -> true
        MotionPreference.Off -> false
    }

    PlumeTheme(darkTheme = darkTheme, reducedMotion = reducedMotion) {
        // 系统栏（状态栏 / 底部手势条）那条带子由这里铺底：
        // 窗口设为透明，Compose 的根背景一直画到屏幕边缘，浅深主题都不会出现「白边 / 黑边」。
        SystemBarsEffect(darkTheme = darkTheme)
        val navigator = remember(startScreen) { Navigator(startScreen) }

        // 系统返回键/手势：非根页面时出栈，根页面交还系统（Android 上是退出 App）
        BackHandler(enabled = navigator.canGoBack) { navigator.pop() }

        // 应用级命令：桌面端原生菜单栏与快捷键（Ctrl+N / Ctrl+, / Ctrl+1 …）从这里进来。
        // Save / Search 由对应屏幕自己收集，这里只负责导航类命令。
        LaunchedEffect(navigator, commands) {
            commands.collect { command ->
                when (command) {
                    AppCommand.Back -> navigator.pop()
                    AppCommand.NewNote -> navigator.push(Screen.NoteEditor(null))
                    AppCommand.OpenNotes -> navigator.switchTab(Screen.Notes)
                    AppCommand.OpenWiki -> navigator.switchTab(Screen.Wiki)
                    AppCommand.OpenSettings -> navigator.switchTab(Screen.Settings)
                    // ToggleInspector 只对桌面工作区有意义，由 DesktopWorkspace 自己消费；
                    // 移动端收到就忽略，避免这里再分叉一套 UI 状态。
                    AppCommand.Save, AppCommand.Search, AppCommand.ToggleInspector,
                    AppCommand.ToggleSidebar, AppCommand.OpenGraph, AppCommand.OpenLint,
                    AppCommand.OpenOrbit, AppCommand.OpenSources,
                    AppCommand.CloseTab -> Unit
                AppCommand.NewWindow -> Unit
                }
            }
        }

        // 打开通道（design D19，t3）：桌面外壳把 `--open`/双击/拖拽得到的 Markdown 读成草稿后
        // 通过 [DraftRequests] 投递过来。这里不用 AppCommands：它没有 replay，窗口刚显示时
        // 投递的命令会丢；DraftRequests 带 replay=1，首帧也能收到。
        LaunchedEffect(navigator, isDesktopPlatform, handleExternalDrafts) {
            if (isDesktopPlatform || !handleExternalDrafts) return@LaunchedEffect
            DraftRequests.requests.collect { drafts ->
                if (drafts.isEmpty()) return@collect
                DraftRequests.consume()
                drafts.forEach { draft -> navigator.push(Screen.NoteEditor(noteId = null, draft = draft)) }
            }
        }

        // 打开失败 / 关联结果的轻提示（>8MB、编码识别失败、注册表部分失败…）。
        var notice by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            Notices.messages.collect { notice = it.ifBlank { null } }
        }

        // 鸿蒙的返回手势由 ArkTS 页面栈处理，必须显式告诉宿主「这次返回被 Compose 消费了」，
        // 否则宿主会直接结束页面（表现为：在笔记里侧滑返回 → 回到桌面）。
        DisposableEffect(navigator) {
            BackDispatcher.register {
                if (navigator.canGoBack) {
                    navigator.pop()
                    true
                } else {
                    false
                }
            }
            onDispose { BackDispatcher.register(null) }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
        if (isDesktopPlatform) {
            DesktopWorkspace(container = container, initialScreen = startScreen)
        } else {
            AnimatedContent(
                targetState = navigator.current,
                transitionSpec = {
                    if (reducedMotion) {
                        // 减少动态效果：不位移、不淡入淡出，直接切换
                        return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                    }
                    // 方向跟着手势走：前进从右侧落定，返回从左侧回来，切 tab 只做淡入淡出
                    // （平级页面之间没有空间上的前后关系，横向位移会让人误以为进了下一层）。
                    // 位移只有宽度的 1/8，是「轻推」而不是整屏滑动；进入用减速曲线，退出用加速曲线。
                    val enterFade = fadeIn(tween(Motion.Standard, delayMillis = 50, easing = Motion.Decelerate))
                    val exitFade = fadeOut(tween(Motion.Fast, easing = Motion.Accelerate))
                    when (navigator.lastAction) {
                        NavAction.Push ->
                            (enterFade + slideInHorizontally(tween(Motion.Emphasized, easing = Motion.Decelerate)) { it / 8 })
                                .togetherWith(
                                    exitFade + slideOutHorizontally(tween(Motion.Emphasized, easing = Motion.Accelerate)) { -it / 16 }
                                )

                        NavAction.Pop ->
                            (enterFade + slideInHorizontally(tween(Motion.Emphasized, easing = Motion.Decelerate)) { -it / 16 })
                                .togetherWith(
                                    exitFade + slideOutHorizontally(tween(Motion.Emphasized, easing = Motion.Accelerate)) { it / 8 }
                                )

                        NavAction.Switch -> enterFade.togetherWith(exitFade)
                    }
                },
                label = "screenTransition"
            ) { screen ->
                when (screen) {
                    Screen.Notes -> NotesListScreen(
                        repository = container.noteRepository,
                        onCreateNote = { navigator.push(Screen.NoteEditor(null)) },
                        onOpenNote = { navigator.push(Screen.NoteEditor(it)) },
                        onSelectTab = { navigator.switchTab(it) }
                    )

                    Screen.Wiki -> WikiListScreen(
                        repository = container.wikiRepository,
                        topicRepository = container.topicRepository,
                        onOpenPage = { navigator.push(Screen.WikiPage(it)) },
                        onOpenGraph = { navigator.push(Screen.WikiGraph) },
                        onOpenLint = { navigator.push(Screen.WikiLint) },
                        onOpenOrbit = { navigator.push(Screen.WikiOrbit(it)) },
                        onSelectTab = { navigator.switchTab(it) }
                    )

                    is Screen.WikiPage -> WikiPageScreen(
                        repository = container.wikiRepository,
                        topicRepository = container.topicRepository,
                        shareService = container.shareService,
                        path = screen.path,
                        onBack = { navigator.pop() },
                        onOpenPage = { navigator.push(Screen.WikiPage(it)) }
                    )

                    Screen.WikiGraph -> WikiGraphScreen(
                        repository = container.wikiRepository,
                        onBack = { navigator.pop() },
                        onOpenPage = { navigator.push(Screen.WikiPage(it)) }
                    )

                    is Screen.WikiOrbit -> WikiOrbitScreen(
                        repository = container.wikiRepository,
                        topics = topics,
                        topicId = screen.topicId,
                        onBack = { navigator.pop() },
                        onOpenPage = { navigator.push(Screen.WikiPage(it)) }
                    )

                    Screen.WikiLint -> WikiLintScreen(
                        repository = container.wikiRepository,
                        onBack = { navigator.pop() },
                        onOpenPage = { navigator.push(Screen.WikiPage(it)) }
                    )

                    Screen.Settings -> SettingsScreen(
                        settings = container.settings,
                        accountService = container.accountService,
                        cloudSync = container.cloudSync,
                        onSelectTab = { navigator.switchTab(it) }
                    )

                    is Screen.NoteEditor -> NoteEditorScreen(
                        repository = container.noteRepository,
                        noteId = screen.noteId,
                        draftTitle = screen.draft?.title,
                        draftBody = screen.draft?.body,
                        draftSource = screen.draft?.sourcePath,
                        onDone = { navigator.pop() }
                    )
                }
            }
        }

        // 一次性提示：底部横幅，点了才消失。放在 Box 的最后，盖在内容之上但不拦截点击。
        notice?.let { text ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 3.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = text,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { notice = null }) {
                        Text("知道了", color = MaterialTheme.colorScheme.inversePrimary)
                    }
                }
            }
        }
        }
    }
}
