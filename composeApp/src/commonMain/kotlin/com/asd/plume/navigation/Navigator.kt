package com.asd.plume.navigation

import androidx.compose.runtime.mutableStateListOf

/** 应用内的页面枚举。tab 级页面是 [Notes]、[Wiki] 与 [Settings]。 */
sealed interface Screen {
    data object Notes : Screen
    data object Wiki : Screen
    data object Settings : Screen

    /**
     * [noteId] 为 null 表示新建。
     *
     * [draft] 非空表示「从 `.md` 文件导入的未保存草稿」（设计 D19）：正文已经读进内存，
     * 编辑器把它当初始内容，保存后才是普通笔记。默认 null，既有调用点无需改动。
     */
    data class NoteEditor(val noteId: String?, val draft: NoteDraft? = null) : Screen

    /** 维基页阅读；[path] 是 wiki 根相对路径。 */
    data class WikiPage(val path: String) : Screen

    data object WikiGraph : Screen
    data object WikiLint : Screen

    /** 知识网络 3D 沉浸式视图；[topicId] 为 null 表示全部网络。 */
    data class WikiOrbit(val topicId: String?) : Screen
}

/** 页面所属的顶层 tab：嵌套页面仍高亮自己的 tab。 */
fun Screen.tab(): Screen = when (this) {
    Screen.Notes, is Screen.NoteEditor -> Screen.Notes
    Screen.Wiki, is Screen.WikiPage, Screen.WikiGraph, Screen.WikiLint, is Screen.WikiOrbit -> Screen.Wiki
    Screen.Settings -> Screen.Settings
}

/**
 * 极简返回栈。选择手写而不是引入 navigation-compose：
 * 页面只有三层，栈行为一目了然，也没有跨平台导航库的版本耦合。
 */
class Navigator(initial: Screen = Screen.Notes) {
    private val backStack = mutableStateListOf(initial)

    /**
     * 最近一次导航的方向，只用来挑转场动画（前进 / 返回 / 切 tab 三种手势各有各的运动方向）。
     * 不是 Compose 状态：它总是在 [backStack] 变化之前写入，转场读取时已是最新值。
     */
    var lastAction: NavAction = NavAction.Switch
        private set

    val current: Screen get() = backStack.last()

    val canGoBack: Boolean get() = backStack.size > 1

    fun push(screen: Screen) {
        lastAction = NavAction.Push
        backStack.add(screen)
    }

    /** 返回上一页；已经在根页面时返回 false（交给系统处理，例如退出 App）。 */
    fun pop(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        lastAction = NavAction.Pop
        return true
    }

    /** 切换 tab：清空栈，只保留目标页面。 */
    fun switchTab(screen: Screen) {
        lastAction = NavAction.Switch
        backStack.clear()
        backStack.add(screen)
    }
}

/** 导航手势：进入下一层、返回上一层、平级切换 tab。 */
enum class NavAction { Push, Pop, Switch }
