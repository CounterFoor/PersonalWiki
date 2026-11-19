package com.personalwiki

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "PersonalWiki",
        state = rememberWindowState(size = DpSize(480.dp, 820.dp))
    ) {
        App()
    }
}
