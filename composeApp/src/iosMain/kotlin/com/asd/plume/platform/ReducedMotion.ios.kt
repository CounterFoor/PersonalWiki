package com.asd.plume.platform

import androidx.compose.runtime.Composable

/** iOS 的 `UIAccessibilityIsReduceMotionEnabled` 尚未接入；先用设置页里的手动开关。 */
@Composable
actual fun systemReducedMotion(): Boolean = false
