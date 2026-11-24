package com.personalwiki

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.personalwiki.data.createIosAppContainer
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController {
    val container = remember { createIosAppContainer() }
    App(container)
}
