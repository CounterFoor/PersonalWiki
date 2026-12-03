package com.asd.plume.ui.desktop

import androidx.compose.ui.unit.dp
import com.asd.plume.shell.DesktopPrefs

/**
 * 桌面实际实现：宽度存在 `java.util.prefs` 的 `com/asd/plume` 节点，
 * 与窗口几何、关闭行为同一个地方，卸载重装前都在。
 *
 * 存的是整 dp（`Dp.value` 四舍五入），避免浮点尾数把 228 存成 227.9999。
 */
actual fun loadDesktopPaneWidths(): DesktopPaneWidths {
    val (sidebar, list, inspector) = DesktopPrefs.readPaneWidths()
    val defaults = DesktopPaneWidths()
    return DesktopPaneWidths(
        sidebar = if (sidebar > 0) sidebar.dp else defaults.sidebar,
        list = if (list > 0) list.dp else defaults.list,
        inspector = if (inspector > 0) inspector.dp else defaults.inspector
    ).clamped()
}

actual fun saveDesktopPaneWidths(widths: DesktopPaneWidths) {
    val clamped = widths.clamped()
    DesktopPrefs.writePaneWidths(
        sidebar = clamped.sidebar.value.toInt(),
        list = clamped.list.value.toInt(),
        inspector = clamped.inspector.value.toInt()
    )
}
