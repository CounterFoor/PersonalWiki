package com.asd.plume

import com.asd.plume.shell.ControlProtocol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 转发失败时的收尾行为（t10）。
 *
 * 背景：第二实例把 `--open` 转发给首实例后，若首实例回 `ok=false`，旧实现会
 * `JOptionPane.showMessageDialog` 弹模态框——进程挂在等待点击上（自动化 45 秒超时），
 * 而且首实例的 Notices 横幅已经说过同一句话，用户看到两条重复提示。
 *
 * 现在锁住三条约定：
 * 1. 失败只产生**一行** stderr 文案，不再弹任何窗口；
 * 2. 退出码 0 = 成功，[EXIT_FORWARD_FAILED] = 失败（调用方据此 `exitProcess`，保证及时退出）；
 * 3. 文案沿用首实例 `reason`（与 t8 的 `MarkdownImport.decodeDetailed` 失败原因同源）。
 */
class ForwardFailureTest {

    @Test
    fun successfulForwardIsSilentAndExitsZero() {
        val response = ControlProtocol.Response(ok = true, opened = 1)

        val report = describeForwardResponse(response)

        assertEquals(0, report.exitCode)
        assertNull(report.message, "成功时第二实例应静默退出，不写任何提示")
        assertEquals(0, handleForwardedResponse(response) { error("成功路径不应输出错误：$it") })
    }

    @Test
    fun failedForwardReturnsNonZeroExitCode() {
        val response = ControlProtocol.Response(
            ok = false,
            reason = "无法解码文本：bad.md 既不是合法的 UTF-8，也不是系统默认字符集 GBK"
        )

        val report = describeForwardResponse(response)

        assertEquals(EXIT_FORWARD_FAILED, report.exitCode)
        assertTrue(EXIT_FORWARD_FAILED != 0, "失败必须是非 0 退出码")
    }

    @Test
    fun failedForwardKeepsFirstInstanceReason() {
        val reason = "找不到文件：nope.md"

        val message = describeForwardResponse(ControlProtocol.Response(ok = false, reason = reason)).message

        assertTrue(message!!.contains(reason), "第二实例的 stderr 必须复用首实例的失败原因，避免两套说法：$message")
    }

    @Test
    fun failedForwardWithoutReasonStillExplainsItself() {
        val message = describeForwardResponse(ControlProtocol.Response(ok = false, reason = null)).message

        assertTrue(message!!.contains("未知原因"))
    }

    @Test
    fun failureMessageIsOneLineSoItCannotBecomeADialog() {
        val message = describeForwardResponse(
            ControlProtocol.Response(ok = false, reason = "找不到文件：a.md\n无法解码文本：b.md")
        ).message!!

        assertEquals(1, message.lineSequence().filter { it.isNotBlank() }.count(), "只允许一行 stderr：$message")
    }

    @Test
    fun failureIsReportedOnlyToTheGivenSink() {
        val printed = mutableListOf<String>()

        val exitCode = handleForwardedResponse(
            ControlProtocol.Response(ok = false, reason = "找不到文件：nope.md"),
            printError = { printed += it }
        )

        assertEquals(EXIT_FORWARD_FAILED, exitCode)
        assertEquals(1, printed.size, "失败只允许写一条（单一通道）")
        assertTrue(printed.single().contains("nope.md"))
    }

    @Test
    fun failurePathReturnsImmediatelyWithoutOpeningAWindow() {
        // 旧实现会阻塞在模态对话框上；这里用「带超时的 join」把「不挂起」变成可断言的事实。
        var exitCode = -1
        val worker = Thread {
            exitCode = handleForwardedResponse(
                ControlProtocol.Response(ok = false, reason = "找不到文件：nope.md"),
                printError = {}
            )
        }
        worker.isDaemon = true
        worker.start()
        worker.join(2_000)

        assertFalse(worker.isAlive, "转发失败路径必须立刻返回，不能等待用户关闭对话框")
        assertEquals(EXIT_FORWARD_FAILED, exitCode)
        assertTrue(
            java.awt.Window.getWindows().none { it.isVisible },
            "转发失败不得打开任何 AWT 窗口（模态框会被这个断言抓住）"
        )
    }

    @Test
    fun startupAcquireCarriesExitCodeForMainToUse() {
        assertEquals(0, StartupAcquire.Cancelled.exitCode)
        assertEquals(EXIT_FORWARD_FAILED, StartupAcquire.Forwarded(EXIT_FORWARD_FAILED).exitCode)
    }
}
