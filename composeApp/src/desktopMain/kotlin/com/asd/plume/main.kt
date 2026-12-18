package com.asd.plume

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asd.plume.data.createDesktopShellContainer
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommandBus
import com.asd.plume.navigation.AppCommands
import com.asd.plume.navigation.DraftRequests
import com.asd.plume.navigation.NoteDraft
import com.asd.plume.navigation.Notices
import com.asd.plume.navigation.Screen
import com.asd.plume.ui.ChromeMenu
import com.asd.plume.ui.ChromeMenuItem
import com.asd.plume.ui.PlumeTitleBar
import com.asd.plume.platform.DesktopSourceFiles
import com.asd.plume.ui.source.LocalSourceFileService
import com.asd.plume.i18n.UiLanguage
import com.asd.plume.i18n.resolveUiLanguage
import com.asd.plume.settings.ThemeMode
import com.asd.plume.platform.DesktopPaths
import com.asd.plume.shell.AcquireResult
import com.asd.plume.shell.BlockedReason
import com.asd.plume.shell.CloseRequestDialog
import com.asd.plume.shell.ControlProtocol
import com.asd.plume.shell.DesktopArgs
import com.asd.plume.shell.DesktopPrefs
import com.asd.plume.shell.DesktopShell
import com.asd.plume.shell.DraftImporter
import com.asd.plume.shell.FileAssociationRegistrar
import com.asd.plume.shell.LauncherPaths
import com.asd.plume.shell.MarkdownImport
import com.asd.plume.shell.SingleInstance
import com.asd.plume.shell.WindowBounds
import com.asd.plume.shell.WindowGeometry
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.io.File
import javax.swing.JOptionPane

private const val APP_VERSION = "1.0.0"
private const val APP_TITLE = "羽记 · 本地优先的个人知识库"

/** `--help`：只列会改变行为的开关与退出码约定（t10 要求「0 成功、非 0 失败」有据可查）。 */
private val USAGE = """
    羽记 $APP_VERSION

    用法：Plume.exe [选项] [文件.md ...]

      --open <路径>    在已运行的羽记里打开文件（没有实例就自己打开）
      --associate      登记为 .md 的默认打开方式（HKCU，仅当前用户）
      --unassociate    取消 .md 关联
      --status         查看当前关联状态
      --dry-run        只打印将写入的注册表命令
      --report <文件>  把 CLI 结果写到文件（启动器没有控制台时用）
      --version, -v    打印版本
      --help, -h       显示本帮助

    退出码：0 = 成功（含转发给已运行实例并已完成）；$EXIT_FORWARD_FAILED = 转发失败或请求被拒绝。
    转发失败时第二实例不会弹窗，只把原因写到 stderr，界面提示由已运行的羽记显示。
""".trimIndent()

