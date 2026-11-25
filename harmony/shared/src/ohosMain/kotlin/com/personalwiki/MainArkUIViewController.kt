package com.personalwiki

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeArkUIViewController
import com.personalwiki.data.createOhosAppContainer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.initMainHandler
import kotlin.experimental.ExperimentalNativeApi
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value

/**
 * 鸿蒙侧的共享 UI 入口。
 *
 * `harmonyApp/entry/src/main/cpp/napi_init.cpp` 通过 `MainArkUIViewController(env)`
 * 拿到一个 ArkUI 控制器，再交给 ArkTS 的 `Compose({ controller })` 渲染。
 * 这里的 `App()` 与 Android / iOS / Desktop 是同一个函数。
 */
@OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class)
@CName("MainArkUIViewController")
fun MainArkUIViewController(env: napi_env): napi_value {
    initMainHandler(env)
    return ComposeArkUIViewController(env) {
        App(remember { createOhosAppContainer() })
    }
}
