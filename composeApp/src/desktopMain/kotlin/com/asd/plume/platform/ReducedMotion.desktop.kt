package com.asd.plume.platform

import androidx.compose.runtime.Composable

/** 桌面（JVM）没有跨 Windows / macOS / Linux 的统一读取方式；用设置页里的手动开关。 */
@Composable
actual fun systemReducedMotion(): Boolean = false
