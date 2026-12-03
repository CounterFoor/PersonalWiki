package com.asd.plume.ui.desktop

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 桌面三栏的可调宽度。
 *
 * 三个数值都是 **dp**（不是像素），拖拽时由 `LocalDensity` 把事件里的像素位移换算过来，
 * 这样 100% / 125% / 150% 缩放下拖拽手感一致。
 */
@Immutable
data class DesktopPaneWidths(
    val sidebar: Dp = DEFAULT_SIDEBAR,
    val list: Dp = DEFAULT_LIST,
    val inspector: Dp = DEFAULT_INSPECTOR
) {
    companion object {
        val DEFAULT_SIDEBAR: Dp = 228.dp
        val DEFAULT_LIST: Dp = 344.dp
        val DEFAULT_INSPECTOR: Dp = 272.dp

        /** 侧栏再窄会挤掉「知识网络」名字，再宽会挤压列表。 */
        val SIDEBAR_RANGE: ClosedFloatingPointRange<Float> = 180f..320f

        /** 列表要容下三行摘要，280 是底线；560 以上详情区会明显变窄。 */
        val LIST_RANGE: ClosedFloatingPointRange<Float> = 280f..560f

        /** 信息栏只有 label + 单行值，220 够用；420 是「占太多」的上限。 */
        val INSPECTOR_RANGE: ClosedFloatingPointRange<Float> = 220f..420f
    }
}

/**
 * 把任意输入夹到合法区间。
 *
 * 拖拽、持久化读回、窗口变窄重算都可能给出越界值，统一走这里，调用方不再重复判断。
 * `Float.NaN` 之类的脏值回落到默认宽度，避免布局算不出来。
 */
fun DesktopPaneWidths.clamped(): DesktopPaneWidths = DesktopPaneWidths(
    sidebar = sidebar.coerceIn(DesktopPaneWidths.SIDEBAR_RANGE),
    list = list.coerceIn(DesktopPaneWidths.LIST_RANGE),
    inspector = inspector.coerceIn(DesktopPaneWidths.INSPECTOR_RANGE)
)

private fun Dp.coerceIn(range: ClosedFloatingPointRange<Float>): Dp {
    val value = this.value
    if (value.isNaN()) return DesktopPaneWidths.DEFAULT_LIST
    return value.coerceIn(range.start, range.endInclusive).dp
}

/**
 * 读取 / 写入三栏宽度。
 *
 * 桌面端落到 `java.util.prefs`（与窗口几何同一个节点，见 `DesktopPrefs`）；
 * 移动端永远不会进入 [DesktopWorkspace]，实际实现是空操作。
 */
expect fun loadDesktopPaneWidths(): DesktopPaneWidths

expect fun saveDesktopPaneWidths(widths: DesktopPaneWidths)
