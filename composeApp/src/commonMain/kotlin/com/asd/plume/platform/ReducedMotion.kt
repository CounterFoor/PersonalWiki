package com.asd.plume.platform

import androidx.compose.runtime.Composable

/**
 * 系统层面是否开启了「减少动态效果」。
 *
 * - Android：读系统「动画程度」（`ANIMATOR_DURATION_SCALE`），关闭动画时为 true；
 * - iOS / 桌面 / 鸿蒙：目前没有可靠、无需原生桥接的读取方式，返回 false，
 *   用户可以在设置页的「减少动态效果」里手动打开。
 *
 * 是 `@Composable` 是为了让平台实现能拿到 `LocalContext` 之类的组合内上下文。
 */
@Composable
expect fun systemReducedMotion(): Boolean
