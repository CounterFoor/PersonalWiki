package com.personalwiki.navigation

import androidx.compose.runtime.mutableStateListOf

/** 应用内的页面枚举。tab 级页面只有 [Notes] 与 [Settings]。 */
sealed interface Screen {
    data object Notes : Screen
    data object Settings : Screen

    /** [noteId] 为 null 表示新建。 */
    data class NoteEditor(val noteId: String?) : Screen
}

/**
 * 极简返回栈。选择手写而不是引入 navigation-compose：
 * 页面只有三层，栈行为一目了然，也没有跨平台导航库的版本耦合。
 */
class Navigator(initial: Screen = Screen.Notes) {
    private val backStack = mutableStateListOf(initial)

    val current: Screen get() = backStack.last()

    val canGoBack: Boolean get() = backStack.size > 1

    fun push(screen: Screen) {
        backStack.add(screen)
    }

    /** 返回上一页；已经在根页面时返回 false（交给系统处理，例如退出 App）。 */
    fun pop(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    /** 切换 tab：清空栈，只保留目标页面。 */
    fun switchTab(screen: Screen) {
        backStack.clear()
        backStack.add(screen)
    }
}
