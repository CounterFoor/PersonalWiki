package com.personalwiki.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 「墨与纸」配色：靛蓝为主色、青灰为辅助、暖赭为强调。
 *
 * 与早期版本相比补齐了 M3 的容器色阶（surfaceContainerLow/Normal/High），
 * 这样卡片可以靠色阶拉开层次，而不是靠描边或阴影。
 */
private val BrandIndigo = Color(0xFF4457C7)
private val BrandIndigoDeep = Color(0xFF0B1B6B)
private val BrandIndigoSoft = Color(0xFFE1E5FF)
private val BrandTeal = Color(0xFF2F7C77)
private val BrandTealSoft = Color(0xFFD2F0EC)
private val BrandAmber = Color(0xFFB4611E)
private val BrandAmberSoft = Color(0xFFFFE2CC)

private val LightColors = lightColorScheme(
    primary = BrandIndigo,
    onPrimary = Color.White,
    primaryContainer = BrandIndigoSoft,
    onPrimaryContainer = BrandIndigoDeep,
    secondary = BrandTeal,
    onSecondary = Color.White,
    secondaryContainer = BrandTealSoft,
    onSecondaryContainer = Color(0xFF07322F),
    tertiary = BrandAmber,
    onTertiary = Color.White,
    tertiaryContainer = BrandAmberSoft,
    onTertiaryContainer = Color(0xFF3D1C00),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF1A1C24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1C24),
    surfaceVariant = Color(0xFFE7EAF4),
    onSurfaceVariant = Color(0xFF565C70),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F4FB),
    surfaceContainer = Color(0xFFEDEFF9),
    surfaceContainerHigh = Color(0xFFE7EAF6),
    surfaceContainerHighest = Color(0xFFDFE3F2),
    outline = Color(0xFF9AA1B8),
    outlineVariant = Color(0xFFD6DAEA),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFBAC4FF),
    onPrimary = Color(0xFF13205A),
    primaryContainer = Color(0xFF2C3A8A),
    onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = Color(0xFF8FD3CB),
    onSecondary = Color(0xFF00332F),
    secondaryContainer = Color(0xFF1F4B47),
    onSecondaryContainer = Color(0xFFAAEEE6),
    tertiary = Color(0xFFF3B27A),
    onTertiary = Color(0xFF4A2600),
    tertiaryContainer = Color(0xFF5A3714),
    onTertiaryContainer = Color(0xFFFFDCBF),
    background = Color(0xFF0F1218),
    onBackground = Color(0xFFE5E7F0),
    surface = Color(0xFF161A22),
    onSurface = Color(0xFFE5E7F0),
    surfaceVariant = Color(0xFF3A4050),
    onSurfaceVariant = Color(0xFFB4BACC),
    surfaceContainerLowest = Color(0xFF0B0E13),
    surfaceContainerLow = Color(0xFF1A1F29),
    surfaceContainer = Color(0xFF1E232E),
    surfaceContainerHigh = Color(0xFF262C38),
    surfaceContainerHighest = Color(0xFF303644),
    outline = Color(0xFF6B7488),
    outlineVariant = Color(0xFF333A48),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

/**
 * 字号阶梯：移动端标题偏大、正文 14sp、标签 11~13sp。
 * 只覆盖实际用到的 10 个槽位，其余沿用 M3 默认值。
 */
private val AppTypography = Typography().let { base ->
    Typography(
        displaySmall = TextStyle(
            fontSize = 32.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp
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
        bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 23.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
        bodySmall = base.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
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
fun PersonalWikiTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
