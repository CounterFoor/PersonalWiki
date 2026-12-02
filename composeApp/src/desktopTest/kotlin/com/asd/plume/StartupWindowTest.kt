package com.asd.plume

import com.asd.plume.shell.WindowBounds
import com.asd.plume.shell.WindowGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 启动窗口几何（D22 / t7）。
 *
 * 这里锁住的是「启动路径也必须过工作区校验」：曾经先按 prefs 里的像素直接定位，
 * 越界窗口会落在屏幕外，用户看起来就是「双击没反应」。本测试覆盖四类输入：
 * 越界、正常、空、最大化。
 */
class StartupWindowTest {

    private val primary = WindowBounds(x = 0, y = 0, width = 1920, height = 1080)
    private val secondary = WindowBounds(x = 1920, y = 0, width = 1600, height = 900)
    private val areas = listOf(primary, secondary)
    private val defaultBounds = WindowGeometry.centered(primary)

    private fun plan(
        saved: WindowBounds?,
        savedValid: Boolean = true,
        maximized: Boolean = false
    ) = planStartupWindow(
        saved = saved,
        savedValid = savedValid,
        maximized = maximized,
        workAreas = areas,
        defaultBounds = defaultBounds
    )

    @Test
    fun offScreenSavedBoundsFallBackInsideWorkArea() {
        // 屏幕外很远：必须回落成可见窗口，而不是把窗口丢在 9000,9000。
        val result = plan(WindowBounds(9000, 9000, 480, 820)).bounds

        assertTrue(
            WindowGeometry.visibleFraction(result, areas) >= WindowGeometry.MIN_VISIBLE_FRACTION,
            "越界窗口必须至少有 25% 可见，实际=${WindowGeometry.visibleFraction(result, areas)}"
        )
        assertTrue(result.x >= 0 && result.x + result.width <= primary.width)
        assertTrue(result.y >= 0 && result.y + result.height <= primary.height)
        // 宽度/高度仍保持用户保存的值（480×820 本来就不超过工作区 90%）。
        assertEquals(480, result.width)
        assertEquals(820, result.height)
    }

    @Test
    fun visibleSavedBoundsAreRestoredExactly() {
        val saved = WindowBounds(200, 200, 480, 820)
        val result = plan(saved).bounds
        assertEquals(saved, result)
    }

    @Test
    fun missingSavedBoundsCenterOnPrimaryWorkArea() {
        val result = plan(saved = null).bounds
        assertEquals(defaultBounds, result)
        // 居中而不是 0,0：左右两侧留白基本相等。
        assertEquals(primary.width - result.width, result.x * 2)
    }

    @Test
    fun invalidSavedBoundsAreIgnoredEvenWhenParsable() {
        // window.valid=false 时即便 prefs 里有 x/y 也要忽略（避免上次异常退出留下的脏值）
        val result = plan(WindowBounds(200, 200, 480, 820), savedValid = false).bounds
        assertEquals(defaultBounds, result)
    }

    @Test
    fun maximizedIsRetainedOnlyWhenWindowStillOnScreen() {
        assertTrue(plan(WindowBounds(200, 200, 480, 820), maximized = true).maximized)
        assertFalse(plan(WindowBounds(9000, 9000, 480, 820), maximized = true).maximized)
        assertFalse(plan(saved = null, maximized = true).maximized)
    }

    @Test
    fun oversizedButVisibleSavedBoundsAreClampedToNinetyPercent() {
        // 窗口大部分在屏内（可见度 >25%），只夹尺寸，不整体回落居中。
        val result = plan(WindowBounds(0, 0, 1900, 1070)).bounds
        assertEquals(WindowGeometry.maxWidth(primary), result.width)
        assertEquals(WindowGeometry.maxHeight(primary), result.height)
    }

    @Test
    fun barelyVisibleSavedBoundsFallBackToCentered() {
        // 5000×4000 只有 10% 在主屏上：比 90% 超尺寸更优先的是「找回窗口」，整体回落居中。
        val result = plan(WindowBounds(0, 0, 5000, 4000)).bounds
        assertEquals(defaultBounds, result)
    }

    @Test
    fun dpConversionHappensExactlyOnce() {
        // 1040,334 是 480×820 窗口在 2560 宽屏、100% 缩放下的居中位置。
        val bounds = WindowBounds(1040, 334, 480, 820)
        val size = startupWindowDpSize(bounds, 1.25)
        val position = startupWindowDpPosition(bounds, 1.25)

        // 只除以一次 scale：Dp 数值 × scale 必须回到原始像素，不能多算成 480×1.25×1.25。
        assertEquals(480f, size.width.value * 1.25f, 0.01f)
        assertEquals(820f, size.height.value * 1.25f, 0.01f)
        assertEquals(1040f, position.x.value * 1.25f, 0.01f)
        assertEquals(334f, position.y.value * 1.25f, 0.01f)

        // 异常缩放值退化为 1.0，不产生 NaN/负尺寸。
        assertEquals(480f, startupWindowDpSize(bounds, 0.0).width.value, 0.01f)
        assertEquals(1040f, startupWindowDpPosition(bounds, Double.NaN).x.value, 0.01f)
    }

    @Test
    fun secondaryScreenBoundsKeepPositionOnThatScreen() {
        // 主屏在左、副屏在右：保存值本来就在副屏上，不能被拉回主屏；
        // 高度 820 超过副屏工作区 90%（810），所以纵向被夹，x 保持在副屏。
        val result = plan(WindowBounds(2200, 100, 480, 820)).bounds
        assertEquals(2200, result.x)
        assertEquals(WindowGeometry.maxHeight(secondary), result.height)
        assertTrue(result.y >= 0 && result.y + result.height <= secondary.height)
    }
}
