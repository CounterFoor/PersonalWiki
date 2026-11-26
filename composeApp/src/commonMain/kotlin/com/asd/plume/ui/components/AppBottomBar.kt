package com.asd.plume.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.asd.plume.navigation.Screen
import com.asd.plume.navigation.tab
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.Spacing

/**
 * 底部导航：自绘「胶囊 + 图标 + 文字」。
 *
 * 不用 M3 的 NavigationBar，因为它会强制 80dp 高度并给未选中项留大量留白，
 * 三个 tab 的移动端更紧凑好看；选中态用主色容器做背景，宽度随选中动画过渡。
 */
@Composable
fun AppBottomBar(
    selected: Screen,
    onSelect: (Screen) -> Unit
) {
    val currentTab = selected.tab()
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 避开系统手势条：底色仍然铺满，只有内容上移，避免文字被裁掉
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomBarItem(
                selected = currentTab == Screen.Notes,
                icon = AppIconKind.Notes,
                label = "笔记",
                onClick = { onSelect(Screen.Notes) }
            )
            BottomBarItem(
                selected = currentTab == Screen.Wiki,
                icon = AppIconKind.Wiki,
                label = "百科",
                onClick = { onSelect(Screen.Wiki) }
            )
            BottomBarItem(
                selected = currentTab == Screen.Settings,
                icon = AppIconKind.Settings,
                label = "设置",
                onClick = { onSelect(Screen.Settings) }
            )
        }
    }
}

@Composable
private fun BottomBarItem(
    selected: Boolean,
    icon: AppIconKind,
    label: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else Color.Transparent,
        label = "bottomBarContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        label = "bottomBarContent"
    )
    val horizontal by animateDpAsState(
        targetValue = if (selected) 18.dp else 14.dp,
        label = "bottomBarWidth"
    )

    Column(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xs, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(container)
                .padding(horizontal = horizontal, vertical = 7.dp)
                .height(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppIcon(kind = icon, size = IconSize.sm, tint = content)
            if (selected) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = content
                )
            }
        }
        if (!selected) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}
