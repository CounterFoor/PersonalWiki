package com.asd.plume.shell

import com.asd.plume.platform.DesktopTray
import java.awt.MenuItem
import java.awt.PopupMenu

/**
 * 托盘策略层（design D3/D5）：菜单项与 [com.asd.plume.ui.AppCommand] 一一对应，
 * 用户从托盘点「新建笔记」和从菜单点「新建笔记」走同一条命令通道。
 *
 * 所有回调都在 AWT EDT 上触发（Compose Desktop 的组合也跑在 EDT 上），
 * 所以这里不需要再切线程；跨线程的请求由 `DesktopShell` 用 `SwingUtilities.invokeLater` 兜住。
 */
class TrayController(
    private val actions: Actions,
    private val tooltip: String = DEFAULT_TOOLTIP
) {

    /** 由 `DesktopShell` 提供；不要在托盘层直接操作窗口。 */
    interface Actions {
        fun showWindow()
        fun newNote()
        fun openWiki()
        fun openDataDir()
        fun quit()
    }

    private var tray: DesktopTray? = null

    /** 托盘是否真的装上；false 时关闭语义必须退化为「退出」（D4）。 */
    val isAvailable: Boolean get() = tray != null

    private var hiddenNoticeShown = false

    /** 返回 false 表示系统不支持/注册失败，调用方按无托盘降级。 */
    fun install(): Boolean {
        if (tray != null) return true
        val installed = DesktopTray.install(tooltip) ?: return false
        installed.setOnActivate { actions.showWindow() }
        installed.setPopupMenu(buildMenu())
        tray = installed
        return true
    }

    fun remove() {
        tray?.dispose()
        tray = null
    }

    /** 第一次隐藏到托盘时提示一次，避免用户以为「窗口没了就是退出了」。 */
    fun notifyHiddenOnce() {
        if (hiddenNoticeShown) return
        hiddenNoticeShown = true
        tray?.displayMessage("羽记", "羽记仍在后台运行：双击托盘图标可重新打开，右键可退出。")
    }

    /** 轻量提示（不弹窗、不抢焦点）：拖入不支持的文件时用气泡说明一次。 */
    fun showHint(message: String) {
        tray?.displayMessage("羽记", message)
    }

    private fun buildMenu(): PopupMenu = PopupMenu().apply {
        add(item("显示主窗口") { actions.showWindow() })
        add(item("新建笔记") { actions.newNote() })
        add(item("打开百科") { actions.openWiki() })
        add(item("打开数据目录") { actions.openDataDir() })
        addSeparator()
        add(item("退出") { actions.quit() })
    }

    private fun item(label: String, onClick: () -> Unit): MenuItem = MenuItem(label).apply {
        addActionListener { onClick() }
    }

    companion object {
        const val DEFAULT_TOOLTIP = "羽记 · 本地优先的个人知识库"
    }
}