/**
 * 桌面端入口（Windows / macOS / Linux 共用一套 JVM 产物）。
 *
 * 启动顺序（design §4.2）：
 * 1. 解析 CLI 参数（`--version` / `--associate` / `--unassociate` / 裸 `.md` 路径）；
 * 2. 单实例协调（[SingleInstance]）：拿到锁 = 主实例；拿不到就把意图转发给已有实例后退出；
 * 3. 主实例：开库 → 装托盘 → Compose 窗口。
 *
 * 关闭不是退出：托盘可用时窗口隐藏、进程常驻，真退出只走 [DesktopShell.quitApp]。
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    // `--help` 不交给 DesktopArgs：它只关心「打开什么/登记什么」，帮助文本与退出码约定
    // 属于入口，放在这里能让纯解析器保持无 UI 文案。
    if (args.any { it == "--help" || it == "-h" }) {
        println(USAGE)
        return
    }
    val parsed = DesktopArgs.parse(args)
    if (parsed.version) {
        emitReport(parsed, "羽记 $APP_VERSION")
        return
    }
    if (parsed.isCli) {
        runCliCommand(parsed)
        return
    }

    // 启动参数里的 .md（双击关联 / `--open`）不进命令流：此时 App 还没开始收集命令，
    // 直接决定起始界面最稳（D19）。多个文件时第一个进编辑器，其余等窗口起来再补开。
    val startup = startupDrafts(parsed.paths)
    if (startup.problems.isNotEmpty()) Notices.show(startup.problems.joinToString("\n"))
    if (startup.rest.isNotEmpty()) DraftRequests.deliver(startup.rest)

    // 只有确认自己是主实例之后才开库：第二实例在转发前绝不能碰 SQLite，
    // 否则会和首实例抢同一个库文件（design §4.2 的顺序）。
    val instance = when (val acquired = acquireSingleInstance(parsed)) {
        is StartupAcquire.Primary -> acquired.instance
        // 转发完成或用户取消：必须显式结束进程。AWT/启动器线程不是守护线程，
        // main 返回后进程不会自己退出，会在任务管理器里留一个没有窗口的僵尸。
        // 退出码：0 = 首实例已接手（或用户主动取消）；EXIT_FORWARD_FAILED = 首实例拒绝/处理失败。
        else -> kotlin.system.exitProcess(acquired.exitCode)
    }
    val container = createDesktopShellContainer()

    application {
        val shell = remember {
            DesktopShell(
                container = container,
                instance = instance,
                exit = { exitApplication() }
            )
        }
        remember { shell.installTray() }
        remember {
            Runtime.getRuntime().addShutdownHook(Thread({ shell.cleanupForShutdown() }, "plume-shutdown"))
            true
        }

        val startupWindowInfo = remember { startupWindow() }
        val startScreen = remember { startup.start ?: desktopStartScreen() }

        // 多窗口（D33）：主窗口承担托盘、关闭三态与几何保存；附加窗口共享同一个
        // AppContainer（同一条 SQLite 连接，写入立刻在两边可见），但各自持有独立的
        // 命令总线——否则按一次 Ctrl+N，两个窗口会各开一个草稿。
        val primarySession = remember { DesktopWindowSession(id = 1, bus = AppCommandBus(), primary = true) }
        // 首帧就必须有一个窗口：先入列再组合，避免「零窗口」的 Application 被 AWT 判成无事可做。
        val sessionsState = remember { mutableStateOf(listOf(primarySession)) }
        var nextWindowId by remember { mutableStateOf(2) }
        val openNewWindow: () -> Unit = {
            sessionsState.value = sessionsState.value + DesktopWindowSession(
                id = nextWindowId++,
                bus = AppCommandBus(),
                primary = false
            )
        }

        LaunchedEffect(primarySession) {
            primarySession.bus.commands.collect { command ->
                if (command == AppCommand.NewWindow) openNewWindow()
            }
        }

        sessionsState.value.forEach { session ->
            // 用全限定名，避免与 `androidx.compose.ui.input.key.key` 扩展属性撞名。
            androidx.compose.runtime.key(session.id) {
                val windowState = rememberWindowState(
                    placement = if (session.primary && startupWindowInfo.maximized) {
                        WindowPlacement.Maximized
                    } else {
                        WindowPlacement.Floating
                    },
                    size = if (session.primary) startupWindowInfo.size else DpSize(1080.dp, 800.dp),
                    position = if (session.primary) {
                        startupWindowInfo.position
                    } else {
                        WindowPosition(Alignment.Center)
                    }
                )

                val themeMode by container.app.settings.themeMode.collectAsState()
                val languageMode by container.app.settings.language.collectAsState()
                val uiLang = resolveUiLanguage(languageMode)
                val chromeDark = when (themeMode) {
                    ThemeMode.System -> isSystemInDarkTheme()
                    ThemeMode.Light -> false
                    ThemeMode.Dark -> true
                }
                val requestClose: () -> Unit = {
                    // 主窗口交给外壳判断「问 / 最小化 / 退出」；附加窗口关掉就销毁。
                    if (session.primary) shell.onCloseRequest() else sessionsState.value = sessionsState.value.filterNot { it.id == session.id }
                }
                val chromeMenus = buildChromeMenus(session.bus, openNewWindow, shell, uiLang)

                Window(
                    onCloseRequest = requestClose,
                    title = if (uiLang == UiLanguage.English) "Plume · Local-first knowledge base" else APP_TITLE,
                    icon = painterResource("icon.png"),
                    state = windowState,
                    onKeyEvent = { event -> handleWindowKeyEvent(event, session.bus, if (session.primary) shell else null) },
                    decoration = WindowDecoration.Undecorated()
                ) {
                    if (session.primary) {
                        LaunchedEffect(Unit) {
                            // 最小尺寸按缩放换算（D23）：380×560 是 100% 缩放下的物理像素；
                            // 窗口被拖到另一块 DPI 不同的屏幕后要重算一次，否则 150% 下内容会挤爆。
                            fun applyMinimumSize() {
                                val scale = window.graphicsConfiguration
                                    ?.defaultTransform?.scaleX?.toFloat() ?: 1f
                                val min = WindowGeometry.minSizeFor(scale)
                                val wanted = Dimension(min.width, min.height)
                                if (window.minimumSize != wanted) window.minimumSize = wanted
                            }

                            applyMinimumSize()
                            window.addComponentListener(object : java.awt.event.ComponentAdapter() {
                                override fun componentMoved(e: java.awt.event.ComponentEvent) = applyMinimumSize()
                                override fun componentResized(e: java.awt.event.ComponentEvent) = applyMinimumSize()
                            })
                            shell.attachWindow(window)

                            // 拖拽 .md 打开（D27）：AWT DropTarget 能拿到真实文件路径，与单实例 OPEN 共用
                            // shell 的待打开通道，这里不重复解析 Markdown。
                            window.dropTarget = java.awt.dnd.DropTarget(
                                window,
                                java.awt.dnd.DnDConstants.ACTION_COPY,
                                object : java.awt.dnd.DropTargetAdapter() {
                                    override fun drop(event: java.awt.dnd.DropTargetDropEvent) {
                                        val files = runCatching {
                                            @Suppress("UNCHECKED_CAST")
                                            event.transferable.getTransferData(
                                                java.awt.datatransfer.DataFlavor.javaFileListFlavor
                                            ) as? List<java.io.File>
                                        }.getOrNull().orEmpty()
                                        if (files.isNotEmpty()) {
                                            shell.receiveDroppedPaths(files.map { it.absolutePath })
                                        }
                                    }
                                },
                                true
                            )
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // 自绘顶栏（品牌 + 菜单 + 窗口按钮）：无边框窗口下替代系统标题栏与菜单条。
                        PlumeTitleBar(
                            windowState = windowState,
                            window = window,
                            darkTheme = chromeDark,
                            menus = chromeMenus,
                            onClose = requestClose
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            val sourceFiles = remember { DesktopSourceFiles() }
                            CompositionLocalProvider(LocalSourceFileService provides sourceFiles) {
                                App(
                                    container = container.app,
                                    startScreen = if (session.primary) startScreen else Screen.Notes,
                                    commands = session.bus.commands,
                                    handleExternalDrafts = session.primary
                                )
                            }

                            if (session.primary) {
                                CloseRequestDialog(
                                    visible = shell.showCloseDialog,
                                    rememberChoice = shell.rememberCloseChoice,
                                    onRememberChange = { shell.rememberCloseChoice = it },
                                    onMinimize = { shell.chooseMinimize() },
                                    onQuit = { shell.chooseQuit() },
                                    onDismiss = { shell.dismissCloseDialog() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

}

/**
 * 启动阶段的 .md 导入（D19）：第一个文件直接当起始界面，其余等窗口显示后补开。
 * 读文件失败/超限/编码不识别不阻断启动，转成可读提示显示在界面上（R9）。
 */
