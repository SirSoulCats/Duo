package com.sirsoulcats.duo.presentation.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DuoDarkColorScheme = darkColorScheme(
    primary = DuoRed,
    onPrimary = DuoWhite,
    primaryContainer = DuoRed.copy(alpha = 0.18f),
    onPrimaryContainer = DuoWhite,
    secondary = DuoWhite,
    onSecondary = DuoBlack,
    background = DuoBlack,
    onBackground = DuoWhite,
    surface = DuoSurface,
    onSurface = DuoWhite,
    surfaceVariant = DuoSurfaceVariant,
    onSurfaceVariant = DuoMuted,
    outline = DuoOutline,
    outlineVariant = DuoOutline,
    error = DuoRed,
    onError = DuoWhite,
)

private val DuoShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
)

/** Тёмная тема по умолчанию: монохром, красный акцент, минимум скруглений. */
@Composable
fun DuoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DuoDarkColorScheme,
        typography = DuoTypography,
        shapes = DuoShapes,
        content = content,
    )
}
