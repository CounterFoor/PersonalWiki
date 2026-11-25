@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.personalwiki.platform

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.cstr
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.experimental.ExperimentalNativeApi
import platform.posix.RTLD_LAZY
import platform.posix.dlopen
import platform.posix.dlsym

/**
 * 通过 `dlsym` 找到 napi 包装层里的桥函数。
 *
 * 为什么不直接写 `external fun`：Kotlin/Native 要求外部函数带 `@SymbolName`
 * 之类的内部注解，而这里的目标符号就在同一个 .so 里，用 dlsym 更稳妥，也不需要 cinterop。
 */
@OptIn(ExperimentalForeignApi::class)
private fun bridgeSymbol(name: String): COpaquePointer? {
    val handle = dlopen(null, RTLD_LAZY) ?: return null
    return dlsym(handle, name)
}

@OptIn(ExperimentalForeignApi::class)
private val shareBridge: CPointer<CFunction<(CPointer<ByteVar>?, CPointer<ByteVar>?) -> Int>>?
    by lazy {
        bridgeSymbol("pwInvokeShare")
            ?.reinterpret<CFunction<(CPointer<ByteVar>?, CPointer<ByteVar>?) -> Int>>()
    }

@OptIn(ExperimentalForeignApi::class)
private val signInBridge: CPointer<CFunction<() -> Int>>?
    by lazy { bridgeSymbol("pwInvokeSignIn")?.reinterpret<CFunction<() -> Int>>() }

/**
 * 鸿蒙分享：把文本交给 ArkTS 侧的 Share Kit 面板。
 *
 * Kotlin 只负责把标题与正文递出去；面板由系统的 `systemShare` 渲染，
 * 分享目标（备忘录、微信、邮件…）完全由系统决定。
 */
class OhosShareService : ShareService {
    @OptIn(ExperimentalForeignApi::class)
    override fun share(title: String, text: String) {
        val bridge = shareBridge ?: return
        memScoped {
            bridge(title.cstr.getPointer(memScope), text.cstr.getPointer(memScope))
        }
    }
}

/**
 * 鸿蒙账号：调用系统「华为账号」登录面板。
 *
 * 结果通过 [pwOnAccountResult] 回传（ArkTS → C++ → Kotlin）。
 * 未在 AGC 配置 client_id / 签名指纹时，面板会报错，UI 显示「登录失败」。
 */
class OhosAccountService : AccountService {

    private val mutableState = MutableStateFlow<AccountState>(AccountState.SignedOut)

    override val state: StateFlow<AccountState> = mutableState.asStateFlow()

    override fun signIn() {
        mutableState.value = AccountState.SigningIn
        val started = signInBridge?.invoke() ?: 0
        if (started == 0) {
            mutableState.value = AccountState.Failed("当前环境没有系统账号面板")
        }
    }

    override fun signOut() {
        mutableState.value = AccountState.SignedOut
    }

    internal fun onResult(code: Int, id: String, nickname: String, message: String) {
        mutableState.value = when {
            code == 1 && id.isNotBlank() ->
                AccountState.SignedIn(AccountUser(id = id, nickname = nickname.ifBlank { id }))
            else -> AccountState.Failed(message.ifBlank { "登录未完成" })
        }
    }
}

/** 全局只有一个账号服务实例，方便 C 侧回调找到它。 */
internal var ohosAccountService: OhosAccountService? = null

@OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class)
@kotlin.native.CName("pwOnAccountResult")
fun pwOnAccountResult(
    code: Int,
    id: CPointer<ByteVar>?,
    nickname: CPointer<ByteVar>?,
    message: CPointer<ByteVar>?
) {
    ohosAccountService?.onResult(
        code = code,
        id = id?.toKString().orEmpty(),
        nickname = nickname?.toKString().orEmpty(),
        message = message?.toKString().orEmpty()
    )
}
