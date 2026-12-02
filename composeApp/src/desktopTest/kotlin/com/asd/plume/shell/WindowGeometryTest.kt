package com.asd.plume.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 窗口几何（design D22）。
 *
 * 这些函数是「多显示器拔掉/分辨率变化后窗口不要消失」的全部逻辑，
 * 不依赖 AWT 也能测：工作区列表由参数注入。
 */
class WindowGeometryTest {

    private val primary = WindowBounds(x = 0, y = 0, width = 1920, height = 1080)
    private val secondary = WindowBounds(x = 1920, y = 0, width = 1600, height = 900)

    @Test
    fun intersectionAreaHandlesOverlapAndMiss() {
        val a = WindowBounds(0, 0, 100, 100)
        val b = WindowBounds(50, 50, 100, 100)
        assertEquals(2500L, WindowGeometry.intersectionArea(a, b))
        assertEquals(0L, WindowGeometry.intersectionArea(a, WindowBounds(500, 500, 100, 100)))
        // 完全包含时取被包含面积
        assertEquals(
            10_000L,
            WindowGeometry.intersectionArea(WindowBounds(0, 0, 100, 100), WindowBounds(-100, -100, 1000, 1000))
        )
    }

    @Test
    fun visibleFractionDetectsWindowLeftOffScreen() {
        val onScreen = WindowBounds(100, 100, 800, 600)
        assertEquals(1.0, WindowGeometry.visibleFraction(onScreen, listOf(primary, secondary)))

        val mostlyOffScreen = WindowBounds(5000, 0, 480, 820)
        assertFalse(WindowGeometry.isVisibleEnough(mostlyOffScreen, listOf(primary, secondary)))
        assertEquals(0.0, WindowGeometry.visibleFraction(mostlyOffScreen, listOf(primary, secondary)))

        // 只露出一角（约 5.5%）也不够，用户抓不到标题栏
        val sliver = WindowBounds(1800, 900, 480, 820)
        assertTrue(WindowGeometry.visibleFraction(sliver, listOf(primary)) < WindowGeometry.MIN_VISIBLE_FRACTION)
        assertFalse(WindowGeometry.isVisibleEnough(sliver, listOf(primary)))
    }

    @Test
    fun bestWorkAreaPicksScreenWithMostOverlap() {
        val onSecondary = WindowBounds(2000, 100, 800, 600)
        assertEquals(
            secondary,
            WindowGeometry.bestWorkArea(onSecondary, listOf(primary, secondary), primary)
        )
        assertEquals(
            primary,
            WindowGeometry.bestWorkArea(WindowBounds(10, 10, 100, 100), listOf(primary, secondary), secondary)
        )
        assertEquals(
            primary,
            WindowGeometry.bestWorkArea(WindowBounds(9000, 9000, 100, 100), listOf(primary), primary)
        )
    }

    @Test
    fun clampIntoKeepsTitleBarReachableAndSizeSane() {
        val clamped = WindowGeometry.clampInto(
            WindowBounds(x = -800, y = -800, width = 300, height = 200),
            primary
        )
        assertEquals(WindowGeometry.MIN_WIDTH, clamped.width)
        assertEquals(WindowGeometry.MIN_HEIGHT, clamped.height)
        assertEquals(primary.x, clamped.x)
        assertEquals(primary.y, clamped.y)

        // D22 起上限是工作区 90%，给标题栏/任务栏与后续缩放留出余量
        val oversized = WindowGeometry.clampInto(WindowBounds(10, 10, 5000, 5000), primary)
        assertEquals(1728, oversized.width)
        assertEquals(972, oversized.height)
    }

    @Test
    fun restoreFallsBackToCenteredDefaultWhenSavedWindowIsGone() {
        val default = WindowGeometry.centered(primary)
        val result = WindowGeometry.restore(
            saved = WindowBounds(5000, 100, 480, 820),
            workAreas = listOf(primary),
            defaultBounds = default
        )
        assertEquals(default.x, result.x)
        assertEquals(default.y, result.y)
        assertEquals(default.width, result.width)
    }

    @Test
    fun restoreKeepsWindowOnSecondaryWhenStillThere() {
        val saved = WindowBounds(2000, 200, 900, 700)
        val result = WindowGeometry.restore(
            saved = saved,
            workAreas = listOf(primary, secondary),
            defaultBounds = WindowGeometry.centered(primary)
        )
        assertEquals(saved, result)
    }

    @Test
    fun restoreCentersWhenNoSavedBounds() {
        val default = WindowGeometry.centered(primary)
        val result = WindowGeometry.restore(null, listOf(primary), default)
        assertEquals(default, result)
    }

    @Test
    fun centeredStaysWithinSmallWorkArea() {
        val small = WindowBounds(x = 0, y = 0, width = 800, height = 600)
        val result = WindowGeometry.centered(small, width = 480, height = 820)
        assertEquals(160, result.x)
        // 高度放不下时贴顶，而不是算出负 y；上限是工作区的 90%（D22）
        assertEquals(0, result.y)
        assertEquals(480, result.width)
        // 600×0.9 = 540 小于最小高度 560，保底取 560
        assertEquals(560, result.height)
    }

    @Test
    fun clampIntoNeverExceedsNinetyPercentOfWorkArea() {
        // 1920×1080 的工作区：宽高最多 1728×972，给任务栏/标题栏留余量。
        val huge = WindowBounds(x = 0, y = 0, width = 5000, height = 4000)
        val clamped = WindowGeometry.clampInto(huge, primary)
        assertEquals(1728, clamped.width)
        assertEquals(972, clamped.height)
        assertEquals(0, clamped.x)
        assertEquals(0, clamped.y)
    }

    @Test
    fun clampIntoKeepsMinimumSizeOnTinyWorkArea() {
        val tiny = WindowBounds(x = 0, y = 0, width = 500, height = 400)
        val clamped = WindowGeometry.clampInto(WindowBounds(0, 0, 200, 200), tiny)
        // 工作区比最小尺寸还小时，保底给最小尺寸，绝不小于 380×560
        assertEquals(WindowGeometry.MIN_WIDTH, clamped.width)
        assertEquals(WindowGeometry.MIN_HEIGHT, clamped.height)
    }

    @Test
    fun minSizeScalesWithDisplayDpi() {
        // 100%: 380×560；150%: 570×840（D23：不能写死像素）
        assertEquals(WindowSize(380, 560), WindowGeometry.minSizeFor(1f))
        assertEquals(WindowSize(475, 700), WindowGeometry.minSizeFor(1.25f))
        assertEquals(WindowSize(570, 840), WindowGeometry.minSizeFor(1.5f))
        // 异常缩放值不产生 0 尺寸
        assertTrue(WindowGeometry.minSizeFor(0f).width > 0)
        assertTrue(WindowGeometry.minSizeFor(0f).height > 0)
    }

    @Test
    fun onScreenSavedBoundsSurviveRestoreButAreCapped() {
        val tooTall = WindowBounds(x = 100, y = 100, width = 1900, height = 1070)
        val restored = WindowGeometry.restore(tooTall, listOf(primary), WindowGeometry.centered(primary))
        assertEquals(1728, restored.width)
        assertEquals(972, restored.height)
    }
}
