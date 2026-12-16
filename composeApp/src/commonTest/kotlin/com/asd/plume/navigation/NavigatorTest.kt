package com.asd.plume.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 导航手势 → 方向标记（`lastAction`）。
 *
 * 手机端的转场（前进从右推入、返回从左回来、切 tab 只淡入淡出）只读这一个字段，
 * 它必须与栈的变化严格同步：失败的 pop 不能改写方向。
 */
class NavigatorTest {

    @Test
    fun pushAndPopCarryTheirOwnDirection() {
        val navigator = Navigator(Screen.Notes)
        navigator.push(Screen.NoteEditor(noteId = "n1"))
        assertEquals(NavAction.Push, navigator.lastAction)
        assertEquals(Screen.NoteEditor(noteId = "n1"), navigator.current)

        navigator.push(Screen.Settings)
        assertEquals(NavAction.Push, navigator.lastAction)

        assertTrue(navigator.pop())
        assertEquals(NavAction.Pop, navigator.lastAction)
        assertEquals(Screen.NoteEditor(noteId = "n1"), navigator.current)

        assertTrue(navigator.pop())
        assertFalse(navigator.pop(), "根页面再返回应交给系统")
        // 失败的 pop 不应把方向改成 Pop
        val last = navigator.lastAction
        assertFalse(navigator.pop())
        assertEquals(last, navigator.lastAction)
    }

    @Test
    fun switchTabResetsStackAndDirection() {
        val navigator = Navigator(Screen.Notes)
        navigator.push(Screen.NoteEditor(noteId = null))
        navigator.switchTab(Screen.Wiki)

        assertEquals(NavAction.Switch, navigator.lastAction)
        assertEquals(Screen.Wiki, navigator.current)
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun tabOfNestedScreensKeepsParentTabHighlighted() {
        assertEquals(Screen.Notes, Screen.NoteEditor("n1").tab())
        assertEquals(Screen.Wiki, Screen.WikiPage("a.md").tab())
        assertEquals(Screen.Wiki, Screen.WikiOrbit(null).tab())
        assertEquals(Screen.Settings, Screen.Settings.tab())
    }
}
