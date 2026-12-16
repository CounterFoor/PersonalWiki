package com.asd.plume.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 品牌五色：取自应用图标（`docs/branding/app-icon.png`），
 * 数值与 `.tools/make-icon.js` 顶部的 `C` 调色板一一对应。
 *
 * v3「暖纸墨韵」把品牌五色从「整屏铺底」收回到「品牌时刻」——图标、头图、主按钮与链接；
 * 界面底色与容器改用暖中性纸色（见 [LightColors]/[DarkColors]），
 * 让靛蓝在暖纸上只作点睛，而不再把整屏染成冷蓝。
 */
object Brand {
    /** 纸飞机暗面（planeDark）：头图起点、按下态。 */
    val IndigoDeep = Color(0xFF2B309E)

    /** 纸飞机主面（planeMain）：主色。 */
    val Indigo = Color(0xFF434CD6)

    /** 纸飞机亮面（planeLight）：高亮与深色主题主色。 */
    val Periwinkle = Color(0xFF7C89FF)

    /** 图标底纸顶部（bgTop）：浅色主题的高层容器。 */
    val PaperTop = Color(0xFFE9F0FF)

    /** 图标底纸底部（bgBottom）：浅色主题的最高层容器。 */
    val PaperBottom = Color(0xFFCEE0FF)
}

/**
 * 品牌色与语义色的主题级取值。
 *
 * 品牌五色不随主题变化（图标本身没有浅深两版），所以头图、品牌卡这类「品牌时刻」
 * 直接用固定色；只有 [warn] 一组跟随主题换档。
 */
@Immutable
data class PlumePalette(
    val brandDeep: Color = Brand.IndigoDeep,
    val brand: Color = Brand.Indigo,
    val brandSoft: Color = Brand.Periwinkle,
    val paperTop: Color = Brand.PaperTop,
    val paperBottom: Color = Brand.PaperBottom,
    val warn: Color,
    val warnContainer: Color,
    val onWarnContainer: Color
)

private val LightPalette = PlumePalette(
    warn = Color(0xFFB4611E),
    warnContainer = Color(0xFFFFE6CF),
    onWarnContainer = Color(0xFF4A2400)
)

private val DarkPalette = PlumePalette(
    warn = Color(0xFFF3B27A),
    warnContainer = Color(0xFF5A3714),
    onWarnContainer = Color(0xFFFFDCBF)
)

/** 品牌/语义色入口：[PlumeTheme] 会按主题提供对应实例。 */
val LocalPlumePalette = staticCompositionLocalOf { LightPalette }

/**
 * 浅色「暖纸墨韵」：米灰画布 + 暖白纸面 + 墨色字，靛蓝只留给交互。
 *
 * - 画布 `#F3F1EC`（暖石色）托起 `#FFFEFB` 的纸面；层级靠明度差 + 发丝线 + 暖调投影；
 * - 正文墨色 `#1E1C18`，次级文字 `#6E675B`，发丝线 `#E5E0D6`，全是偏黄的低饱和中性色；
 * - secondary / tertiary 容器是暖沙与浅橄榄，给标签与页面类型一点温度，不再抢靛蓝的戏。
 */
private val LightColors = lightColorScheme(
    primary = Brand.Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E7F8),
    onPrimaryContainer = Color(0xFF1E2377),
    secondary = Color(0xFF6A6252),
    onSecondary = Color(0xFFFFFDF8),
    secondaryContainer = Color(0xFFF1ECE2),
    onSecondaryContainer = Color(0xFF544B3B),
    tertiary = Color(0xFF5E6E3F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE8EDDA),
    onTertiaryContainer = Color(0xFF37441F),
    background = Color(0xFFEFEAE1),
    onBackground = Color(0xFF1D1B17),
    surface = Color(0xFFFFFEFB),
    onSurface = Color(0xFF1D1B17),
    surfaceVariant = Color(0xFFEDE7DB),
    onSurfaceVariant = Color(0xFF6B6457),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F3EB),
    surfaceContainer = Color(0xFFF2EEE6),
    surfaceContainerHigh = Color(0xFFEAE4D8),
    surfaceContainerHighest = Color(0xFFE3DCD0),
    outline = Color(0xFFA39B8B),
    outlineVariant = Color(0xFFE3DCCF),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

