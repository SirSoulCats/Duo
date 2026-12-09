package app.duo.home.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

/** Раздел, для которого рисуется уютный фон. */
enum class CozySection { DASHBOARD, RECIPES, TASKS, FINANCE }

/**
 * Полупрозрачный уютный паттерн под контентом.
 * Цвет берётся из текущей схемы, прозрачность — из настроек (0..20%).
 * Рисуется через Canvas: никаких тяжёлых картинок, вес APK не растёт.
 */
@Composable
fun CozyBackground(
    section: CozySection,
    color: Color,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    if (opacity <= 0.001f) return
    val strokeColor = color.copy(alpha = opacity)
    Canvas(modifier = modifier.fillMaxSize()) {
        when (section) {
            CozySection.DASHBOARD -> drawDashboardPattern(strokeColor)
            CozySection.RECIPES -> drawRecipesPattern(strokeColor)
            CozySection.TASKS -> drawTasksPattern(strokeColor)
            CozySection.FINANCE -> drawFinancePattern(strokeColor)
        }
    }
}

/** Мягкий силуэт дома с освещённым окном + переплетающиеся тропинки. */
private fun DrawScope.drawDashboardPattern(color: Color) {
    val w = size.width
    val h = size.height
    val line = 1.6.dp.toPx()

    val house = Path().apply {
        moveTo(w * 0.62f, h * 0.42f)
        lineTo(w * 0.80f, h * 0.24f)
        lineTo(w * 0.98f, h * 0.42f)
        lineTo(w * 0.98f, h * 0.70f)
        lineTo(w * 0.62f, h * 0.70f)
        close()
    }
    drawPath(house, color.copy(alpha = color.alpha * 0.8f), style = Stroke(line))
    drawRect(
        color = color.copy(alpha = color.alpha * 1.7f),
        topLeft = Offset(w * 0.72f, h * 0.50f),
        size = Size(w * 0.10f, h * 0.09f)
    )

    val smallHouse = Path().apply {
        moveTo(w * 0.06f, h * 0.60f)
        lineTo(w * 0.19f, h * 0.47f)
        lineTo(w * 0.32f, h * 0.60f)
        lineTo(w * 0.32f, h * 0.75f)
        lineTo(w * 0.06f, h * 0.75f)
        close()
    }
    drawPath(smallHouse, color, style = Stroke(line * 0.85f))

    for (i in 0..2) {
        val baseY = h * (0.82f + i * 0.055f)
        val path = Path().apply {
            moveTo(-w * 0.05f, baseY)
            var x = -w * 0.05f
            var up = true
            while (x < w * 1.05f) {
                val next = x + w * 0.16f
                quadraticBezierTo(
                    x + w * 0.08f,
                    baseY + if (up) -h * 0.028f else h * 0.028f,
                    next,
                    baseY
                )
                x = next
                up = !up
            }
        }
        drawPath(path, color.copy(alpha = color.alpha * 0.75f), style = Stroke(line * 0.8f))
    }
}

/** Тонкие контурные скетчи трав, специй и кухонной утвари. */
private fun DrawScope.drawRecipesPattern(color: Color) {
    val w = size.width
    val h = size.height
    val line = 1.4.dp.toPx()

    val stems = listOf(0.12f to 0.74f, 0.30f to 0.88f, 0.86f to 0.78f)
    stems.forEachIndexed { index, (fx, fy) ->
        val baseX = w * fx
        val baseY = h * fy
        val topY = baseY - h * (0.20f + index * 0.03f)
        drawLine(color, Offset(baseX, baseY), Offset(baseX, topY), strokeWidth = line)
        var y = topY + h * 0.03f
        var side = 1f
        while (y < baseY - h * 0.03f) {
            val leaf = Path().apply {
                moveTo(baseX, y)
                quadraticBezierTo(
                    baseX + side * w * 0.045f, y - h * 0.012f,
                    baseX + side * w * 0.06f, y + h * 0.012f
                )
                quadraticBezierTo(
                    baseX + side * w * 0.035f, y + h * 0.022f,
                    baseX, y
                )
            }
            drawPath(leaf, color, style = Stroke(line * 0.8f))
            y += h * 0.05f
            side *= -1
        }
    }

    // кастрюля с паром
    drawCircle(
        color = color,
        radius = w * 0.075f,
        center = Offset(w * 0.62f, h * 0.87f),
        style = Stroke(line)
    )
    drawLine(
        color,
        Offset(w * 0.55f, h * 0.81f),
        Offset(w * 0.69f, h * 0.81f),
        strokeWidth = line
    )
    for (i in 0..1) {
        drawArc(
            color = color.copy(alpha = color.alpha * 0.8f),
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(w * (0.585f + i * 0.045f), h * 0.72f),
            size = Size(w * 0.05f, h * 0.05f),
            style = Stroke(line)
        )
    }
}

