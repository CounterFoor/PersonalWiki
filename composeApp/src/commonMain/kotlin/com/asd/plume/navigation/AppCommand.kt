package com.asd.plume.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * 跨平台的「应用级命令」。
 *
 * 移动端的入口是按钮与手势；桌面端还多出**原生菜单栏与快捷键**（Windows 的主菜单、
 * `Ctrl+N` / `Ctrl+S` / `Ctrl+F` / `Alt+←`）。这些入口在 JVM 侧由 AWT 菜单栏触发，
 * 但它们要操作的是共享 UI 里的导航栈、编辑器与搜索框，所以统一收口成一个进程级事件流：
 *
 * ```
 * 桌面菜单 / 快捷键 ──send()──▶ AppCommands ──collect──▶ App（导航）
 *                                                   └──▶ NotesListScreen（聚焦搜索）
 *                                                   └──▶ NoteEditorScreen（保存）
 * ```
 *
 * [MutableSharedFlow] 用 `extraBufferCapacity = 8` + `tryEmit`：菜单点击发生在 UI 线程，
 * 没有收集者时（例如启动瞬间）丢弃比挂起更安全，也不会阻塞 AWT 事件线程。
 */
sealed interface AppCommand {
    /** 返回上一页（桌面：Esc / Alt+←）。 */
    data object Back : AppCommand

    /** 新建笔记（桌面：Ctrl+N）。 */
    data object NewNote : AppCommand

    /** 保存当前笔记（桌面：Ctrl+S）；只有编辑器在线时才会响应。 */
    data object Save : AppCommand

    /** 聚焦搜索框（桌面：Ctrl+F）。 */
    data object Search : AppCommand

    /** 切到笔记 Tab（桌面：Ctrl+1）。 */
    data object OpenNotes : AppCommand

    /** 切到百科 Tab（桌面：Ctrl+2）。 */
    data object OpenWiki : AppCommand

    /** 显示/隐藏右侧信息栏（桌面：Ctrl+I / 视图菜单）。 */
    data object ToggleInspector : AppCommand

    /** 关闭当前标签页（桌面：Ctrl+W）。 */
    data object CloseTab : AppCommand

    /** 桌面端再开一个窗口（Ctrl+Shift+N）；移动端没有接收者。 */
    data object NewWindow : AppCommand

    /** 打开设置（桌面：Ctrl+,）。 */
    data object OpenSettings : AppCommand

    /** 显示 / 隐藏左侧导航栏（桌面：视图菜单）。 */
    data object ToggleSidebar : AppCommand

    /** 打开引用图谱工具页（桌面：知识菜单）。 */
    data object OpenGraph : AppCommand

    /** 打开结构体检工具页（桌面：知识菜单）。 */
    data object OpenLint : AppCommand

    /** 打开 3D 知识网络（桌面：知识菜单）。 */
    data object OpenOrbit : AppCommand

    /** 打开资料库：PDF 预览与 TXT 查看 / 编辑（桌面：知识菜单 / 侧栏）。 */
    data object OpenSources : AppCommand
}

/**
 * 一条命令总线。
 *
 * 移动端只有一条（[AppCommands]）；桌面端**每个窗口一条**：窗口各自有菜单/快捷键，
 * 若共用一条总线，`Ctrl+N` 会在所有窗口同时新建草稿（D33）。
 */
class AppCommandBus {

    private val _commands = MutableSharedFlow<AppCommand>(extraBufferCapacity = 8)

    val commands: SharedFlow<AppCommand> = _commands

    fun send(command: AppCommand) {
        _commands.tryEmit(command)
    }
}

/** 进程级默认总线：移动端与「不需要分窗口」的场景用它。 */
object AppCommands {

    private val bus = AppCommandBus()

    val commands: SharedFlow<AppCommand> = bus.commands

    fun send(command: AppCommand) {
        bus.send(command)
    }
}
