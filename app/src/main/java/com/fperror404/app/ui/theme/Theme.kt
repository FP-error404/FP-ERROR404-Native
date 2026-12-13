package com.fperror404.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FPError404DarkColorScheme = darkColorScheme(
    primary = Primary,
    secondary = Secondary,
    tertiary = Tertiary,
    background = Background,
    surface = Surface,
    surfaceVariant = SurfaceVariant,
    onBackground = OnBackground,
    onSurface = OnSurface,
    onSurfaceVariant = OnSurfaceVariant,
    outline = Outline,
    error = Error,
)

@Composable
fun FPError404Theme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = FPError404DarkColorScheme,
        typography = FPError404Typography,
        content = content,
    )
}
