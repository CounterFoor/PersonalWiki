package com.asd.plume

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.asd.plume.data.createIosAppContainer
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController {
    val container = remember { createIosAppContainer() }
    App(container)
}
