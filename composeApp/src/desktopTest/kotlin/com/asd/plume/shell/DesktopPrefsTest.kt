package com.asd.plume.shell

import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 偏好读写（design §6.1）。用独立节点隔离，绝不碰真实用户的 `com/asd/plume`。
 *
 * 关注两件事：坏值/缺值不炸；写进去的值能原样读回来（下次启动还原窗口依赖它）。
 */
class DesktopPrefsTest {

    private lateinit var prefs: Preferences

    @BeforeTest
    fun setUp() {
        prefs = Preferences.userRoot().node("com/asd/plume-test-${UUID.randomUUID()}")
    }

    @AfterTest
    fun tearDown() {
        runCatching { prefs.removeNode() }
    }

    @Test
    fun closeBehaviorRoundTrip() {
        assertEquals(CloseBehavior.ASK, DesktopPrefs.readCloseBehavior(prefs))
        DesktopPrefs.writeCloseBehavior(CloseBehavior.MINIMIZE, prefs)
        assertEquals(CloseBehavior.MINIMIZE, DesktopPrefs.readCloseBehavior(prefs))
        DesktopPrefs.writeCloseBehavior(CloseBehavior.QUIT, prefs)
        assertEquals(CloseBehavior.QUIT, DesktopPrefs.readCloseBehavior(prefs))
    }

    @Test
    fun garbageCloseBehaviorFallsBackToAsk() {
        prefs.put(DesktopPrefs.KEY_CLOSE_BEHAVIOR, "42")
        assertEquals(CloseBehavior.ASK, DesktopPrefs.readCloseBehavior(prefs))
    }

    @Test
    fun windowBoundsNeedValidFlag() {
        assertFalse(DesktopPrefs.readWindowValid(prefs))
        assertNull(DesktopPrefs.readWindowBounds(prefs))

        val bounds = WindowBounds(x = 120, y = 80, width = 1024, height = 768)
        DesktopPrefs.writeWindowBounds(bounds, maximized = true, preferences = prefs)

        assertTrue(DesktopPrefs.readWindowValid(prefs))
        assertEquals(bounds, DesktopPrefs.readWindowBounds(prefs))
        assertTrue(DesktopPrefs.readMaximized(prefs))
    }

    @Test
    fun zeroSizedSavedBoundsAreIgnored() {
        // 早期版本只存了 window.width/height；宽度为 0 时不能把窗口缩成一条线
        prefs.putBoolean(DesktopPrefs.KEY_WINDOW_VALID, true)
        prefs.putInt(DesktopPrefs.KEY_WINDOW_WIDTH, 0)
        prefs.putInt(DesktopPrefs.KEY_WINDOW_HEIGHT, 0)
        assertNull(DesktopPrefs.readWindowBounds(prefs))
    }
}
