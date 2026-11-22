package com.personalwiki.ui.components

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.personalwiki.navigation.Screen

/** 两个 tab 的底部导航；当前选择由 [selected] 决定。 */
@Composable
fun AppBottomBar(
    selected: Screen,
    onSelect: (Screen) -> Unit
) {
    NavigationBar {
        NavigationBarItem(
            selected = selected == Screen.Notes,
            onClick = { onSelect(Screen.Notes) },
            icon = { Text("▤") },
            label = { Text("笔记") }
        )
        NavigationBarItem(
            selected = selected == Screen.Settings,
            onClick = { onSelect(Screen.Settings) },
            icon = { Text("⚙") },
            label = { Text("设置") }
        )
    }
}
