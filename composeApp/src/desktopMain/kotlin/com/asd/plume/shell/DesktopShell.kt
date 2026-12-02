package com.asd.plume.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.asd.plume.data.DesktopShellContainer
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.navigation.DraftRequests
import com.asd.plume.navigation.Notices
import com.asd.plume.platform.DesktopPaths
import java.awt.Desktop
import java.awt.Frame
import java.awt.Rectangle
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.prefs.Preferences
import javax.swing.SwingUtilities

/**
 * 桌面外壳编排器（design P0：托盘 + 关闭语义 + 窗口几何）。
 *
 * 三类线程在这里汇合，规则写死：
 * - **AWT EDT**：Compose 组合、托盘菜单/鼠标回调、`onCloseRequest` 都在这里；
 * - **accept 线程**：单实例控制协议，要动界面一律走 [runOnUi]；
 * - **shutdown hook**：只做幂等兜底，不假设 UI 还活着。
 *
 * 「关闭」永远不是「关掉窗口」：托盘可用时隐藏窗口、进程继续常驻（D6–D9）；
 * 真退出只有一个入口 [quitApp]——存几何 → 移除托盘 → 关库 → 释放单实例锁 → 退出。
 * 少做任何一步的后果都在文档 §8 里：残留进程占着锁，下次双击 `.md` 就「打不开」。
 */
