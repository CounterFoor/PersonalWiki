package com.personalwiki.navigation

/**
 * 把「系统返回」统一收口到一个进程级入口。
 *
 * Android / iOS 用 Compose 的 [androidx.compose.ui.backhandler.BackHandler] 即可，
 * 但鸿蒙的返回手势由 ArkTS 页面栈接管：如果 Compose 侧不主动消费，宿主会直接结束页面（回到桌面）。
 * 因此鸿蒙入口通过 `nativeApi.handleBack()` → `pwHandleBack()` 调到这里，
 * 由当前组合注册的回调决定「是否已经处理」。
 */
object BackDispatcher {

    private var handler: (() -> Boolean)? = null

    fun register(handler: (() -> Boolean)?) {
        this.handler = handler
    }

    /** 返回 true 表示已消费（不该退出页面/App）。 */
    fun handle(): Boolean = handler?.invoke() ?: false
}
