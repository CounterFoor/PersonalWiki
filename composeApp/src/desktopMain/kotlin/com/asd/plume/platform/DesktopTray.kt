package com.asd.plume.platform

import java.awt.AWTException
import java.awt.Image
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * 系统托盘原语（design D1–D5）。
 *
 * 只封装 AWT 能做的事：图标加载/缩放、注册、菜单挂载、点击、气泡、移除。
 * 「什么时候显示窗口、关闭怎么处理」属于 [com.asd.plume.shell.TrayController] / `DesktopShell`。
 *
 * 图标来源是 `src/desktopMain/resources/icon.png`（与窗口图标同一份，256px），
 * 运行时按托盘尺寸做双三次缩放——JDK 的 ImageIO 读不了 ICO（D1）。
 */
class DesktopTray internal constructor(private val trayIcon: TrayIcon) {

    /**
     * 左键单击与双击都触发 [action]（D2：Windows 通知区域惯例是单击显示）。
     * 右键由 [setPopupMenu] 挂上的 AWT PopupMenu 接管。
     */
    fun setOnActivate(action: () -> Unit) {
        trayIcon.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(event: MouseEvent) {
                if (event.button == MouseEvent.BUTTON1) action()
            }
        })
    }

    fun setPopupMenu(menu: PopupMenu) {
        trayIcon.popupMenu = menu
    }

    fun setToolTip(text: String) {
        trayIcon.toolTip = text
    }

    fun displayMessage(
        caption: String,
        text: String,
        messageType: TrayIcon.MessageType = TrayIcon.MessageType.INFO
    ) {
        runCatching { trayIcon.displayMessage(caption, text, messageType) }
    }

    fun dispose() {
        runCatching { SystemTray.getSystemTray().remove(trayIcon) }
    }

    companion object {
        private const val ICON_RESOURCE = "/icon.png"
        private const val FALLBACK_ICON_SIZE = 32
        private const val MIN_ICON_SIZE = 16

        fun isSupported(): Boolean = try {
            SystemTray.isSupported()
        } catch (e: Exception) {
            false
        }

        /** 托盘图标的系统建议边长（Windows 16 @100%，高 DPI 会更大）。 */
        fun preferredIconSize(): Int = try {
            val size = SystemTray.getSystemTray()?.trayIconSize
            if (size == null) FALLBACK_ICON_SIZE else maxOf(MIN_ICON_SIZE, minOf(size.width, size.height))
        } catch (e: Exception) {
            FALLBACK_ICON_SIZE
        }

        /**
         * 注册托盘图标；返回 null 表示托盘不可用或图标资源缺失，调用方必须按
         * 「无托盘」降级（D4：关闭即退出），而不是硬隐藏窗口。
         */
        fun install(toolTip: String): DesktopTray? {
            if (!isSupported()) return null
            val image = loadIconImage(preferredIconSize()) ?: return null
            val trayIcon = TrayIcon(image, toolTip).apply { isImageAutoSize = true }
            return try {
                SystemTray.getSystemTray().add(trayIcon)
                DesktopTray(trayIcon)
            } catch (e: AWTException) {
                null
            } catch (e: SecurityException) {
                null
            }
        }

        fun loadIconImage(size: Int = FALLBACK_ICON_SIZE): Image? {
            val stream = DesktopTray::class.java.getResourceAsStream(ICON_RESOURCE)
                ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(ICON_RESOURCE.removePrefix("/"))
                ?: return null
            return stream.use { input -> ImageIO.read(input)?.let { scale(it, size) } }
        }

        private fun scale(source: BufferedImage, size: Int): BufferedImage {
            val side = maxOf(MIN_ICON_SIZE, size)
            val output = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
            val graphics = output.createGraphics()
            try {
                graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC
                )
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                graphics.drawImage(source, 0, 0, side, side, null)
            } finally {
                graphics.dispose()
            }
            return output
        }
    }
}
