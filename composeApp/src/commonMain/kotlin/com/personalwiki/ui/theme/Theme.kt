package com.personalwiki.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF3D5A80),
    onPrimary = Color.White,
    secondary = Color(0xFF5C6B73),
    tertiary = Color(0xFF8A6F4E),
    background = Color(0xFFFAF9F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDEAE3)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB8DC),
    onPrimary = Color(0xFF1B2A3D),
    secondary = Color(0xFFB7C4CC),
    tertiary = Color(0xFFD9BE9C),
    background = Color(0xFF14171A),
    surface = Color(0xFF1C2024),
    surfaceVariant = Color(0xFF2A2F34)
)

@Composable
fun PersonalWikiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
