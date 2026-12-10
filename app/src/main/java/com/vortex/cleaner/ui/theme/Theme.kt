package com.vortex.cleaner.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val VortexAmoledColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = Color(0xFF002026),
    primaryContainer = Color(0xFF00363F),
    onPrimaryContainer = Color(0xFFB3F7FF),
    secondary = ElectricViolet,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF2B1C59),
    onSecondaryContainer = Color(0xFFE1D6FF),
    tertiary = VortexSuccess,
    onTertiary = Color(0xFF002110),
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = VortexSurface,
    onSurface = TextPrimary,
    surfaceVariant = VortexSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = VortexBorder,
    outlineVariant = Color(0xFF1F1F29),
    error = VortexError,
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF4A1216),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun VortexCleanerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VortexAmoledColorScheme,
        typography = Typography,
        content = content
    )
}
