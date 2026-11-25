package com.personalwiki.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalwiki.navigation.Screen
import com.personalwiki.platform.AccountService
import com.personalwiki.platform.AccountState
import com.personalwiki.settings.AppSettings
import com.personalwiki.settings.ThemeMode
import com.personalwiki.ui.components.AppBadge
import com.personalwiki.ui.components.AppBottomBar
import com.personalwiki.ui.components.AppIcon
import com.personalwiki.ui.components.AppIconKind
import com.personalwiki.ui.components.Hairline
import com.personalwiki.ui.components.InfoRow
import com.personalwiki.ui.components.TagPill
import com.personalwiki.ui.theme.Radius
import com.personalwiki.ui.theme.Spacing

/**
 * 设置页：品牌卡 + 外观分段控件 + 存储说明（不展示项目/版本等元信息）。
 *
 * 存储文案已按实际情况更新：三端（Android/iOS/Desktop）走 SQLDelight 落盘，
 * 鸿蒙端因为 SQLDelight 还没有 ohos 产物，仍是内存实现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    accountService: AccountService,
    onSelectTab: (Screen) -> Unit
) {
    val themeMode by settings.themeMode.collectAsState()
    val accountState by accountService.state.collectAsState()
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = {
                    Text(
                        text = "设置",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
            )
        },
        bottomBar = { AppBottomBar(selected = Screen.Settings, onSelect = onSelectTab) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            BrandCard()

            SettingsGroup(
                title = "外观",
                icon = AppIconKind.Sparkle
            ) {
                Text(
                    text = "主题",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                ThemeSegmentedControl(
                    selected = themeMode,
                    onSelect = settings::setThemeMode
                )
                Text(
                    text = "深色模式跟随系统时，会随系统外观自动切换。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            SettingsGroup(title = "账号", icon = AppIconKind.Account) {
                AccountRow(state = accountState, onSignIn = accountService::signIn, onSignOut = accountService::signOut)
                Hairline()
                Text(
                    text = when (accountState) {
                        is AccountState.Unavailable -> "当前平台还没有接入账号服务；鸿蒙版会调用系统账号面板。"
                        is AccountState.SignedIn -> "已登录，笔记与百科仍只保存在本机。"
                        is AccountState.Failed -> "登录未完成，可以稍后重试。"
                        else -> "登录后可以在系统账号里识别身份，数据不会上传。"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            SettingsGroup(title = "存储", icon = AppIconKind.Source) {
                InfoRow(label = "笔记与百科", value = "保存在本机")
                Hairline()
                Text(
                    text = "数据只存储在这台设备上，卸载应用会一并删除。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.padding(bottom = Spacing.listBottom))
        }
    }
}

@Composable
private fun BrandCard() {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.card),
        color = scheme.primaryContainer
    ) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                modifier = Modifier.padding(0.dp)
            ) {
                AppIcon(
                    kind = AppIconKind.Wiki,
                    size = 26.dp,
                    tint = scheme.onPrimary,
                    modifier = Modifier.padding(11.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "PersonalWiki",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onPrimaryContainer
                )
                Text(
                    text = "本地优先的个人知识库",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    icon: AppIconKind,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppIcon(kind = icon, size = 15.dp, tint = scheme.primary)
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurfaceVariant
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(Radius.card),
            color = scheme.surface
        ) {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                content()
            }
        }
    }
}

/** 三段式主题选择：选中项用主色容器填充并带过渡动画。 */
@Composable
private fun ThemeSegmentedControl(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ThemeMode.entries.forEach { mode ->
                val active = mode == selected
                val container by animateColorAsState(
                    targetValue = if (active) scheme.primary else scheme.surfaceContainerHigh,
                    label = "themeSegment"
                )
                val content by animateColorAsState(
                    targetValue = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                    label = "themeSegmentContent"
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable { onSelect(mode) }
                        .padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = container) {
                        Text(
                            text = mode.label(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = content,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.System -> "跟随系统"
    ThemeMode.Light -> "浅色"
    ThemeMode.Dark -> "深色"
}

@Composable
private fun AccountRow(
    state: AccountState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val signedIn = state is AccountState.SignedIn
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = when (state) {
                    is AccountState.Unavailable -> "未接入"
                    is AccountState.SignedOut -> "未登录"
                    is AccountState.SigningIn -> "登录中…"
                    is AccountState.SignedIn -> state.user.nickname.ifBlank { "已登录" }
                    is AccountState.Failed -> "登录失败"
                },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (state is AccountState.Unavailable) "其他平台暂未接入" else "华为账号",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
        if (state !is AccountState.Unavailable) {
            Surface(
                onClick = { if (signedIn) onSignOut() else onSignIn() },
                shape = RoundedCornerShape(50),
                color = if (signedIn) scheme.surfaceContainerHigh else scheme.primary,
                contentColor = if (signedIn) scheme.onSurface else scheme.onPrimary
            ) {
                Text(
                    text = if (signedIn) "退出" else "登录",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}