class DesktopShell(
    private val container: DesktopShellContainer,
    private val instance: SingleInstance,
    private val exit: () -> Unit,
    private val dataDir: File = DesktopPaths.dataDir(),
    private val preferences: Preferences = DesktopPrefs.node(),
    /**
     * 最后一步的硬退出。生产环境就是 `exitProcess(0)`，测试里换成 no-op，
     * 否则任何一条测退出路径的用例都会把测试 JVM 直接带走。
     */
    private val hardExit: () -> Unit = { kotlin.system.exitProcess(0) },
    /**
     * `.md` 关联的执行器。默认从「当前进程对应的启动器 exe」推导：
     * - jpackage 安装版/便携版都能拿到真实 exe；
     * - `gradle run` 时进程是 java.exe，[LauncherPaths] 会拒绝，这里即为 null，
     *   单实例转发过来的 ASSOCIATE 请求会回一句「找不到启动器」而不是写坏键（R6）。
     */
    private val registrar: FileAssociationRegistrar? =
        LauncherPaths.requireLauncher()?.let { FileAssociationRegistrar(it, dataDir, preferences) }
) {

    private val quitting = AtomicBoolean(false)

    /** 打开通道的草稿去重（D19）：同一次进程内同一个路径只变成一份草稿。 */
    private val importer = DraftImporter()

    init {
        // 把单实例控制协议的请求接进外壳（D13）。少了这一步，第二实例转发过来只会
        // 收到 "not-ready"，然后停在「羽记没有完成这次请求」的提示上。
        instance.setHandler { request -> handleRequest(request) }
    }

    @Volatile
    private var window: Window? = null

    @Volatile
    private var ready = false

    private var lastNormalBounds: WindowBounds? = null
    private val pendingActions = mutableListOf<() -> Unit>()
    private val pendingLock = Any()
    private val showLock = Any()

    /** 已经请求显示、但还没在 EDT 上执行完：此时到来的「窗口已激活」事件不能算数。 */
    private var showPending = false

    private val tray = TrayController(object : TrayController.Actions {
        override fun showWindow() {
            this@DesktopShell.showWindow()
        }

        override fun newNote() {
            this@DesktopShell.showWindow()
            AppCommands.send(AppCommand.NewNote)
        }

        override fun openWiki() {
            this@DesktopShell.showWindow()
            AppCommands.send(AppCommand.OpenWiki)
        }

        override fun openDataDir() {
            openDataFolder()
        }

        override fun quit() {
            quitApp()
        }
    })

    /** 关闭询问对话框是否可见；由 Compose 侧读取并渲染（D7）。 */
    var showCloseDialog by mutableStateOf(false)
        private set

    /** 「记住我的选择」复选框；每次弹窗重置为 false，只有显式勾选才落定。 */
    var rememberCloseChoice by mutableStateOf(false)

    val isTrayAvailable: Boolean get() = tray.isAvailable

    /** 最近一次被转交过来的「打开文件」请求，等 P1 的草稿导入接管（D19）。 */
    @Volatile
    var pendingOpenPaths: List<String> = emptyList()
        private set

    /** 本实例的控制令牌，测试里需要自己构造合法请求。 */
    val instanceToken: String get() = instance.token

    /** 返回 false 表示托盘不可用：关闭语义自动退化为「退出」（D4）。 */
    fun installTray(): Boolean = tray.install()

    /** 窗口建好后由 main.kt 调用；负责恢复几何并把早到的请求补上。 */
    fun attachWindow(newWindow: Window) {
        window = newWindow
        restoreGeometry(newWindow)
        newWindow.addComponentListener(object : ComponentAdapter() {
            override fun componentMoved(event: ComponentEvent) {
                rememberNormalBounds(newWindow)
            }

            override fun componentResized(event: ComponentEvent) {
                rememberNormalBounds(newWindow)
            }
        })
        ready = true
        drainPending()
    }

    /**
     * `onCloseRequest`：由窗口的关闭按钮 / Alt+F4 触发。
     *
     * 不关闭窗口——要么隐藏到托盘，要么弹三态询问，要么走 [quitApp]。
     */
    fun onCloseRequest() {
        if (quitting.get()) return
        if (!tray.isAvailable) {
            quitApp()
            return
        }
        when (ClosePolicy.decide(DesktopPrefs.readCloseBehavior(preferences), trayAvailable = true)) {
            CloseAction.Quit -> quitApp()
            CloseAction.Minimize -> hideToTray()
            CloseAction.Ask -> {
                rememberCloseChoice = false
                showCloseDialog = true
            }
        }
    }

    fun chooseMinimize() {
        val remember = rememberCloseChoice
        showCloseDialog = false
        if (remember) DesktopPrefs.writeCloseBehavior(CloseBehavior.MINIMIZE, preferences)
        hideToTray()
    }

    fun chooseQuit() {
        val remember = rememberCloseChoice
        showCloseDialog = false
        if (remember) DesktopPrefs.writeCloseBehavior(CloseBehavior.QUIT, preferences)
        quitApp()
    }

    fun dismissCloseDialog() {
        showCloseDialog = false
    }

    /** 显示并聚焦主窗口；任何线程都可调用。 */
    fun showWindow() {
        // 先记下「有人要窗口」，再在 EDT 上真的显示——否则这次显示发出的 WINDOW_ACTIVATED
        // 会被当成「窗口已经好了」，把还没排到的隐藏动作提前作废，窗口就再也关不掉。
        synchronized(showLock) { showPending = true }
        runOnUi {
            synchronized(showLock) { showPending = false }
            val current = window ?: return@runOnUi
            val frame = current as? Frame
            if (frame != null && frame.extendedState and Frame.ICONIFIED != 0) {
                frame.extendedState = frame.extendedState and Frame.ICONIFIED.inv()
            }
            current.isVisible = true
            current.toFront()
            current.requestFocus()
        }
    }

    /** 隐藏到托盘：窗口对象保留（`isVisible=false`），Compose 组合与数据库连接都继续存在（D8/D9）。 */
    fun hideToTray() {
        synchronized(showLock) { showPending = false }
        saveGeometry()
        window?.isVisible = false
        tray.notifyHiddenOnce()
    }

    /**
     * 唯一退出路径（D8）。顺序有意义：先存状态、再撤托盘、再关库、再放锁，最后才退出。
     * 重复调用安全（托盘退出 + 菜单退出 + 关闭询问可能撞车）。
     */
    fun quitApp() {
        if (!quitting.compareAndSet(false, true)) return
        saveGeometry()
        tray.remove()
        runCatching { container.close() }
        runCatching { instance.close() }
        runCatching { exit() }
        // 走到这里说明 ApplicationScope 已结束（或抛出了退出控制流）；兜底确保没有僵尸进程。
        runCatching { hardExit() }
    }

    fun openDataFolder() {
        runCatching {
            if (!dataDir.exists()) dataDir.mkdirs()
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(dataDir)
            }
        }
    }

    /** 单实例请求入口，运行在 accept 线程上；界面操作一律异步切回 EDT。 */
    fun handleRequest(request: ControlProtocol.Request): ControlProtocol.Response = when (request.op) {
        ControlProtocol.Op.FOCUS -> {
            if (requestWindowShown()) ControlProtocol.Response(ok = true) else notReady()
        }

        ControlProtocol.Op.OPEN -> openFiles(request.paths)

        ControlProtocol.Op.ASSOCIATE -> changeAssociation(associate = true, dryRun = request.paths.contains(FLAG_DRY_RUN))

        ControlProtocol.Op.UNASSOCIATE -> changeAssociation(associate = false, dryRun = request.paths.contains(FLAG_DRY_RUN))
    }

    /**
     * 打开 .md（D19）：先唤起窗口，再把文件读成「未保存草稿」投递给编辑器。
     *
     * 响应里的 `reason` 是人话摘要，第二实例会把它打印出来；`opened` 是真正变成草稿的文件数。
     * 导入失败的路径不会静默消失——摘要把每条原因带上（>8MB、非 Markdown、编码识别失败）。
     */
    private fun openFiles(paths: List<String>): ControlProtocol.Response {
        pendingOpenPaths = paths
        if (!requestWindowShown()) return notReady()
        if (!ready) {
            // 窗口还没 attachWindow：保留路径，attachWindow 时由 drainPending 补投。
            return ControlProtocol.Response(ok = true, opened = 0, reason = REASON_DRAFT_PENDING)
        }
        val batch = importer.import(paths)
        val delivered = deliverDrafts(batch)
        return ControlProtocol.Response(
            ok = delivered || batch.problems.isEmpty(),
            opened = if (delivered) batch.drafts.size else 0,
            reason = summaryOf(batch),
        )
    }

    /** 打开结果摘要：只在有问题或跳过的文件时才写 reason，正常打开保持 null。 */
    private fun summaryOf(batch: MarkdownImport.Batch): String? {
        val notes = buildList {
            addAll(batch.problems)
            if (batch.duplicates.isNotEmpty()) add("已跳过 ${batch.duplicates.size} 个重复文件。")
            if (batch.ignored > 0) add("已忽略 ${batch.ignored} 个非 Markdown 文件（只支持 .md）。")
        }
        return notes.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /**
     * 关联/反关联（D18）：由第二实例的 `--associate`/`--unassociate` 转发过来执行，
     * 好处是运行中的实例能立刻刷新状态并在窗口里提示，CLI 进程则拿到完整报告打印出来。
     */
    private fun changeAssociation(associate: Boolean, dryRun: Boolean): ControlProtocol.Response {
        val action = when {
            associate && dryRun -> "检查关联"
            associate -> "登记 .md 打开方式"
            dryRun -> "检查取消关联"
            else -> "取消 .md 关联"
        }
        val current = registrar ?: return ControlProtocol.Response(
            ok = false,
            reason = "找不到羽记的启动器程序（当前进程不是 Plume.exe）；请在安装版或便携版里重试。",
        )
        val outcome = if (associate) current.associate(dryRun) else current.unassociate(dryRun)
        val report = outcome.render(action)
        if (!dryRun) {
            Notices.show(report.lineSequence().first())
            showHint(report.lineSequence().first())
        }
        return ControlProtocol.Response(ok = outcome.ok, opened = 0, reason = report)
    }

    /**
     * 拖拽入口（design D27）：与单实例 `OPEN` 请求共用同一条待打开通道 [pendingOpenPaths]，
     * 不在这里解析 Markdown——解析属于打开通道（t3），这里只做文件类型过滤与唤起窗口。
     *
     * @return 被接受的路径（调用方可用于状态提示）。
     */
    fun receiveDroppedPaths(paths: List<String>): List<String> {
        val accepted = DropFiles.markdownOnly(paths)
        if (accepted.isEmpty()) {
            if (DropFiles.rejectedCount(paths) > 0) {
                showHint("只支持拖入 Markdown 文件（.md）")
            }
            return emptyList()
        }
        pendingOpenPaths = accepted
        showWindow()
        val batch = importer.import(accepted)
        deliverDrafts(batch)
        batch.problems.firstOrNull()?.let { showHint(it) }
        return accepted
    }

    /** 把一次导入结果投递给编辑器（D19）。必须走带 replay 的 [DraftRequests]，窗口刚显示也能收到。 */
    private fun deliverDrafts(batch: MarkdownImport.Batch): Boolean {
        if (batch.drafts.isEmpty()) return false
        DraftRequests.deliver(batch.drafts)
        return true
    }

    /** 轻量提示：托盘气泡，不弹窗也不抢焦点。 */
    fun showHint(message: String) {
        runCatching { tray.showHint(message) }
    }

    /**
     * 请求显示窗口，并等到它在 EDT 上真的执行完再回话。
     *
     * 直接回 `ok` 会让第二实例刚启动就退出，首实例的窗口却可能还没抬起（实测过：第二个进程
     * 先于窗口显示结束，任务栏里闪一下就没有了）。这里等 [acceptWaitMillis]，超时按 not-ready 回。
     */
    private fun requestWindowShown(): Boolean {
        showWindow()
        if (SwingUtilities.isEventDispatchThread()) return true
        val deadline = System.nanoTime() + acceptWaitMillis * 1_000_000L
        while (System.nanoTime() < deadline) {
            val settled = synchronized(showLock) {
                if (!showPending) {
                    true
                } else {
                    false
                }
            }
            if (settled) return true
            Thread.sleep(10)
        }
        return false
    }

    private fun notReady() = ControlProtocol.Response(ok = false, reason = REASON_NOT_READY)

    /** shutdown hook 与「窗口被系统关掉」的兜底：只清理，不再弹任何 UI。 */
    fun cleanupForShutdown() {
        if (!quitting.compareAndSet(false, true)) {
            return
        }
        runCatching { saveGeometry() }
        runCatching { tray.remove() }
        runCatching { container.close() }
        runCatching { instance.close() }
    }

    fun saveGeometry() {
        val current = window ?: return
        val frame = current as? Frame
        val maximized = frame != null && frame.extendedState and Frame.MAXIMIZED_BOTH == Frame.MAXIMIZED_BOTH
        val bounds = if (maximized) lastNormalBounds ?: current.bounds.toWindowBounds() else current.bounds.toWindowBounds()
        if (bounds.width <= 0 || bounds.height <= 0) return
        DesktopPrefs.writeWindowBounds(bounds, maximized, preferences)
    }

    private fun restoreGeometry(target: Window) {
        val saved = if (preferences.getBoolean(DesktopPrefs.KEY_WINDOW_VALID, false)) {
            DesktopPrefs.readWindowBounds(preferences)
        } else {
            null
        }
        val areas = runCatching { WindowGeometry.screenWorkAreas() }.getOrDefault(emptyList())
        val restored = WindowGeometry.restore(saved, areas, WindowGeometry.defaultBounds())
        // 两段式：先尺寸后位置（D22）；最大化放到最后，避免被 setBounds 清掉。
        target.setSize(restored.width, restored.height)
        target.setLocation(restored.x, restored.y)
        lastNormalBounds = restored
        if (saved != null && DesktopPrefs.readMaximized(preferences)) {
            (target as? Frame)?.extendedState = Frame.MAXIMIZED_BOTH
        }
    }

    private fun rememberNormalBounds(target: Window) {
        if (!target.isVisible) return
        val frame = target as? Frame
        if (frame != null && frame.extendedState and Frame.MAXIMIZED_BOTH != 0) return
        if (frame != null && frame.extendedState and Frame.ICONIFIED != 0) return
        val bounds = target.bounds.toWindowBounds()
        if (bounds.width > 0 && bounds.height > 0) lastNormalBounds = bounds
    }

    private fun runOnUi(action: () -> Unit) {
        if (SwingUtilities.isEventDispatchThread()) {
            action()
            return
        }
        if (!ready) {
            synchronized(pendingLock) {
                if (!ready) {
                    pendingActions += action
                    return
                }
            }
        }
        SwingUtilities.invokeLater(action)
    }

/** accept 线程上排队的请求最多等这么久；超时就回 not-ready，避免第二实例被 READ_TIMEOUT 截断。 */
    private val acceptWaitMillis = SingleInstance.READ_TIMEOUT_MS - 250L

    /**
     * 把挂起动作安全地接到正在调用它的 EDT 上（[EventQueue.isDispatchThread] 为真时同步执行）。
     *
     * 不能在这里再用一次 `SwingUtilities.invokeLater`：点「最小化到托盘」时我们正好在 EDT 里，
     * 再往队列尾追加一个任务去 `isVisible=false`，而排在后面的东西（主窗口下一次绘制、
     * 关闭弹窗自己的退出动画与模态清理）会先跑——结果就是隐藏被抵消、窗口永远关不掉，
     * 弹窗也清不掉、模态一直挂着（实测出现过）。
     */
    private fun drainPending() {
        val actions = synchronized(pendingLock) {
            val copy = pendingActions.toList()
            pendingActions.clear()
            copy
        }
        actions.forEach { action ->
            if (SwingUtilities.isEventDispatchThread()) {
                action()
            } else {
                SwingUtilities.invokeLater(action)
            }
        }
    }

    companion object {
        /** 外壳还没接管窗口（例如启动早期），这次请求请对方稍后再试。 */
        const val REASON_NOT_READY = "not-ready"

        /** 首实例只保留了路径、还没完成导入（窗口刚显示、草稿通道尚未消费）。 */
        const val REASON_DRAFT_PENDING = "draft-import-pending"

        /**
         * 转发 ASSOCIATE/UNASSOCIATE 时用来标记「只检查不写」。
         * 复用 `Request.paths` 而不改控制协议：协议只有 op + paths 两个字段（ControlProtocol VERSION=1）。
         */
        const val FLAG_DRY_RUN = "--dry-run"
    }
}

private fun Rectangle.toWindowBounds(): WindowBounds = WindowBounds(x, y, width, height)
