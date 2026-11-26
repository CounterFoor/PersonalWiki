package com.asd.plume.platform

import androidx.compose.runtime.Composable

/** 桌面：窗口本身就是内容区，没有系统状态栏需要联调。 */
@Composable
actual fun SystemBarsEffect(darkTheme: Boolean) = Unit
