package com.asd.plume

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asd.plume.data.createDesktopAppContainer
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.navigation.Screen
import com.asd.plume.platform.DesktopPaths
import java.awt.Desktop
import java.awt.Dimension
import java.io.File
import java.util.prefs.Preferences

/**
 * 桌面端入口（Windows / macOS / Linux 共用一套 JVM 产物）。
 *
 * 相比移动端，桌面端多了三样**平台原生入口**，都通过 [AppCommands] 汇入共享 UI：
 * - 原生菜单栏：文件 / 编辑 / 视图 / 帮助（Windows 用户的第一预期）；
 * - 快捷键：`Ctrl+N` 新建、`Ctrl+S` 保存、`Ctrl+F` 搜索、`Ctrl+1/2` 切 Tab、`Ctrl+,` 设置、`Alt+←`/`Esc` 返回；
 * - 记住窗口尺寸（Windows 上反复调窗口是常态，尺寸写进 `java.util.prefs`，随用户配置漫游）。
 *
 * 数据落位见 [DesktopPaths]：Windows 是 `%APPDATA%\ASD\Plume`，老版本 `~/.plume` 会一次性迁移。
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() = application {
    val container = remember { createDesktopAppContainer() }
    val startScreen = remember { desktopStartScreen() }
    val savedSize = remember { WindowPrefs.loadSize() }
    val windowState = rememberWindowState(size = savedSize)

    Window(
        onCloseRequest = {
            WindowPrefs.saveSize(windowState.size)
            exitApplication()
        },
        title = "羽记 · 本地优先的个人知识库",
        icon = painterResource("icon.png"),
        state = windowState,
        onKeyEvent = { event ->
            if (event.type != KeyEventType.KeyDown) {
                false
            } else {
                // 菜单栏加速键之外再兜一层：焦点在输入框里时（例如 Ctrl+F 之后），
                // AWT 菜单加速键可能被 Compose 的文本框吃掉，这里保证导航键始终可用。
                when {
                    event.key == Key.Escape ||
                        (event.isAltPressed && event.key == Key.DirectionLeft) -> {
                        AppCommands.send(AppCommand.Back)
                        true
                    }

                    event.isCtrlPressed && event.key == Key.One -> {
                        AppCommands.send(AppCommand.OpenNotes)
                        true
                    }

                    event.isCtrlPressed && event.key == Key.Two -> {
                        AppCommands.send(AppCommand.OpenWiki)
                        true
                    }

                    event.isCtrlPressed && event.key == Key.Comma -> {
                        AppCommands.send(AppCommand.OpenSettings)
                        true
                    }

                    else -> false
                }
            }
        }
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(380, 560)
        }

        MenuBar {
            Menu("文件", mnemonic = 'F') {
                Item("新建笔记", shortcut = KeyShortcut(Key.N, ctrl = true)) {
                    AppCommands.send(AppCommand.NewNote)
                }
                Item("保存", shortcut = KeyShortcut(Key.S, ctrl = true)) {
                    AppCommands.send(AppCommand.Save)
                }
                Separator()
                Item("设置", shortcut = KeyShortcut(Key.Comma, ctrl = true)) {
                    AppCommands.send(AppCommand.OpenSettings)
                }
                Item("打开数据目录") { openDataDir() }
                Separator()
                Item("退出") { exitApplication() }
            }
            Menu("编辑", mnemonic = 'E') {
                Item("搜索", shortcut = KeyShortcut(Key.F, ctrl = true)) {
                    AppCommands.send(AppCommand.Search)
                }
                Item("返回到上一页", shortcut = KeyShortcut(Key.DirectionLeft, alt = true)) {
                    AppCommands.send(AppCommand.Back)
                }
            }
            Menu("视图", mnemonic = 'V') {
                Item("笔记", shortcut = KeyShortcut(Key.One, ctrl = true)) {
                    AppCommands.send(AppCommand.OpenNotes)
                }
                Item("百科", shortcut = KeyShortcut(Key.Two, ctrl = true)) {
                    AppCommands.send(AppCommand.OpenWiki)
                }
            }
            Menu("帮助", mnemonic = 'H') {
                Item("数据存放在哪里") { openDataDir() }
            }
        }

        App(container, startScreen)
    }
}

/** 用系统文件管理器打开数据目录；导航失败时静默（不影响主流程）。 */
private fun openDataDir() {
    runCatching {
        val dir = DesktopPaths.dataDir()
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(dir)
        }
    }
}

/**
 * 窗口尺寸记忆：`java.util.prefs` 在 Windows 写注册表（`HKCU\Software\JavaSoft\Prefs`），
 * Android / iOS / 鸿蒙不参与编译，只有桌面端会用到。
 */
private object WindowPrefs {
    private const val KEY_W = "window.width"
    private const val KEY_H = "window.height"
    private val prefs: Preferences by lazy {
        Preferences.userNodeForPackage(WindowPrefs::class.java)
    }

    fun loadSize(): DpSize {
        val w = prefs.getInt(KEY_W, 480)
        val h = prefs.getInt(KEY_H, 820)
        // 屏幕换小或分辨率变化时别把窗口开到屏幕外
        val screen = java.awt.Toolkit.getDefaultToolkit().screenSize
        val safeW = w.coerceIn(380, maxOf(380, screen.width - 80))
        val safeH = h.coerceIn(560, maxOf(560, screen.height - 80))
        return DpSize(safeW.dp, safeH.dp)
    }

    fun saveSize(size: DpSize) {
        prefs.putInt(KEY_W, size.width.value.toInt())
        prefs.putInt(KEY_H, size.height.value.toInt())
    }
}

/**
 * 桌面端预览/截图入口：`PLUME_START=wiki|graph|lint|settings|page|orbit` 可直接打开对应屏幕。
 * 不设置时是正常的笔记列表。
 */
private fun desktopStartScreen(): Screen =
    when (System.getenv("PLUME_START")?.trim()?.lowercase()) {
        "wiki" -> Screen.Wiki
        "graph" -> Screen.WikiGraph
        "lint" -> Screen.WikiLint
        "settings" -> Screen.Settings
        "page" -> Screen.WikiPage("overview.md")
        "orbit" -> Screen.WikiOrbit(null)
        else -> Screen.Notes
    }

/** 供测试/诊断：当前生效的库文件路径。 */
internal fun currentDatabaseFile(): File = DesktopPaths.databaseFile()
