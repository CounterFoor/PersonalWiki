package com.asd.plume

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.asd.plume.data.createDesktopAppContainer
import com.asd.plume.navigation.Screen

fun main() = application {
    val container = remember { createDesktopAppContainer() }
    val startScreen = remember { desktopStartScreen() }
    Window(
        onCloseRequest = ::exitApplication,
        title = "羽记",
        icon = painterResource("icon.png"),
        state = rememberWindowState(size = DpSize(480.dp, 820.dp))
    ) {
        App(container, startScreen)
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
