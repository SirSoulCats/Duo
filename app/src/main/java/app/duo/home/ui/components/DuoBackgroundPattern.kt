package app.duo.home.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import app.duo.home.R
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld
import kotlin.math.min

/** К какому разделу относится экран — определяет, какой узор рисовать. */
enum class DuoPattern {
    HOME, KITCHEN, TASKS, MONEY;

    internal val drawable: Int
        get() = when (this) {
            HOME -> R.drawable.bg_pattern_home
            KITCHEN -> R.drawable.bg_pattern_kitchen
            TASKS -> R.drawable.bg_pattern_tasks
            MONEY -> R.drawable.bg_pattern_money
        }
}

/**
 * Полупрозрачный уютный фон раздела.
 *
 * Два мира — два поведения:
 *  * **Cozy** — векторный авторский узор (домик/травы/волны/кривые), залитый цветом палитры
 *    с прозрачностью из настроек (0–20 %, по умолчанию 8 %). Текст всегда читается:
 *    узор никогда не перекрывается цветом, только тонкой линией/заливкой с alpha.
 *  * **Nothing** — точечная сетка 12dp с шагом 2.6 % прозрачности + (опционально) тот же узор,
 *    но почти невидимый. Это «фон AMOLED», как в Nothing OS.
 *
 * Всё рисуется под контентом и не участвует в семантике (важно для TalkBack).
 */
@Composable
fun DuoBackgroundPattern(
    pattern: DuoPattern,
    modifier: Modifier = Modifier,
    opacity: Float = 0.08f,
) {
    val extended = DuoTheme.extended
    val tint = extended.backgroundPattern
    val alpha = opacity.coerceIn(0f, 0.20f)

    if (extended.world == DuoWorld.NOTHING) {
        Canvas(modifier = modifier.fillMaxSize()) {
            drawDotGrid(Color.White.copy(alpha = 0.030f + alpha * 0.10f))
            drawSoftGlow(tint = Color(0xFFFF0000), alpha = alpha * 0.16f)
        }
        return
    }

    if (alpha <= 0.001f) return

    val painter = painterResource(pattern.drawable)
    // Узор нарисован белым: SrcIn сохраняет альфу штрихов и заменяет цвет на цвет палитры.
    val colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn)
    androidx.compose.foundation.Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = androidx.compose.ui.Alignment.BottomCenter,
        colorFilter = colorFilter,
        alpha = alpha,
        modifier = modifier.fillMaxSize(),
    )
}

/** Точечная сетка Nothing: 4dp точки шагом 12dp. */
private fun DrawScope.drawDotGrid(color: Color) {
    val step = 26f
    val radius = 1.35f
    var y = step / 2f
    while (y < size.height) {
        var x = step / 2f
        while (x < size.width) {
            drawCircle(color = color, radius = radius, center = Offset(x, y))
            x += step
        }
        y += step
    }
}

/** Мягкое красное свечение в правом верхнем углу — единственный «тёплый» акцент Nothing. */
private fun DrawScope.drawSoftGlow(tint: Color, alpha: Float) {
    if (alpha <= 0.001f) return
    val steps = 14
    val maxR = min(size.width, size.height) * 0.62f
    val center = Offset(size.width * 0.92f, size.height * 0.06f)
    for (i in steps downTo 1) {
        val fraction = i / steps.toFloat()
        drawCircle(
            color = tint.copy(alpha = alpha * (1f - fraction) / steps * 6f),
            radius = maxR * fraction,
            center = center,
        )
    }
}
