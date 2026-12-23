package app.duo.home.core.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp

/**
 * P3-15 «Contrast levels»: уровни контраста для Material You.
 *
 * В androidx.compose.material3 у `dynamicLight/DynamicDarkColorScheme` параметра
 * `contrastLevel` нет (проверено на material3 1.4.0, BOM 2026.05.01 — CI PR-7),
 * поэтому контраст достигается пост-обработкой схемы: фоновые пары разводятся
 * к своему краю (светлый → белее, тёмный → чёрнее), текстовые — к противоположному,
 * отсюда растёт ΔL между фоном и контентом.
 *
 * @param level 0f — исходная схема, 0.5f — повышенный, 1f — высокий.
 */
internal fun ColorScheme.withContrastLevel(level: Float): ColorScheme {
    if (level <= 0f) return this
    val amount = 0.05f + 0.07f * level.coerceIn(0f, 1f)
    val isDarkBackground = background.luminance() < 0.5f
    val bgTarget = if (isDarkBackground) Color.Black else Color.White
    val fgTarget = if (isDarkBackground) Color.White else Color.Black

    fun bg(c: Color): Color = lerp(c, bgTarget, amount)
    fun fg(c: Color): Color = lerp(c, fgTarget, amount)

    return copy(
        background = bg(background),
        onBackground = fg(onBackground),
        surface = bg(surface),
        onSurface = fg(onSurface),
        surfaceVariant = bg(surfaceVariant),
        onSurfaceVariant = fg(onSurfaceVariant),
        surfaceContainerLowest = bg(surfaceContainerLowest),
        surfaceContainerLow = bg(surfaceContainerLow),
        surfaceContainer = bg(surfaceContainer),
        surfaceContainerHigh = bg(surfaceContainerHigh),
        surfaceContainerHighest = bg(surfaceContainerHighest),
    )
}
