package com.gylles.keeper.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Amber = Color(0xFFF5BA14)

private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5900),
    onPrimary = Color.White,
    primaryContainer = Amber,
    onPrimaryContainer = Color(0xFF261A00),
    background = Color(0xFFFFF8EE),
    surface = Color(0xFFFFF8EE),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F1B13),
    onSurfaceVariant = Color(0xFF4D4639),
    outlineVariant = Color(0xFFD0C5B4),
)

private val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF402D00),
    primaryContainer = Color(0xFF5C4200),
    onPrimaryContainer = Color(0xFFFFDEA0),
    background = Color(0xFF16130C),
    surface = Color(0xFF16130C),
    surfaceContainerHigh = Color(0xFF2A2619),
    onSurface = Color(0xFFEAE1D4),
    onSurfaceVariant = Color(0xFFD0C5B4),
    outlineVariant = Color(0xFF4D4639),
)

@Composable
fun KeeperTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