/** 一个桌面窗口：主窗口负责托盘与关闭三态，附加窗口各有一条命令总线（D33）。 */
internal class DesktopWindowSession(
    val id: Int,
    val bus: AppCommandBus,
    val primary: Boolean,
)

/**
 * 自绘顶栏的四个下拉菜单（文件 / 编辑 / 视图 / 帮助）。
 *
 * 与旧原生 MenuBar 的命令一一对应；[shortcut] 只负责展示，真正的按键仍由
 * [handleWindowKeyEvent] 与 Compose 的 TextField 快捷键兜底。
 */
private fun buildChromeMenus(
    bus: AppCommandBus,
    openNewWindow: () -> Unit,
    shell: DesktopShell,
    lang: UiLanguage = UiLanguage.Chinese
): List<ChromeMenu> {
    fun t(zh: String, en: String): String = if (lang == UiLanguage.English) en else zh
    return listOf(
    ChromeMenu(
        t("文件", "File"),
        listOf(
            ChromeMenuItem(t("新建笔记", "New Note"), "Ctrl+N") { bus.send(AppCommand.NewNote) },
            ChromeMenuItem(t("保存", "Save"), "Ctrl+S") { bus.send(AppCommand.Save) },
            ChromeMenuItem(t("关闭标签页", "Close Tab"), "Ctrl+W") { bus.send(AppCommand.CloseTab) },
            ChromeMenuItem(t("新窗口", "New Window"), "Ctrl+Shift+N") { openNewWindow() },
            null,
            ChromeMenuItem(t("设置", "Settings"), "Ctrl+,") { bus.send(AppCommand.OpenSettings) },
            ChromeMenuItem(t("打开数据目录", "Open Data Folder"), "Ctrl+Shift+D") { shell.openDataFolder() },
            null,
            ChromeMenuItem(t("退出", "Exit"), "Ctrl+Q", danger = true) { shell.quitApp() }
        )
    ),
    ChromeMenu(
        t("编辑", "Edit"),
        listOf(
            ChromeMenuItem(t("搜索", "Find…"), "Ctrl+F") { bus.send(AppCommand.Search) },
            ChromeMenuItem(t("返回到上一页", "Go Back"), "Alt+←") { bus.send(AppCommand.Back) },
            null,
            ChromeMenuItem(t("切换侧栏", "Toggle Sidebar"), "Ctrl+B") { bus.send(AppCommand.ToggleSidebar) }
        )
    ),
    ChromeMenu(
        t("视图", "View"),
        listOf(
            ChromeMenuItem(t("笔记", "Notes"), "Ctrl+1") { bus.send(AppCommand.OpenNotes) },
            ChromeMenuItem(t("百科", "Wiki"), "Ctrl+2") { bus.send(AppCommand.OpenWiki) },
            ChromeMenuItem(t("资料库", "Sources"), "Ctrl+3") { bus.send(AppCommand.OpenSources) },
            null,
            ChromeMenuItem(t("信息栏", "Inspector"), "Ctrl+I") { bus.send(AppCommand.ToggleInspector) }
        )
    ),
    ChromeMenu(
        t("知识", "Knowledge"),
        listOf(
            ChromeMenuItem(t("引用图谱", "Citation Graph"), "Ctrl+Shift+G") { bus.send(AppCommand.OpenGraph) },
            ChromeMenuItem(t("结构体检", "Structure Lint"), "Ctrl+Shift+M") { bus.send(AppCommand.OpenLint) },
            ChromeMenuItem(t("3D 知识网络", "3D Knowledge Network")) { bus.send(AppCommand.OpenOrbit) }
        )
    ),
    ChromeMenu(
        t("帮助", "Help"),
        listOf(
            ChromeMenuItem(t("数据存放在哪里", "Where Is My Data Stored"), "Ctrl+Shift+D") { shell.openDataFolder() }
        )
    )
    )
}