/**
 * 深色「暖炭」：炭黑底 + 暖纸字 + 长春花高亮。
 *
 * 底色不是带蓝味的深空蓝，而是带一点暖棕的炭黑；容器层级仍是同一暖色相的明度阶梯，
 * 与浅色的暖纸一脉相承，切主题不跳戏。
 */
private val DarkColors = darkColorScheme(
    primary = Color(0xFF9AA3FF),
    onPrimary = Color(0xFF12184F),
    primaryContainer = Color(0xFF2A2F8C),
    onPrimaryContainer = Color(0xFFE1E3FF),
    secondary = Color(0xFFC9BFA9),
    onSecondary = Color(0xFF2C2618),
    secondaryContainer = Color(0xFF2D2A24),
    onSecondaryContainer = Color(0xFFE9E1D2),
    tertiary = Color(0xFFB5C48C),
    onTertiary = Color(0xFF26320C),
    tertiaryContainer = Color(0xFF38441F),
    onTertiaryContainer = Color(0xFFE3EBCB),
    background = Color(0xFF121110),
    onBackground = Color(0xFFEEE9DF),
    surface = Color(0xFF1D1B18),
    onSurface = Color(0xFFEEE9DF),
    surfaceVariant = Color(0xFF26231E),
    onSurfaceVariant = Color(0xFFA9A193),
    surfaceContainerLowest = Color(0xFF0E0D0C),
    surfaceContainerLow = Color(0xFF161513),
    surfaceContainer = Color(0xFF211F1B),
    surfaceContainerHigh = Color(0xFF282520),
    surfaceContainerHighest = Color(0xFF322E27),
    outline = Color(0xFF7E776A),
    outlineVariant = Color(0xFF38342D),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

/**
 * 字号阶梯：移动端标题偏大、正文 14sp、标签 11~13sp。
 * 只覆盖实际用到的槽位，其余沿用 M3 默认值。
 *
 * 阅读行高刻意放宽一档（bodyLarge 24sp / bodyMedium 22sp）：桌面长时间读正文时，
 * 行距紧会让整页显得「糊」；这一档也顺带让手机上两行摘要更松弛。
 */
private val AppTypography = Typography().let { base ->
    Typography(
        displaySmall = TextStyle(
            fontSize = 32.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp
        ),
        headlineLarge = base.headlineLarge.copy(
            fontSize = 30.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp
        ),
        headlineMedium = base.headlineMedium.copy(
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.SemiBold
        ),
        headlineSmall = base.headlineSmall.copy(
            fontSize = 21.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleLarge = base.titleLarge.copy(
            fontSize = 19.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleMedium = base.titleMedium.copy(
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleSmall = base.titleSmall.copy(
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium
        ),
        bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 25.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 22.sp),
        bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 19.sp),
        labelLarge = base.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
        labelMedium = base.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium)
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(Radius.sm),
    medium = RoundedCornerShape(Radius.md),
    large = RoundedCornerShape(Radius.card),
    extraLarge = RoundedCornerShape(Radius.hero)
)

@Composable
fun PlumeTheme(
    darkTheme: Boolean = false,
    /** 减少动态效果：随主题一起下发，见 [LocalReducedMotion]。 */
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalPlumePalette provides if (darkTheme) DarkPalette else LightPalette,
        LocalReducedMotion provides reducedMotion
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes
        ) {
            // MaterialTheme 本身不设置 LocalContentColor：不包一层 Surface 的话，
            // 深色主题下所有「没显式写 color」的文字都会落回黑色，直接看不见。
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                content = content
            )
        }
    }
}
