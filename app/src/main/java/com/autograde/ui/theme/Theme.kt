package com.autograde.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = AccentSoft,
    onPrimaryContainer = AccentPressed,
    secondary = Ink,
    onSecondary = Color.White,
    secondaryContainer = Track,
    onSecondaryContainer = Ink,
    tertiary = Muted,
    onTertiary = Color.White,
    background = Bg,
    onBackground = Ink,
    surface = com.autograde.ui.theme.Surface,
    onSurface = Ink,
    surfaceVariant = Bg,
    onSurfaceVariant = Muted,
    surfaceContainer = com.autograde.ui.theme.Surface,
    surfaceContainerHigh = com.autograde.ui.theme.Surface,
    surfaceContainerHighest = Track,
    outline = Line,
    outlineVariant = Track,
    error = RedText,
    onError = Color.White,
)

@Composable
fun AutoGradeTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = Typography,
        shapes = Shapes,
        content = content,
    )
}

@Composable
fun ExamLensTheme(
    content: @Composable () -> Unit,
) {
    AutoGradeTheme(content = content)
}
