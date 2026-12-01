@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.asd.plume.platform

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.invoke
import kotlin.experimental.ExperimentalNativeApi

/**
 * Kotlin ⇄ ArkTS 的「函数指针注册表」。
 *
 * 为什么不用 dlsym：napi 模块（libentry.so）是运行时 dlopen 进来的，符号默认不进全局作用域，
 * 在 libkn.so 里 `dlsym(RTLD_DEFAULT, "pwInvokeShare")` 拿不到 → 之前「点分享没反应」「深色主题状态栏不变」。
 *
 * 现在反过来：C++ 在 Init 时把自己的三个 C 函数指针交给 Kotlin（本文件的 [pwRegisterBridge]），
 * Kotlin 直接调用这些指针，跨线程问题由 C++ 侧的 threadsafe function 处理。
 */
@OptIn(ExperimentalForeignApi::class)
private var shareSink: CPointer<CFunction<(CPointer<ByteVar>?, CPointer<ByteVar>?) -> Unit>>? = null

@OptIn(ExperimentalForeignApi::class)
private var signInSink: CPointer<CFunction<() -> Unit>>? = null

@OptIn(ExperimentalForeignApi::class)
private var systemBarSink: CPointer<CFunction<(Int) -> Unit>>? = null

@OptIn(ExperimentalForeignApi::class)
private var imagePickSink: CPointer<CFunction<() -> Unit>>? = null

/** 由 C++ 的 napi Init 调用一次。 */
@OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class)
@CName("pwRegisterBridge")
fun pwRegisterBridge(
    share: CPointer<CFunction<(CPointer<ByteVar>?, CPointer<ByteVar>?) -> Unit>>?,
    signIn: CPointer<CFunction<() -> Unit>>?,
    systemBar: CPointer<CFunction<(Int) -> Unit>>?,
    imagePick: CPointer<CFunction<() -> Unit>>?
) {
    shareSink = share
    signInSink = signIn
    systemBarSink = systemBar
    imagePickSink = imagePick
}

@OptIn(ExperimentalForeignApi::class)
internal fun invokeShareSink(title: CPointer<ByteVar>?, text: CPointer<ByteVar>?): Boolean {
    val sink = shareSink ?: return false
    sink.invoke(title, text)
    return true
}

@OptIn(ExperimentalForeignApi::class)
internal fun invokeSignInSink(): Boolean {
    val sink = signInSink ?: return false
    sink.invoke()
    return true
}

@OptIn(ExperimentalForeignApi::class)
internal fun invokeSystemBarSink(dark: Boolean): Boolean {
    val sink = systemBarSink ?: return false
    sink.invoke(if (dark) 1 else 0)
    return true
}

@OptIn(ExperimentalForeignApi::class)
internal fun invokeImagePickSink(): Boolean {
    val sink = imagePickSink ?: return false
    sink.invoke()
    return true
}
