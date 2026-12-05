package io.syskil.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    primary = Color(0xFF4FD1C5),
    onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF12433E),
    onPrimaryContainer = Color(0xFFB9F2EC),
    secondary = Color(0xFF9CC7C1),
    tertiary = Color(0xFFF87171),
    error = Color(0xFFF87171),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF111A2B),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1B2639),
    onSurfaceVariant = Color(0xFF9DA9BA),
    outline = Color(0xFF2B3A52),
    outlineVariant = Color(0xFF223049),
)

private val Light = lightColorScheme(
    primary = Color(0xFF0E7C72),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9F2EC),
    onPrimaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFFC0392B),
    background = Color(0xFFF6F8FA),
    surface = Color.White,
    surfaceVariant = Color(0xFFEDF1F5),
    onSurfaceVariant = Color(0xFF4A5568),
    outline = Color(0xFFCBD5E1),
)

@Composable
fun SyskilTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content,
    )
}
