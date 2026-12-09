package app.duo.home.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.core.theme.relativeLuminance

/**
 * Обёртка экрана: мягкий градиент, а под контентом — уютный
 * полупрозрачный паттерн раздела (цвет из схемы, opacity из настроек).
 */
@Composable
fun DuoScreenContainer(
    section: CozySection,
    prefs: DuoPreferences,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val patternColor = when (section) {
        CozySection.DASHBOARD -> scheme.primary
        CozySection.RECIPES -> scheme.tertiary
        CozySection.TASKS -> scheme.secondary
        CozySection.FINANCE -> scheme.onSurfaceVariant
    }
    // В тёмной теме базовая прозрачность ниже (5–8%), в светлой — выше (6–10%).
    val isDark = relativeLuminance(scheme.background.toArgbHex()) < 0.4f
    val baseOpacity = if (isDark) 0.06f else 0.08f
    val userOpacity = prefs.backgroundOpacity
    val opacity = if (prefs.backgroundsEnabled) {
        // Ползунок (0..0.20, по умолчанию 0.07) масштабирует комфортную базовую прозрачность.
        (userOpacity / 0.07f) * baseOpacity
    } else 0f

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.surface,
                            scheme.surfaceVariant.copy(alpha = 0.15f),
                            scheme.surface
                        )
                    )
                )
        )
        CozyBackground(
            section = section,
            color = patternColor.copy(alpha = 0.45f),
            opacity = opacity.coerceIn(0f, 0.20f)
        )
        content()
    }
}

private fun Color.toArgbHex(): Int =
    ((red * 255).toInt() shl 16) or ((green * 255).toInt() shl 8) or (blue * 255).toInt()
