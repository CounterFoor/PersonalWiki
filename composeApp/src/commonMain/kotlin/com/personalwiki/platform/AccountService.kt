package com.personalwiki.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 账号身份（目前只用到 id 与昵称，头像等字段按需扩展）。 */
data class AccountUser(val id: String, val nickname: String)

sealed interface AccountState {
    /** 当前平台未接入账号服务（Android / iOS / Desktop 目前如此）。 */
    data object Unavailable : AccountState
    data object SignedOut : AccountState
    data object SigningIn : AccountState
    data class SignedIn(val user: AccountUser) : AccountState
    data class Failed(val message: String) : AccountState
}

/**
 * 账号服务。鸿蒙端接华为账号（Account Kit），其他平台暂未接入，
 * 因此特意把「不可用」做成独立状态，而不是假装已登录。
 */
interface AccountService {
    val state: StateFlow<AccountState>

    fun signIn()

    fun signOut()
}

/** 没有接入账号体系的平台用这个实现：UI 会显示「当前平台未接入账号」。 */
class UnavailableAccountService : AccountService {
    override val state: StateFlow<AccountState> = MutableStateFlow(AccountState.Unavailable)

    override fun signIn() = Unit

    override fun signOut() = Unit
}
