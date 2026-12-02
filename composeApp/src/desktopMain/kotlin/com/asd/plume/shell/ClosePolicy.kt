package com.asd.plume.shell

/**
 * 关闭窗口时用户偏好的三态（design D6）。
 *
 * 持久化在 `java.util.prefs` 的 `close.behavior` 键里；未知值一律回落到 [ASK]，
 * 这样即使用户手工改坏了注册表里的偏好，行为也仍然是「问一次」而不是乱退。
 */
enum class CloseBehavior(val prefValue: String) {
    /** 每次关闭都询问（默认值）。 */
    ASK("ask"),

    /** 直接隐藏到系统托盘，进程常驻。 */
    MINIMIZE("minimize"),

    /** 直接退出应用。 */
    QUIT("quit");

    companion object {
        fun fromPref(raw: String?): CloseBehavior =
            entries.firstOrNull { it.prefValue == raw?.trim()?.lowercase() } ?: ASK
    }
}

/** 一次关闭请求最终要做的事。 */
sealed interface CloseAction {
    data object Ask : CloseAction
    data object Minimize : CloseAction
    data object Quit : CloseAction
}

/**
 * 关闭语义决策（design D4 / D6 / D8）。
 *
 * 纯函数：只依赖「用户偏好 + 托盘是否可用」，不碰 AWT、不读写 prefs，
 * 因此可以把这个 3×2 决策表完整钉死在单测里（§9.1 `ClosePolicyTest`）。
 *
 * 注意**优先级**：托盘不可用时忽略一切偏好，直接退出 —— 把窗口藏起来却没有
 * 入口再唤出来，是最坏的体验（D4）。
 */
object ClosePolicy {
    fun decide(behavior: CloseBehavior, trayAvailable: Boolean): CloseAction = when {
        !trayAvailable -> CloseAction.Quit
        behavior == CloseBehavior.MINIMIZE -> CloseAction.Minimize
        behavior == CloseBehavior.QUIT -> CloseAction.Quit
        else -> CloseAction.Ask
    }
}
