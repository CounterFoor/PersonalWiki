package com.asd.plume.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect

/**
 * 鸿蒙：状态栏 / 底部手势条那条带子的底色由 Compose 根背景决定，
 * 但系统栏的底色与图标明暗要交给宿主设置，否则深色主题下会出现「白条 / 深底深图标」。
 *
 * 这里把当前主题通过 [invokeSystemBarSink] 递给 C++ → ArkTS，由 ArkTS 调
 * `window.setWindowSystemBarProperties` 一次性把底色与图标颜色都对齐到主题。
 */
@Composable
actual fun SystemBarsEffect(darkTheme: Boolean) {
    SideEffect { invokeSystemBarSink(darkTheme) }
}
