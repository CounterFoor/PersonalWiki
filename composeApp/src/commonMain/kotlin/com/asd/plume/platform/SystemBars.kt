package com.asd.plume.platform

import androidx.compose.runtime.Composable

/**
 * 让系统栏（状态栏 / 导航栏）的图标颜色跟随应用主题。
 *
 * 背景色由窗口自身保持透明，实际颜色来自 Compose 根节点的 [androidx.compose.foundation.background]，
 * 这样无论浅色还是深色主题，状态栏与底部手势条那条带子都和页面底色完全一致。
 *
 * 只有 Android 需要主动告诉系统「用浅色还是深色图标」；其余平台由宿主处理（鸿蒙在 ArkTS 侧设置），
 * 因此这里是一个空实现。
 */
@Composable
expect fun SystemBarsEffect(darkTheme: Boolean)
