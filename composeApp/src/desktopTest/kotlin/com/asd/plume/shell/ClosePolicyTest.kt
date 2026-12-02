package com.asd.plume.shell

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 关闭语义的纯函数部分（design D6 / §9.1 ClosePolicyTest）。
 *
 * 这里不碰 Compose 与 SystemTray：只验证「偏好 + 托盘可用性 → 动作」的映射，
 * 真机行为由 DesktopShell 集成验证。
 */
class ClosePolicyTest {

    @Test
    fun unknownOrMissingPreferenceFallsBackToAsk() {
        assertEquals(CloseBehavior.ASK, CloseBehavior.fromPref(null))
        assertEquals(CloseBehavior.ASK, CloseBehavior.fromPref(""))
        assertEquals(CloseBehavior.ASK, CloseBehavior.fromPref("nonsense"))
        // 大小写/空白宽容：手工改过 prefs 文件的人不该被卡住
        assertEquals(CloseBehavior.MINIMIZE, CloseBehavior.fromPref(" MINIMIZE "))
        assertEquals(CloseBehavior.QUIT, CloseBehavior.fromPref("Quit"))
    }

    @Test
    fun askWithTrayAsks() {
        assertEquals(CloseAction.Ask, ClosePolicy.decide(CloseBehavior.ASK, trayAvailable = true))
    }

    @Test
    fun askWithoutTrayQuitsInsteadOfHiding() {
        // D4：没有托盘还「关闭即隐藏」会让窗口永远回不来，必须退化为退出
        assertEquals(CloseAction.Quit, ClosePolicy.decide(CloseBehavior.ASK, trayAvailable = false))
    }

    @Test
    fun minimizeWithTrayHidesToTray() {
        assertEquals(CloseAction.Minimize, ClosePolicy.decide(CloseBehavior.MINIMIZE, trayAvailable = true))
    }

    @Test
    fun minimizeWithoutTrayStillQuits() {
        assertEquals(CloseAction.Quit, ClosePolicy.decide(CloseBehavior.MINIMIZE, trayAvailable = false))
    }

    @Test
    fun explicitQuitAlwaysQuits() {
        assertEquals(CloseAction.Quit, ClosePolicy.decide(CloseBehavior.QUIT, trayAvailable = true))
        assertEquals(CloseAction.Quit, ClosePolicy.decide(CloseBehavior.QUIT, trayAvailable = false))
    }
}
