package com.personalwiki

import com.personalwiki.navigation.BackDispatcher
import kotlin.experimental.ExperimentalNativeApi

/**
 * 供 ArkTS 页面栈调用的返回入口。
 *
 * 鸿蒙的侧滑返回由 ArkUI 页面栈处理：页面 `onBackPressed()` 返回 true 表示「这次返回我来处理」。
 * 如果 Compose 里还有可回退的页面（例如笔记编辑页），这里返回 1 让宿主不要结束页面；
 * 已经到根页面时返回 0，交还给宿主（退出到桌面）。
 *
 * 在 `napi_init.cpp` 里被包一层 napi 函数 `handleBack` 暴露给 ArkTS。
 */
@OptIn(ExperimentalNativeApi::class)
@CName("pwHandleBack")
fun pwHandleBack(): Int = if (BackDispatcher.handle()) 1 else 0
