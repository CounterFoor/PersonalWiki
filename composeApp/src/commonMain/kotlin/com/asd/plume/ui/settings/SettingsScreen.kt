package com.asd.plume.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.asd.plume.cloud.CloudSyncService
import com.asd.plume.navigation.Screen
import com.asd.plume.platform.AccountService
import com.asd.plume.platform.AccountState
import com.asd.plume.settings.AppSettings
import com.asd.plume.i18n.AppLanguage
import com.asd.plume.settings.MotionPreference
import com.asd.plume.settings.ThemeMode
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppBottomBar
import com.asd.plume.ui.components.AppCard
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.BrandSurface
import com.asd.plume.ui.components.Hairline
import com.asd.plume.ui.components.InfoRow
import com.asd.plume.ui.components.TagPill
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.theme.LocalReducedMotion
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing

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
    cloudSync: CloudSyncService,
    onSelectTab: (Screen) -> Unit
) {
    val themeMode by settings.themeMode.collectAsState()
    val motionPreference by settings.motion.collectAsState()
    val languageMode by settings.language.collectAsState()
    val accountState by accountService.state.collectAsState()
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = {
                    Text(
                        text = I18n.t("设置", "Settings"),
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
                title = I18n.t("外观", "Appearance"),
                icon = AppIconKind.Sparkle
            ) {
                Text(
                    text = I18n.t("主题", "Theme"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                SlidingSegmented(
                    options = ThemeMode.entries.map { it.label() },
                    selectedIndex = ThemeMode.entries.indexOf(themeMode).coerceAtLeast(0),
                    onSelect = { settings.setThemeMode(ThemeMode.entries[it]) }
                )
                Text(
                    text = I18n.t("深色模式跟随系统时，会随系统外观自动切换。", "In Follow System mode the theme follows your system appearance."),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                Hairline()
                Text(
                    text = I18n.t("减少动态效果", "Reduce Motion"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                SlidingSegmented(
                    options = MotionPreference.entries.map { it.label() },
                    selectedIndex = MotionPreference.entries.indexOf(motionPreference).coerceAtLeast(0),
                    onSelect = { settings.setMotion(MotionPreference.entries[it]) }
                )
                Text(
                    text = I18n.t("开启后，页面直接切换、头图静止、卡片按下不再缩放；颜色渐变保留。", "Pages switch instantly, the header stays still, and card presses no longer scale; color transitions remain."),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                Hairline()
                Text(
                    text = I18n.t("界面语言", "Language"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                SlidingSegmented(
                    options = listOf(I18n.t("跟随系统", "System"), "中文", "English"),
                    selectedIndex = when (languageMode) { AppLanguage.System -> 0; AppLanguage.Chinese -> 1; AppLanguage.English -> 2 },
                    onSelect = { settings.setLanguage(when (it) { 0 -> AppLanguage.System; 1 -> AppLanguage.Chinese; else -> AppLanguage.English }) }
                )
                Text(
                    text = I18n.t("跟随系统时按系统语言显示中文或英文。", "Follows the system language; switches between Chinese and English."),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            SettingsGroup(title = I18n.t("账号", "Account"), icon = AppIconKind.Account) {
                AccountRow(state = accountState, onSignIn = accountService::signIn, onSignOut = accountService::signOut)
                Hairline()
                Text(
                    text = when (accountState) {
                        is AccountState.Unavailable -> I18n.t("当前平台还没有接入账号服务；鸿蒙版会调用系统账号面板。", "No account service on this platform yet; the HarmonyOS build uses the system account sheet.")
                        is AccountState.SignedIn -> I18n.t("已登录，笔记与百科仍只保存在本机。", "Signed in. Notes and Wiki still stay on this device only.")
                        is AccountState.Failed -> I18n.t("登录未完成，可以稍后重试。", "Sign-in was not completed. Try again later.")
                        else -> I18n.t("登录后可以在系统账号里识别身份，数据不会上传。", "Signing in identifies you in the system account; no data is uploaded.")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            SettingsGroup(title = I18n.t("云同步", "Cloud Sync"), icon = AppIconKind.Share) {
                CloudSyncPanel(cloud = cloudSync)
            }

            SettingsGroup(title = I18n.t("存储", "Storage"), icon = AppIconKind.Source) {
                InfoRow(label = I18n.t("笔记与百科", "Notes & Wiki"), value = I18n.t("保存在本机", "Stored locally"))
                Hairline()
                Text(
                    text = I18n.t("数据只存储在这台设备上，卸载应用会一并删除。", "Data stays on this device and is removed when the app is uninstalled."),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.padding(bottom = Spacing.listBottom))
        }
    }
}

/** 品牌卡：与头图同一块靛蓝底板，白色纸飞机 + 名称。 */
@Composable
private fun BrandCard() {
    BrandSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.card)
    ) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(kind = AppIconKind.Plume, size = 22.dp, tint = Color.White)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = I18n.t("羽记", "Plume"),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Text(
                    text = I18n.t("本地优先的个人知识库", "Local-first personal knowledge base"),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.84f)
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
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                content()
            }
        }
    }
}

/**
 * 滑块式分段控件：一枚主色滑块在 N 段之间滑动，文字颜色随之渐变。
 *
 * 比「每段各自变色」更能让人看出这是同一个控件的 N 个取值。
 * 主题与「减少动态效果」共用这一个组件。
 */
@Composable
private fun SlidingSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    // 减少动态效果时滑块直接落位，不做弹簧滑动
    val reducedMotion = LocalReducedMotion.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(scheme.surfaceContainerHigh)
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val thumbX by animateDpAsState(
            targetValue = segmentWidth * selectedIndex.coerceIn(0, options.lastIndex),
            animationSpec = if (reducedMotion) {
                snap()
            } else {
                spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            },
            label = "segmentThumb"
        )
        Box(
            modifier = Modifier
                .offset(x = thumbX)
                .width(segmentWidth)
                .height(SegmentHeight)
                .clip(CircleShape)
                .background(scheme.primary)
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, label ->
                val active = index == selectedIndex
                val content by animateColorAsState(
                    targetValue = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                    animationSpec = tween(Motion.Standard, easing = Motion.Ease),
                    label = "segmentContent"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(SegmentHeight)
                        .clip(CircleShape)
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = content,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** 分段控件每一段的高度：36dp，整行点击区为 36×(宽/N)。 */
private val SegmentHeight = 36.dp

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.System -> I18n.t("跟随系统", "System")
    ThemeMode.Light -> I18n.t("浅色", "Light")
    ThemeMode.Dark -> I18n.t("深色", "Dark")
}

private fun MotionPreference.label(): String = when (this) {
    MotionPreference.System -> I18n.t("跟随系统", "System")
    MotionPreference.On -> I18n.t("开启", "On")
    MotionPreference.Off -> I18n.t("关闭", "Off")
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
                    is AccountState.Unavailable -> I18n.t("未接入", "Not connected")
                    is AccountState.SignedOut -> I18n.t("未登录", "Signed out")
                    is AccountState.SigningIn -> I18n.t("登录中…", "Signing in…")
                    is AccountState.SignedIn -> state.user.nickname.ifBlank { I18n.t("已登录", "Signed in") }
                    is AccountState.Failed -> I18n.t("登录失败", "Sign-in failed")
                },
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (state is AccountState.Unavailable) I18n.t("其他平台暂未接入", "Not available here yet") else I18n.t("华为账号", "Huawei ID"),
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
                    text = if (signedIn) I18n.t("退出", "Sign out") else I18n.t("登录", "Sign in"),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}
