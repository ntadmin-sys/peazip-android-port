package com.peazip.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Green = Color(0xFF2E7D32)
private val GreenLight = Color(0xFF81C784)

private val LightColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9),
    onPrimaryContainer = Color(0xFF0B3D0F),
    secondary = Color(0xFF52634F),
    background = Color(0xFFF7FBF3),
    surface = Color(0xFFFDFFF7),
    surfaceVariant = Color(0xFFE2E9DC),
    onSurfaceVariant = Color(0xFF44483F)
)

private val DarkColors = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF00390D),
    primaryContainer = Color(0xFF175323),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Color(0xFFB9CCB4),
    background = Color(0xFF10140F),
    surface = Color(0xFF171B16),
    surfaceVariant = Color(0xFF41493F),
    onSurfaceVariant = Color(0xFFC1C9BB)
)

@Composable
fun PeaZipTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content
    )
}