/**
 * 窗口级快捷键兜底：焦点在输入框里时，Compose 的 TextField 快捷键会先吃掉按键，
 * 这里保证导航/保存/标签键在焦点位于编辑框时也始终可用。
 */
private fun handleWindowKeyEvent(event: KeyEvent, bus: AppCommandBus, shell: DesktopShell? = null): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    return when {
        event.key == Key.Escape || (event.isAltPressed && event.key == Key.DirectionLeft) -> {
            bus.send(AppCommand.Back)
            true
        }

        event.isCtrlPressed && event.key == Key.One -> { bus.send(AppCommand.OpenNotes); true }
        event.isCtrlPressed && event.key == Key.Two -> { bus.send(AppCommand.OpenWiki); true }
        event.isCtrlPressed && event.key == Key.Three -> { bus.send(AppCommand.OpenSources); true }
        event.isCtrlPressed && event.key == Key.B -> { bus.send(AppCommand.ToggleSidebar); true }
        event.isCtrlPressed && event.isShiftPressed && event.key == Key.G -> { bus.send(AppCommand.OpenGraph); true }
        event.isCtrlPressed && event.isShiftPressed && event.key == Key.M -> { bus.send(AppCommand.OpenLint); true }
        event.isCtrlPressed && event.key == Key.Comma -> { bus.send(AppCommand.OpenSettings); true }
        event.isCtrlPressed && event.key == Key.I -> { bus.send(AppCommand.ToggleInspector); true }
        event.isCtrlPressed && event.key == Key.W -> { bus.send(AppCommand.CloseTab); true }
        event.isCtrlPressed && event.key == Key.S -> { bus.send(AppCommand.Save); true }
        event.isCtrlPressed && event.isShiftPressed && event.key == Key.N -> {
            bus.send(AppCommand.NewWindow)
            true
        }

        event.isCtrlPressed && event.key == Key.N -> { bus.send(AppCommand.NewNote); true }
        event.isCtrlPressed && event.key == Key.F -> { bus.send(AppCommand.Search); true }
        event.isCtrlPressed && event.isShiftPressed && event.key == Key.D -> {
            shell?.openDataFolder()
            shell != null
        }
        event.isCtrlPressed && event.key == Key.Q -> {
            shell?.quitApp()
            shell != null
        }
        else -> false
    }
}

