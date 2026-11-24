package com.personalwiki

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.personalwiki.data.createDesktopAppContainer

fun main() = application {
    val container = remember { createDesktopAppContainer() }
    Window(
        onCloseRequest = ::exitApplication,
        title = "PersonalWiki",
        state = rememberWindowState(size = DpSize(480.dp, 820.dp))
    ) {
        App(container)
    }
}
