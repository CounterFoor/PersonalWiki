package com.asd.plume.ui.desktop

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopPaneWidthsTest {

    @Test
    fun defaultsAreInsideTheirRanges() {
        val widths = DesktopPaneWidths()
        assertEquals(DesktopPaneWidths.DEFAULT_SIDEBAR, widths.sidebar)
        assertEquals(DesktopPaneWidths.DEFAULT_LIST, widths.list)
        assertEquals(DesktopPaneWidths.DEFAULT_INSPECTOR, widths.inspector)
        assertEquals(widths, widths.clamped())
    }

    @Test
    fun clampingPullsWidthsBackIntoRange() {
        val clamped = DesktopPaneWidths(sidebar = 40.dp, list = 900.dp, inspector = 10.dp).clamped()
        assertEquals(180.dp, clamped.sidebar)
        assertEquals(560.dp, clamped.list)
        assertEquals(220.dp, clamped.inspector)
    }

    @Test
    fun clampingKeepsLegalWidthsUntouched() {
        val widths = DesktopPaneWidths(sidebar = 260.dp, list = 420.dp, inspector = 300.dp)
        assertEquals(widths, widths.clamped())
    }

    @Test
    fun dragPastLimitStopsAtLimit() {
        // 模拟连续拖拽：每次 +40dp，侧栏不会超过 320dp。
        var current = DesktopPaneWidths()
        repeat(10) {
            current = current.copy(sidebar = current.sidebar + 40.dp).clamped()
        }
        assertEquals(320.dp, current.sidebar)
    }

    @Test
    fun inspectorGrowsWhenDraggedLeft() {
        // 手柄向左拖 = 负位移；工作区里按 `- delta` 换算，这里直接验证 clamp 与结果。
        val grew = DesktopPaneWidths().copy(inspector = DesktopPaneWidths().inspector + 120.dp).clamped()
        assertEquals(392.dp, grew.inspector)
    }
}