private data class StartupDrafts(
    val start: Screen.NoteEditor? = null,
    val rest: List<NoteDraft> = emptyList(),
    val problems: List<String> = emptyList(),
)

private fun startupDrafts(paths: List<String>): StartupDrafts {
    if (paths.isEmpty()) return StartupDrafts()
    val batch = MarkdownImport.loadAll(paths)
    val problems = buildList {
        addAll(batch.problems)
        if (batch.duplicates.isNotEmpty()) add("已跳过 ${batch.duplicates.size} 个重复文件。")
        if (batch.ignored > 0) add("已忽略 ${batch.ignored} 个非 Markdown 文件（只支持 .md）。")
    }
    return StartupDrafts(
        start = batch.drafts.firstOrNull()?.let { Screen.NoteEditor(noteId = null, draft = it) },
        rest = batch.drafts.drop(1),
        problems = problems,
    )
}

/**
 * 单实例协调：阻塞最多约 2 秒等待「正在启动」的实例公布端口（D13）。
 *
 * 返回值带退出码：第二实例把意图转发出去之后，无论首实例成功与否都必须立刻结束进程——
 * 失败信息只走 stderr（见 [handleForwardedResponse]），用户看到的失败原因由首实例的
 * Notices 横幅呈现，避免同一条错误出现两遍、也避免模态框把第二实例挂住。
 */
private fun acquireSingleInstance(parsed: DesktopArgs.Parsed): StartupAcquire {
    while (true) {
        when (val result = SingleInstance.acquireOrForward(
            args = parsed,
            dataDir = DesktopPaths.dataDir(),
            appVersion = APP_VERSION
        )) {
            is AcquireResult.Primary -> return StartupAcquire.Primary(result.instance)

            is AcquireResult.Forwarded ->
                return StartupAcquire.Forwarded(handleForwardedResponse(result.response))

            is AcquireResult.Blocked -> {
                if (!resolveBlocked(result)) return StartupAcquire.Cancelled
            }
        }
    }
}

/** 转发失败（首实例明确回 ok=false）时第二实例的退出码；0 表示首实例已接手。 */
internal const val EXIT_FORWARD_FAILED = 2

/** 转发失败的「怎么退出、说什么」——纯数据，便于单测覆盖。 */
internal data class ForwardReport(val exitCode: Int, val message: String?)

/**
 * 把首实例的响应翻译成退出码与一行错误说明。
 *
 * 成功时 `message == null`（第二实例静默退出）；失败时 message 一定非空，
 * 且只是**一行** stderr 文案：真正的用户可见提示由首实例的 Notices 横幅负责（单一通道）。
 * `reason` 来自 [DesktopShell.openFiles] 的摘要，与 t8 的 `MarkdownImport.decodeDetailed`
 * 失败原因同源，因此两边说的是同一句话。
 */
internal fun describeForwardResponse(response: ControlProtocol.Response): ForwardReport {
    if (response.ok) return ForwardReport(exitCode = 0, message = null)
    // 首实例的 reason 是多行摘要（每个失败文件一行）；折成一行再交给 stderr：
    // 日志/脚本按行读更稳，也提醒后来者这里不该长成一段对话框文案。
    val reason = response.reason
        ?.trim()
        ?.replace(Regex("\\s*[\\r\\n]+\\s*"), " · ")
        ?.takeIf { it.isNotEmpty() }
        ?: "未知原因"
    val hint = "羽记没有完成这次请求：$reason"
    return ForwardReport(exitCode = EXIT_FORWARD_FAILED, message = hint)
}

