package com.personalwiki

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.personalwiki.data.createDesktopAppContainer
import com.personalwiki.navigation.Screen

fun main() = application {
    val container = remember { createDesktopAppContainer() }
    val startScreen = remember { desktopStartScreen() }
    Window(
        onCloseRequest = ::exitApplication,
        title = "PersonalWiki",
        icon = painterResource("icon.png"),
        state = rememberWindowState(size = DpSize(480.dp, 820.dp))
    ) {
        App(container, startScreen)
    }
}

/**
 * 桌面端预览/截图入口：`PERSONALWIKI_START=wiki|graph|lint|settings|page` 可直接打开对应屏幕。
 * 不设置时是正常的笔记列表。
 */
private fun desktopStartScreen(): Screen =
    when (System.getenv("PERSONALWIKI_START")?.trim()?.lowercase()) {
        "wiki" -> Screen.Wiki
        "graph" -> Screen.WikiGraph
        "lint" -> Screen.WikiLint
        "settings" -> Screen.Settings
        "page" -> Screen.WikiPage("overview.md")
        else -> Screen.Notes
    }
