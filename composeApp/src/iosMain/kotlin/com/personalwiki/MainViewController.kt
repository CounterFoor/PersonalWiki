package com.personalwiki

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import com.personalwiki.data.createIosNoteRepository
import com.personalwiki.di.DefaultAppContainer
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController {
    val repository = remember { createIosNoteRepository() }
    App(remember { DefaultAppContainer(repository) })
}
