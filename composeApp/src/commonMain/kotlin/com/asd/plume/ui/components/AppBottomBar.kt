package com.asd.plume.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.asd.plume.navigation.Screen
import com.asd.plume.navigation.tab
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.theme.pressScale

/**
 * 底部导航：自绘「胶囊 + 图标 + 文字」。
 *
 * 不用 M3 的 NavigationBar，因为它会强制 80dp 高度并给未选中项留大量留白，
 * 三个 tab 的移动端更紧凑好看；选中态是一枚实心主色胶囊（与图标里「靛蓝压在浅蓝上」
 * 的关系一致），宽度随选中动画过渡。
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
        color = scheme.surface,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        shadowElevation = 8.dp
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
                label = com.asd.plume.i18n.I18n.t("笔记", "Notes"),
                onClick = { onSelect(Screen.Notes) }
            )
            BottomBarItem(
                selected = currentTab == Screen.Wiki,
                icon = AppIconKind.Wiki,
                label = com.asd.plume.i18n.I18n.t("百科", "Wiki"),
                onClick = { onSelect(Screen.Wiki) }
            )
            BottomBarItem(
                selected = currentTab == Screen.Settings,
                icon = AppIconKind.Settings,
                label = com.asd.plume.i18n.I18n.t("设置", "Settings"),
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
        targetValue = if (selected) scheme.primary else Color.Transparent,
        animationSpec = tween(Motion.Standard, easing = Motion.Ease),
        label = "bottomBarContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = tween(Motion.Standard, easing = Motion.Ease),
        label = "bottomBarContent"
    )
    val horizontal by animateDpAsState(
        targetValue = if (selected) 18.dp else 14.dp,
        animationSpec = tween(Motion.Standard, easing = Motion.Ease),
        label = "bottomBarWidth"
    )
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .pressScale(interaction)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = Spacing.xs, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(container)
                .padding(horizontal = horizontal, vertical = 7.dp)
                .height(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(kind = icon, size = IconSize.sm, tint = content)
            // 选中时文字从图标旁「展开」出来，而不是突然出现。
            // 间距写在 Text 的 padding 里：用 spacedBy 的话，收起后仍会留下 6dp 空隙。
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(Motion.Standard, easing = Motion.Decelerate)) +
                    expandHorizontally(tween(Motion.Standard, easing = Motion.Decelerate)),
                exit = fadeOut(tween(Motion.Fast, easing = Motion.Accelerate)) +
                    shrinkHorizontally(tween(Motion.Fast, easing = Motion.Accelerate))
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = content,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
        AnimatedVisibility(
            visible = !selected,
            enter = fadeIn(tween(Motion.Standard, delayMillis = 60)) +
                expandVertically(tween(Motion.Standard)),
            exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Fast))
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}
