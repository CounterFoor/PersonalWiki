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
 * 「羽与纸」配色：整套色板直接取自应用图标（`docs/branding/app-icon.png`），
 * 数值与 `.tools/make-icon.js` 顶部的 `C` 调色板一一对应。
 *
 * 界面里不再出现图标之外的色相：
 * - 主色 = 纸飞机主面的靛蓝；
 * - 容器与底纸 = 图标底色那一档浅蓝；
 * - 高亮 = 纸飞机亮面的长春花（深色主题下它就是主色）。
 *
 * 唯一的例外是「提醒」保留琥珀：体检的 WARN 必须能与错误红一眼分开，
 * 它是状态色而不是品牌色，所以放进 [PlumePalette] 而不是 colorScheme 的 tertiary。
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
 * 浅色：白纸 + 浅蓝底纸 + 靛蓝墨。
 *
 * surface 色阶按图标的底纸渐变（`#E9F0FF → #CEE0FF`）向上收敛，
 * 卡片靠「白面 + 1dp 描边」浮在浅蓝底上，而不是靠阴影。
 */
private val LightColors = lightColorScheme(
    primary = Brand.Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E6FF),
    onPrimaryContainer = Color(0xFF1B1F7A),
    secondary = Color(0xFF5A64DD),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7EAFF),
    onSecondaryContainer = Color(0xFF252B80),
    tertiary = Color(0xFF2563EB),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDE9FF),
    onTertiaryContainer = Color(0xFF0C2C6E),
    // 浅色阶按 docs/branding §五「派生规则」取自图标底纸：底纸 #F4F7FF，#F8FAFF → #DDE5FF 四档容器。
    // 底纸比旧值 #E8ECF7 更亮、更偏靛；卡片（白面 + 描边）与纸面之间的层次靠描边表达，不靠压暗背景。
    background = Color(0xFFF4F7FF),
    onBackground = Color(0xFF141829),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141829),
    surfaceVariant = Color(0xFFE9EEFF),
    onSurfaceVariant = Color(0xFF56607F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFF),
    surfaceContainer = Color(0xFFF1F5FF),
    surfaceContainerHigh = Color(0xFFE9F0FF),
    surfaceContainerHighest = Color(0xFFDDE5FF),
    outline = Color(0xFF98A1BC),
    outlineVariant = Color(0xFFD6DEF6),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

/**
 * 深色：近黑的深靛底 + 长春花高亮。
 *
 * 底色不是中性灰而是带靛味的深空蓝，这样深色下容器层级与浅色一样是「同一色相的明度阶梯」，
 * 切主题时观感连续。
 */
private val DarkColors = darkColorScheme(
    primary = Brand.Periwinkle,
    onPrimary = Color(0xFF141A5C),
    primaryContainer = Brand.IndigoDeep,
    onPrimaryContainer = Color(0xFFE2E6FF),
    secondary = Color(0xFFA7B1FF),
    onSecondary = Color(0xFF1B1F6B),
    secondaryContainer = Color(0xFF30367F),
    onSecondaryContainer = Color(0xFFDDE1FF),
    tertiary = Color(0xFF7DB0FF),
    onTertiary = Color(0xFF082A66),
    tertiaryContainer = Color(0xFF173D80),
    onTertiaryContainer = Color(0xFFD8E7FF),
    // 深色阶按 docs/branding §五：深空蓝 #090C18 起，容器 #0D1120 → #252C52（带靛味，不是中性灰）。
    background = Color(0xFF090C18),
    onBackground = Color(0xFFE6E9F8),
    surface = Color(0xFF0D1120),
    onSurface = Color(0xFFE6E9F8),
    surfaceVariant = Color(0xFF1B2140),
    onSurfaceVariant = Color(0xFFA9B2D3),
    surfaceContainerLowest = Color(0xFF05070E),
    surfaceContainerLow = Color(0xFF0D1120),
    surfaceContainer = Color(0xFF141930),
    surfaceContainerHigh = Color(0xFF1B2140),
    surfaceContainerHighest = Color(0xFF252C52),
    outline = Color(0xFF6C7599),
    outlineVariant = Color(0xFF2A3352),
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
            lineHeight = 38.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp
        ),
        headlineLarge = base.headlineLarge.copy(
            fontSize = 30.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp
        ),
        headlineMedium = base.headlineMedium.copy(
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.SemiBold
        ),
        headlineSmall = base.headlineSmall.copy(
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleLarge = base.titleLarge.copy(
            fontSize = 19.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleMedium = base.titleMedium.copy(
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold
        ),
        titleSmall = base.titleSmall.copy(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium
        ),
        bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 24.sp),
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
