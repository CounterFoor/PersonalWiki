package com.asd.plume.ui.desktop

/** 移动端不进入桌面工作区，宽度偏好没有保存价值。 */
actual fun loadDesktopPaneWidths(): DesktopPaneWidths = DesktopPaneWidths()

actual fun saveDesktopPaneWidths(widths: DesktopPaneWidths) = Unit
