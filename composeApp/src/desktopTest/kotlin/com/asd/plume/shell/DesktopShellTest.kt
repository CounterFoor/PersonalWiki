package com.asd.plume.shell

import com.asd.plume.data.createDesktopShellContainer
import com.asd.plume.navigation.DraftRequests
import java.awt.Frame
import java.awt.Window
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import javax.swing.SwingUtilities
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 外壳与单实例之间的接线测试（D13）。
 *
 * 这类 bug 单测最容易漏：`SingleInstance` 自己能收发，但没人把 `handler` 接上，
 * 第二实例就只会收到 `not-ready`，用户看到的是「羽记没有完成这次请求」。
 * 所以这里真的起两个实例、真的走回环 socket。
 */
class DesktopShellTest {

    private lateinit var dir: File
    private lateinit var prefs: Preferences
    private var primary: SingleInstance? = null
    private var container: com.asd.plume.data.DesktopShellContainer? = null
    private var shell: DesktopShell? = null

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("plume-shell").toFile()
        prefs = Preferences.userRoot().node("com/asd/plume-test-${UUID.randomUUID()}")
        // 提示流是 replay=1 的全局对象：清掉上个用例留下的草稿，避免串味。
        DraftRequests.consume()
    }

    @AfterTest
    fun tearDown() {
        runCatching { container?.close() }
        runCatching { primary?.close() }
        runCatching { dir.deleteRecursively() }
        runCatching { prefs.removeNode() }
    }

    private fun startPrimary(): DesktopShell {
        val acquired = SingleInstance.acquireOrForward(
            args = DesktopArgs.parse(emptyArray()),
            dataDir = dir,
            appVersion = "test"
        )
        assertIs<AcquireResult.Primary>(acquired)
        val instance = acquired.instance
        primary = instance
        val shellContainer = createDesktopShellContainer(File(dir, "shell-test.db"))
        container = shellContainer
        return DesktopShell(
            container = shellContainer,
            instance = instance,
            exit = {},
            dataDir = dir,
            preferences = prefs
        ).also { shell = it }
    }

    @Test
    fun `second instance open request reaches the shell`() {
        val shell = startPrimary()
        showWindowOnEdt(shell)
        val file = File(dir, "笔记.md").apply { writeText("# 标题\n\n正文") }

        val second = SingleInstance.acquireOrForward(
            args = DesktopArgs.parse(arrayOf(file.absolutePath)),
            dataDir = dir,
            appVersion = "test"
        )

        assertIs<AcquireResult.Forwarded>(second)
        assertTrue(second.response.ok, "首实例应确认收到打开请求：${second.response.reason}")
        assertEquals(1, second.response.opened, "应报告打开了 1 个文件")
        assertNull(second.response.reason, "正常导入不应带提示：${second.response.reason}")
        assertEquals(listOf(file.absolutePath), shell.pendingOpenPaths)
    }

    @Test
    fun `open request for a missing file reports why instead of silence`() {
        val shell = startPrimary()
        showWindowOnEdt(shell)

        val response = shell.handleRequest(
            ControlProtocol.Request(
                token = shell.instanceToken,
                op = ControlProtocol.Op.OPEN,
                paths = listOf("C:/notes/不存在.md"),
            )
        )

        assertTrue(!response.ok, "文件不存在时不能装作打开成功")
        assertEquals(0, response.opened)
        assertTrue(response.reason?.contains("找不到") == true, "应说明原因：${response.reason}")
    }

    @Test
    fun `second instance focus request is acknowledged`() {
        startPrimary()
        showWindowOnEdt(shell!!)

        val second = SingleInstance.acquireOrForward(
            args = DesktopArgs.parse(emptyArray()),
            dataDir = dir,
            appVersion = "test"
        )

        assertIs<AcquireResult.Forwarded>(second)
        assertTrue(second.response.ok, "聚焦请求不应被拒绝：${second.response.reason}")
    }

    @Test
    fun `associate request is reported instead of silently dropped`() {
        startPrimary()

        val second = SingleInstance.acquireOrForward(
            args = DesktopArgs.parse(arrayOf("--associate")),
            dataDir = dir,
            appVersion = "test"
        )

        assertIs<AcquireResult.Forwarded>(second)
        // 测试 JVM 不是 jpackage 启动器（拒绝 java.exe），所以这里应该给出可读原因，
        // 而不是托盘/CLI 都拿不到反馈的「unsupported」。
        assertTrue(!second.response.ok)
        assertTrue(
            second.response.reason?.contains("启动器") == true,
            "应说明为什么无法登记：${second.response.reason}"
        )
    }

    @Test
    fun `window requests answer not-ready until the shell has an attached window`() {
        startPrimary()

        // 窗口还没接管（启动早期）：不能回 ok，否则第二实例会先退出、首实例的窗口却没抬起。
        assertEquals(DesktopShell.REASON_NOT_READY, shell!!.handleRequest(focus()).reason)

        showWindowOnEdt(shell!!)
        val file = File(dir, "b.md").apply { writeText("正文") }

        val opened = shell!!.handleRequest(
            ControlProtocol.Request(
                token = shell!!.instanceToken,
                op = ControlProtocol.Op.OPEN,
                paths = listOf(file.absolutePath),
            )
        )
        assertTrue(opened.ok, "接管窗口后打开请求应成功：${opened.reason}")
        assertEquals(1, opened.opened)
    }

    @Test
    fun `quit releases the single instance lock and removes its info file`() {
        startPrimary()
        val infoFile = File(dir, SingleInstance.INFO_FILE_NAME)
        assertTrue(infoFile.exists(), "主实例应写出 instance.json")

        var exitCalls = 0
        var hardExitCalls = 0
        val quittingShell = DesktopShell(
            container = container!!,
            instance = primary!!,
            exit = { exitCalls += 1 },
            dataDir = dir,
            preferences = prefs,
            hardExit = { hardExitCalls += 1 }
        )
        quittingShell.quitApp()

        assertEquals(1, exitCalls, "退出回调应恰好被调用一次")
        assertEquals(1, hardExitCalls, "兜底硬退出应恰好被调用一次（否则会留僵尸进程）")

        // 锁必须真的放掉：否则下次双击 .md 只会看到「打不开」，因为残留进程占着锁。
        assertTrue(!infoFile.exists(), "退出后 instance.json 应被删除")
        val again = SingleInstance.acquireOrForward(
            args = DesktopArgs.parse(emptyArray()),
            dataDir = dir,
            appVersion = "test"
        )
        assertIs<AcquireResult.Primary>(again)
        again.instance.close()
    }

    @Test
    fun `quit is idempotent when tray exit and menu exit race`() {
        startPrimary()
        var exitCalls = 0
        val quittingShell = DesktopShell(
            container = container!!,
            instance = primary!!,
            exit = { exitCalls += 1 },
            dataDir = dir,
            preferences = prefs,
            hardExit = {}
        )
        quittingShell.quitApp()
        quittingShell.quitApp()
        assertEquals(1, exitCalls, "重复退出不应再走一遍清理流程")
    }

    private fun focus() = ControlProtocol.Request(
        token = shell!!.instanceToken,
        op = ControlProtocol.Op.FOCUS
    )

    /** 无头测试里没有 Compose 窗口：挂一个真实但不可见的 Frame，让外壳「已接管窗口」。 */
    private fun showWindowOnEdt(shell: DesktopShell) {
        val window = Window(Frame())
        SwingUtilities.invokeAndWait { shell.attachWindow(window) }
        try {
            val response = shell.handleRequest(focus())
            assertTrue(response.ok, "接管窗口后聚焦请求应成功：${response.reason}")
        } finally {
            window.dispose()
        }
    }
}
