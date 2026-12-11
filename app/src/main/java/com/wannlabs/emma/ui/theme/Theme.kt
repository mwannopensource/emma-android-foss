package com.wannlabs.emma.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object EmmaColors {
    val Background = Color(0xFF0E0F13)
    val BackgroundWarm = Color(0xFF1A110C)
    val Surface = Color(0xFF181310)
    val SurfaceElevated = Color(0xFF221A15)
    val Border = Color(0x3DFF7A3D)
    val BorderSubtle = Color(0x1AFFF0E1)

    val Amber = Color(0xFFFFA54C)
    val Orange = Color(0xFFFF7A3D)
    val Coral = Color(0xFFE8513A)
    val Peach = Color(0xFFFFD29A)
    val Teal = Color(0xFF2DD4BF)
    val Danger = Color(0xFFEF4444)

    val TextPrimary = Color(0xFFF5F2EE)
    val TextSecondary = Color(0xFFB6AEA5)
    val OnAccent = Color(0xFF140E0B)

    val EmberGradient = Brush.linearGradient(
        colors = listOf(Amber, Orange, Coral)
    )

    val OrbGradient = Brush.radialGradient(
        colors = listOf(Peach, Amber, Orange, Coral)
    )
}

private val EmmaDarkScheme = darkColorScheme(
    primary = EmmaColors.Orange,
    onPrimary = EmmaColors.OnAccent,
    secondary = EmmaColors.Amber,
    onSecondary = EmmaColors.OnAccent,
    tertiary = EmmaColors.Teal,
    background = EmmaColors.Background,
    onBackground = EmmaColors.TextPrimary,
    surface = EmmaColors.Surface,
    onSurface = EmmaColors.TextPrimary,
    surfaceVariant = EmmaColors.SurfaceElevated,
    onSurfaceVariant = EmmaColors.TextSecondary,
    error = EmmaColors.Danger,
    outline = EmmaColors.Border
)

@Composable
fun EmmaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EmmaDarkScheme,
        content = content
    )
}
