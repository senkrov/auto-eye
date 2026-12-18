package com.senkrov.autoeye.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val AutoEyeColors = darkColorScheme(
    primary = Color(0xFF9FE870),
    onPrimary = Color(0xFF133000),
    background = Color(0xFF10120F),
    onBackground = Color(0xFFE7EDE3),
    surface = Color(0xFF10120F),
    onSurface = Color(0xFFE7EDE3),
    onSurfaceVariant = Color(0xFFB7C2B0)
)

@Composable
fun AutoEyeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AutoEyeColors,
        content = content
    )
}