/**
 * 处理转发响应并返回第二实例的退出码：**绝不弹模态框**。
 *
 * 失败只写 stderr（jpackage 启动器无控制台时这行是给 `--report`/调试构建看的），
 * 随后调用方 `exitProcess(exitCode)` 立刻退出，不留下等待点击的进程。
 */
internal fun handleForwardedResponse(
    response: ControlProtocol.Response,
    printError: (String) -> Unit = { System.err.println(it) }
): Int {
    val report = describeForwardResponse(response)
    if (report.exitCode == 0) return 0
    printError(report.message.orEmpty())
    return report.exitCode
}

/** 单实例协调的结果：主实例继续启动，其余分支都带退出码、由 main 结束进程。 */
internal sealed interface StartupAcquire {
    val exitCode: Int

    data class Primary(val instance: SingleInstance) : StartupAcquire {
        override val exitCode: Int get() = 0
    }

    data class Forwarded(override val exitCode: Int) : StartupAcquire

    data object Cancelled : StartupAcquire {
        override val exitCode: Int get() = 0
    }
}

/**
 * CLI 子命令（D18）：不建窗口、不开库。
 *
 * - `--status` 与 `--dry-run` **永远本地执行**：只读，不需要打扰运行中的实例；
 * - `--associate`/`--unassociate` 优先转发给运行中的实例（它执行完能立刻刷新自己的状态），
 *   拿不到实例才本地执行——两条路径调用的是同一个 [FileAssociationRegistrar]，结果一致。
 *
 * jpackage 启动器是 GUI 子系统、没有控制台，所以报告同时写到 `--report` 指定的文件，
 * `.cmd` 靠等这个文件把结果显示给用户；`println` 保留给 `console=true` 的调试构建。
 */
private fun runCliCommand(parsed: DesktopArgs.Parsed) {
    val dataDir = DesktopPaths.dataDir()
    val launcher = LauncherPaths.requireLauncher()
    val registrar = launcher?.let { FileAssociationRegistrar(it, dataDir) }
    val text = buildString {
        appendLine("羽记 $APP_VERSION · 文件关联（HKCU，仅当前用户）")
        appendLine("启动器：${launcher?.absolutePath ?: "未找到（当前进程不是 Plume.exe）"}")
        appendLine()
        if (parsed.dryRun) {
            appendLine("dry-run：不会写入任何注册表键。")
            appendLine()
        }
        when {
            parsed.status -> {
                appendLine(registrar?.status()?.render() ?: "找不到羽记启动器，无法确定关联指向哪个程序。")
            }

            parsed.dryRun -> {
                if (registrar == null) {
                    appendLine("找不到羽记启动器，无法生成注册表命令。")
                } else {
                    val outcome = if (parsed.associate) registrar.associate(dryRun = true) else registrar.unassociate(dryRun = true)
                    append(outcome.render(if (parsed.associate) "登记 .md 打开方式" else "取消 .md 关联"))
                }
            }

            else -> {
                val op = if (parsed.associate) ControlProtocol.Op.ASSOCIATE else ControlProtocol.Op.UNASSOCIATE
                val forwarded = forwardAssociation(op, dataDir)
                when {
                    forwarded != null -> {
                        appendLine(if (forwarded.ok) "已在运行中的羽记里完成：" else "运行中的羽记处理失败：")
                        appendLine()
                        append(forwarded.reason.orEmpty().ifBlank { "（没有返回说明）" })
                    }

                    registrar == null -> {
                        appendLine("找不到羽记启动器，无法写入关联。请通过安装版或便携版目录里的 Plume.exe 运行本命令。")
                    }

                    else -> {
                        val outcome = if (parsed.associate) registrar.associate(dryRun = false) else registrar.unassociate(dryRun = false)
                        append(outcome.render(if (parsed.associate) "登记 .md 打开方式" else "取消 .md 关联"))
                    }
                }
            }
        }
    }
    emitReport(parsed, text)
}

/**
 * 把关联命令交给已运行的实例执行，最多等 20 秒（要跑 6 条 reg.exe + 两次备份导出，
 * 默认的 800ms 响应超时不够）。没有实例、实例无响应、版本不一致都返回 null 交回本地执行。
 */
