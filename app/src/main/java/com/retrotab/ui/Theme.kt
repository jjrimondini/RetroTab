package com.retrotab.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colors = darkColorScheme(
    primary = Color(0xFFB9A8FF),
    onPrimary = Color(0xFF22154F),
    primaryContainer = Color(0xFF3D2C8D),
    onPrimaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFFE85D75),
    background = Color(0xFF121318),
    surface = Color(0xFF121318),
    surfaceContainer = Color(0xFF1C1D24),
    surfaceContainerHigh = Color(0xFF25262E),
)

@Composable
fun RetroTabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
