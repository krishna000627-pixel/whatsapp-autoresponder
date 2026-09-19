package com.krishna.whatsappautoresponder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary          = Color(0xFF25D366),   // WhatsApp green
    onPrimary        = Color(0xFF003822),
    primaryContainer = Color(0xFF005233),
    secondary        = Color(0xFF00BFA5),
    background       = Color(0xFF0D1117),
    surface          = Color(0xFF161B22),
    onBackground     = Color(0xFFE6EDF3),
    onSurface        = Color(0xFFE6EDF3),
    error            = Color(0xFFFF6B6B)
)

private val LightColors = lightColorScheme(
    primary          = Color(0xFF25D366),
    onPrimary        = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB7F0CE),
    secondary        = Color(0xFF00897B),
    background       = Color(0xFFF5F5F5),
    surface          = Color(0xFFFFFFFF),
    onBackground     = Color(0xFF1A1A1A),
    onSurface        = Color(0xFF1A1A1A),
)

@Composable
fun AutoResponderTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
