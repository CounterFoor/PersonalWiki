package com.personalwiki.ui.components

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.personalwiki.navigation.Screen
import com.personalwiki.navigation.tab

/** 三个 tab 的底部导航；嵌套页面按所属 tab 高亮。 */
@Composable
fun AppBottomBar(
    selected: Screen,
    onSelect: (Screen) -> Unit
) {
    val currentTab = selected.tab()
    NavigationBar {
        NavigationBarItem(
            selected = currentTab == Screen.Notes,
            onClick = { onSelect(Screen.Notes) },
            icon = { Text("▤") },
            label = { Text("笔记") }
        )
        NavigationBarItem(
            selected = currentTab == Screen.Wiki,
            onClick = { onSelect(Screen.Wiki) },
            icon = { Text("◈") },
            label = { Text("百科") }
        )
        NavigationBarItem(
            selected = currentTab == Screen.Settings,
            onClick = { onSelect(Screen.Settings) },
            icon = { Text("⚙") },
            label = { Text("设置") }
        )
    }
}