/** Аккуратные геометрические волны и листья. */
private fun DrawScope.drawTasksPattern(color: Color) {
    val w = size.width
    val h = size.height
    val line = 1.3.dp.toPx()

    for (row in 0..3) {
        val y = h * (0.22f + row * 0.19f)
        val path = Path().apply {
            moveTo(-w * 0.05f, y)
            var x = -w * 0.05f
            var up = true
            while (x < w * 1.05f) {
                val next = x + w * 0.22f
                quadraticBezierTo(x + w * 0.11f, y + if (up) -h * 0.06f else h * 0.06f, next, y)
                x = next
                up = !up
            }
        }
        drawPath(path, color.copy(alpha = color.alpha * (0.9f - row * 0.12f)), style = Stroke(line))
    }

    val leaves = listOf(0.18f to 0.30f, 0.72f to 0.44f, 0.44f to 0.80f)
    leaves.forEach { (fx, fy) ->
        rotate(degrees = 28f, pivot = Offset(w * fx, h * fy)) {
            val leaf = Path().apply {
                moveTo(w * fx, h * fy - h * 0.06f)
                quadraticBezierTo(w * fx + w * 0.05f, h * fy, w * fx, h * fy + h * 0.06f)
                quadraticBezierTo(w * fx - w * 0.05f, h * fy, w * fx, h * fy - h * 0.06f)
            }
            drawPath(leaf, color.copy(alpha = color.alpha * 1.3f), style = Stroke(line))
        }
    }
}

/** Минималистичные мягкие линии, монеты и столбики. */
private fun DrawScope.drawFinancePattern(color: Color) {
    val w = size.width
    val h = size.height
    val line = 1.3.dp.toPx()

    for (i in 0..5) {
        val startX = w * (0.05f + i * 0.17f)
        drawLine(
            color = color.copy(alpha = color.alpha * 0.55f),
            start = Offset(startX, h * 0.92f),
            end = Offset(startX + w * 0.10f, h * 0.62f),
            strokeWidth = line
        )
    }

    val bars = listOf(0.30f to 0.10f, 0.44f to 0.18f, 0.58f to 0.13f, 0.72f to 0.24f)
    bars.forEach { (fx, fh) ->
        drawRoundRect(
            color = color,
            topLeft = Offset(w * fx, h * 0.55f),
            size = Size(w * 0.06f, h * fh),
            cornerRadius = CornerRadius(w * 0.02f),
            style = Stroke(line)
        )
    }

    val coins = listOf(0.16f to 0.26f, 0.84f to 0.34f, 0.62f to 0.16f)
    coins.forEachIndexed { index, (fx, fy) ->
        val r = w * (0.035f + index * 0.006f)
        drawCircle(color, radius = r, center = Offset(w * fx, h * fy), style = Stroke(line))
        drawCircle(
            color.copy(alpha = color.alpha * 0.7f),
            radius = r * 0.45f,
            center = Offset(w * fx, h * fy),
            style = Stroke(line * 0.8f)
        )
    }

    // плавная «кривая роста»
    val curve = Path()
    var x = w * 0.06f
    var y = h * 0.44f
    curve.moveTo(x, y)
    var up = true
    while (x < w * 0.94f) {
        val nextX = x + w * 0.14f
        val nextY = y + h * if (up) -0.05f else 0.05f
        curve.quadraticBezierTo(x + w * 0.07f, y, nextX, nextY)
        x = nextX
        y = nextY
        up = !up
    }
    drawPath(curve, color.copy(alpha = color.alpha * 0.8f), style = Stroke(line))
}
