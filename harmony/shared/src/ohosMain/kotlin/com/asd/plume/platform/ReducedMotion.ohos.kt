package com.asd.plume.platform

import androidx.compose.runtime.Composable

/** 鸿蒙的系统动画开关需要 ArkTS 桥接，尚未接入；先用设置页里的手动开关。 */
@Composable
actual fun systemReducedMotion(): Boolean = false
