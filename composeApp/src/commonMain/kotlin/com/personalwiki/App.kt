package com.personalwiki

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import com.personalwiki.di.AppContainer
import com.personalwiki.di.rememberAppContainer
import com.personalwiki.navigation.Navigator
import com.personalwiki.navigation.Screen
import com.personalwiki.settings.ThemeMode
import com.personalwiki.ui.note.NoteEditorScreen
import com.personalwiki.ui.notes.NotesListScreen
import com.personalwiki.ui.settings.SettingsScreen
import com.personalwiki.ui.theme.PersonalWikiTheme
import com.personalwiki.ui.wiki.WikiGraphScreen
import com.personalwiki.ui.wiki.WikiLintScreen
import com.personalwiki.ui.wiki.WikiListScreen
import com.personalwiki.ui.wiki.WikiPageScreen

/**
 * 共享根 Composable：Android 的 MainActivity、iOS 的 MainViewController、
 * Desktop 的 Window 都只调用这里的 [App]。
 *
 * [container] 可注入，测试里可以换成假仓库。
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(container: AppContainer = rememberAppContainer()) {
    val themeMode by container.settings.themeMode.collectAsState()
    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    PersonalWikiTheme(darkTheme = darkTheme) {
        val navigator = remember { Navigator(Screen.Notes) }

        // 系统返回键/手势：非根页面时出栈，根页面交还系统（Android 上是退出 App）
        BackHandler(enabled = navigator.canGoBack) { navigator.pop() }

        when (val screen = navigator.current) {
            Screen.Notes -> NotesListScreen(
                repository = container.noteRepository,
                onCreateNote = { navigator.push(Screen.NoteEditor(null)) },
                onOpenNote = { navigator.push(Screen.NoteEditor(it)) },
                onSelectTab = { navigator.switchTab(it) }
            )

            Screen.Wiki -> WikiListScreen(
                repository = container.wikiRepository,
                onOpenPage = { navigator.push(Screen.WikiPage(it)) },
                onOpenGraph = { navigator.push(Screen.WikiGraph) },
                onOpenLint = { navigator.push(Screen.WikiLint) },
                onSelectTab = { navigator.switchTab(it) }
            )

            is Screen.WikiPage -> WikiPageScreen(
                repository = container.wikiRepository,
                path = screen.path,
                onBack = { navigator.pop() },
                onOpenPage = { navigator.push(Screen.WikiPage(it)) }
            )

            Screen.WikiGraph -> WikiGraphScreen(
                repository = container.wikiRepository,
                onBack = { navigator.pop() },
                onOpenPage = { navigator.push(Screen.WikiPage(it)) }
            )

            Screen.WikiLint -> WikiLintScreen(
                repository = container.wikiRepository,
                onBack = { navigator.pop() },
                onOpenPage = { navigator.push(Screen.WikiPage(it)) }
            )

            Screen.Settings -> SettingsScreen(
                settings = container.settings,
                onSelectTab = { navigator.switchTab(it) }
            )

            is Screen.NoteEditor -> NoteEditorScreen(
                repository = container.noteRepository,
                noteId = screen.noteId,
                onDone = { navigator.pop() }
            )
        }
    }
}