private fun forwardAssociation(
    op: ControlProtocol.Op,
    dataDir: File
): ControlProtocol.Response? {
    val info = SingleInstance.readInstanceInfo(dataDir) ?: return null
    val request = ControlProtocol.Request(token = info.token, op = op)
    return kotlin.runCatching {
        @Suppress("UNUSED_VARIABLE")
        val response = SingleInstance.sendOnce(info, request, timeoutMillis = 20_000L)
        response
    }.getOrNull()
}

/** 报告落盘：先写文件（`.cmd` 轮询这个文件），再 stdout（`console=true` 时有意义）。 */
private fun emitReport(parsed: DesktopArgs.Parsed, text: String) {
    println(text)
    val target = parsed.reportPath?.let { File(it) } ?: return
    runCatching {
        target.absoluteFile.parentFile?.mkdirs()
        target.writeText(text, Charsets.UTF_8)
    }
}

/** 返回 true = 用户选择重试（原地重新 tryLock，不重启进程，D13）。 */
private fun resolveBlocked(result: AcquireResult.Blocked): Boolean = when (result.reason) {
    BlockedReason.STARTING -> askRetry(
        "另一个羽记正在启动，请稍候。",
        result.detail
    )

    BlockedReason.UNRESPONSIVE -> askUnresponsive(result)

    BlockedReason.VERSION_MISMATCH -> {
        showInfo("检测到正在运行的羽记版本不一致（PID ${result.info?.pid ?: "未知"}）。\n请先退出旧版本，再启动当前版本。")
        false
    }

    BlockedReason.SESSION_MISMATCH -> {
        showInfo("另一个羽记运行在不同的 Windows 会话中，无法共享窗口。\n请在该会话中打开羽记。")
        false
    }

    BlockedReason.LOCK_ERROR -> {
        showInfo("无法初始化单实例锁：${result.detail.ifBlank { "未知错误" }}")
        false
    }
}

private fun askRetry(message: String, detail: String): Boolean {
    val options = arrayOf("重试", "取消")
    val choice = JOptionPane.showOptionDialog(
        null,
        buildString {
            append(message)
            if (detail.isNotBlank()) append("\n\n").append(detail)
        },
        APP_TITLE,
        JOptionPane.DEFAULT_OPTION,
        JOptionPane.WARNING_MESSAGE,
        null,
        options,
        options[0]
    )
    return choice == 0
}

/**
 * 「卡死」的三种选择（D13）：重试 / 先结束无响应实例（给 PID 与数据目录）/ 取消。
 * 我们绝不替他杀进程——那是 IDE 或任务管理器的事，杀错进程的代价太大。
 */
private fun askUnresponsive(result: AcquireResult.Blocked): Boolean {
    val info = result.info
    val hint = if (info != null) {
        SingleInstance.hintForHang(info, DesktopPaths.dataDir())
    } else {
        result.detail.ifBlank { "未知实例" }
    }
    val options = arrayOf("重试", "如何结束它…", "取消")
    while (true) {
        val choice = JOptionPane.showOptionDialog(
            null,
            "羽记正在运行但没有响应。\n$hint",
            APP_TITLE,
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.WARNING_MESSAGE,
            null,
            options,
            options[0]
        )
        when (choice) {
            0 -> return true
            1 -> JOptionPane.showMessageDialog(
                null,
                "打开任务管理器（Ctrl+Shift+Esc），找到 PID ${info?.pid ?: "未知"} 的进程并结束，然后回来点「重试」。\n数据目录：${DesktopPaths.dataDir()}",
                APP_TITLE,
                JOptionPane.INFORMATION_MESSAGE
            )

            else -> return false
        }
    }
}

private fun showInfo(message: String) {
    JOptionPane.showMessageDialog(null, message, APP_TITLE, JOptionPane.INFORMATION_MESSAGE)
}

/**
 * 启动时窗口几何的唯一事实源（D22）。
 *
 * 输入全部来自偏好与 AWT 工作区，输出是「已经过 [WindowGeometry.restore] 校验」的像素 bounds：
 * - 保存值完全/大部分在屏幕外 → 回落主屏居中；
 * - 保存值仍在屏幕上 → 原样保留，但夹进工作区的 90%；
 * - 没有保存值 → 居中。
 *
 * 纯函数：不读 AWT、不读 preferences，方便单测覆盖「越界 / 正常 / 空 / 最大化」四类输入。
 */
internal fun planStartupWindow(
    saved: WindowBounds?,
    savedValid: Boolean,
    maximized: Boolean,
    workAreas: List<WindowBounds>,
    defaultBounds: WindowBounds
): StartupWindowPlan {
    val effectiveSaved = if (savedValid) saved else null
    val bounds = WindowGeometry.restore(
        saved = effectiveSaved,
        workAreas = workAreas,
        defaultBounds = defaultBounds
    )
    // 保存的窗口已经不在任何屏幕上时，不要保留最大化：恢复成普通窗口更不容易让人「找不到窗口」。
    val keepMaximized = maximized &&
        effectiveSaved != null &&
        WindowGeometry.isVisibleEnough(effectiveSaved, workAreas)
    return StartupWindowPlan(bounds = bounds, maximized = keepMaximized)
}

/**
 * 首次构图用的尺寸/位置：把已校验的像素 bounds 换算成 Dp。
 *
 * **dp/px 只在这里换算一次**：restore 的输入输出都是像素，除以 scale 之后交给 Compose，
 * 由 Compose 按同一 scale 再乘回像素；绝不能在 restore 前后各乘一次。
 */
private fun startupWindow(): StartupWindow {
    val scale = runCatching {
        GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX
    }.getOrDefault(1.0).coerceAtLeast(1.0)

    val saved = runCatching { DesktopPrefs.readWindowBounds() }.getOrNull()
    val savedValid = runCatching { DesktopPrefs.readWindowValid() }.getOrDefault(false)
    val workAreas = runCatching { WindowGeometry.screenWorkAreas() }.getOrDefault(emptyList())
    val defaultBounds = runCatching { WindowGeometry.defaultBounds() }.getOrNull()
        ?: WindowBounds(0, 0, WindowGeometry.DEFAULT_WIDTH, WindowGeometry.DEFAULT_HEIGHT)

    val plan = planStartupWindow(
        saved = saved,
        savedValid = savedValid,
        maximized = runCatching { DesktopPrefs.readMaximized() }.getOrDefault(false),
        workAreas = workAreas,
        defaultBounds = defaultBounds
    )

    return StartupWindow(
        size = startupWindowDpSize(plan.bounds, scale),
        position = startupWindowDpPosition(plan.bounds, scale),
        maximized = plan.maximized
    )
}

internal data class StartupWindowPlan(val bounds: WindowBounds, val maximized: Boolean)

/**
 * 像素 bounds → Compose 的 DpSize。**整条启动链路上只允许在这里除以一次 scale**；
 * Compose 会用同一个 scale 乘回像素，重复换算会让窗口在 125%/150% 下偏移。
 */
internal fun startupWindowDpSize(bounds: WindowBounds, scale: Double): DpSize {
    val safeScale = if (scale.isFinite() && scale >= 1.0) scale else 1.0
    return DpSize((bounds.width / safeScale).dp, (bounds.height / safeScale).dp)
}

/** 像素 bounds → Compose 的绝对位置（同样只换算一次）。 */
internal fun startupWindowDpPosition(bounds: WindowBounds, scale: Double): WindowPosition {
    val safeScale = if (scale.isFinite() && scale >= 1.0) scale else 1.0
    return WindowPosition.Absolute((bounds.x / safeScale).dp, (bounds.y / safeScale).dp)
}

internal data class StartupWindow(
    val size: DpSize,
    val position: WindowPosition,
    val maximized: Boolean = false
)

/**
 * 桌面端预览/截图入口：`PLUME_START=wiki|graph|lint|settings|page|orbit` 可直接打开对应屏幕。
 * 不设置时是正常的笔记列表。
 */
private fun desktopStartScreen(): Screen =
    when (System.getenv("PLUME_START")?.trim()?.lowercase()) {
        "wiki" -> Screen.Wiki
        "graph" -> Screen.WikiGraph
        "lint" -> Screen.WikiLint
        "settings" -> Screen.Settings
        "page" -> Screen.WikiPage(
            System.getenv("PLUME_PAGE")?.trim()?.takeIf { it.isNotEmpty() } ?: "overview.md"
        )
        "orbit" -> Screen.WikiOrbit(null)
        else -> Screen.Notes
    }

/** 供测试/诊断：当前生效的库文件路径。 */
internal fun currentDatabaseFile(): File = DesktopPaths.databaseFile()
