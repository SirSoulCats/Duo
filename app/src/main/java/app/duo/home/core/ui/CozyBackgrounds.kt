package app.duo.home.core.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.sin

/**
 * Уютные полупрозрачные фоновые иллюстрации (Cozy Watermarks).
 * Рисуются Canvas-ом под контентом экрана, подстраиваются под цвет темы,
 * прозрачность настраивается ползунком 0–20%.
 */

enum class BackgroundSection { DASHBOARD, RECIPES, TASKS, FINANCE, NEUTRAL }

fun DrawScope.drawCozyBackground(section: BackgroundSection, color: Color, opacity: Float) {
    if (opacity <= 0.001f) return
    val stroke = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val c = color.copy(alpha = opacity)

    when (section) {
        BackgroundSection.DASHBOARD -> drawDashboard(c, stroke)
        BackgroundSection.RECIPES -> drawRecipes(c, stroke)
        BackgroundSection.TASKS -> drawTasks(c, stroke)
        BackgroundSection.FINANCE -> drawFinance(c, stroke)
        BackgroundSection.NEUTRAL -> drawFinance(c, stroke)
    }
}

private fun DrawScope.drawDashboard(c: Color, stroke: Stroke) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val baseY = h * 0.72f

    // Силуэт уютного дома
    val house = Path().apply {
        moveTo(cx - w * 0.13f, baseY)
        lineTo(cx - w * 0.13f, h * 0.45f)
        cubicTo(
            cx - w * 0.13f, h * 0.30f,
            cx + w * 0.13f, h * 0.30f,
            cx + w * 0.13f, h * 0.45f,
        )
        lineTo(cx + w * 0.13f, baseY)
    }
    drawPath(house, c, style = stroke)

    // Освещённое окно с крестовиной
    val winW = w * 0.09f
    drawPath(
        Path().apply {
            addRect(
                androidx.compose.ui.geometry.Rect(
                    Offset(cx - winW / 2, h * 0.47f),
                    Size(winW, h * 0.12f),
                ),
            )
        },
        c,
        style = stroke,
    )
    drawLine(c, Offset(cx, h * 0.47f), Offset(cx, h * 0.59f), strokeWidth = stroke.width)
    drawLine(c, Offset(cx - winW / 2, h * 0.53f), Offset(cx + winW / 2, h * 0.53f), strokeWidth = stroke.width)

    // Переплетающиеся мягкие линии-«обнимашки»
    for (wave in 0..1) {
        val path = Path().apply {
            val yBase = h * (0.82f + wave * 0.09f)
            moveTo(0f, yBase)
            var x = 0f
            while (x < w) {
                val y = yBase + sin((x / w) * Math.PI.toFloat() * 3f) * h * 0.035f
                lineTo(x, y)
                x += w / 24f
            }
        }
        drawPath(path, c, style = stroke)
    }
}

private fun DrawScope.drawRecipes(c: Color, stroke: Stroke) {
    val w = size.width
    val h = size.height

    // Три веточки трав
    for (i in 0..2) {
        val x = w * (0.18f + i * 0.32f)
        val stem = Path().apply {
            moveTo(x, h * 0.88f)
            cubicTo(x - w * 0.03f, h * 0.62f, x + w * 0.03f, h * 0.42f, x, h * 0.16f)
        }
        drawPath(stem, c, style = stroke)
        for (leaf in 1..3) {
            val t = leaf / 4f
            val ly = h * (0.88f - t * 0.66f)
            val dir = if (leaf % 2 == 0) 1f else -1f
            val leafPath = Path().apply {
                moveTo(x, ly)
                cubicTo(
                    x + dir * w * 0.06f, ly - h * 0.02f,
                    x + dir * w * 0.09f, ly - h * 0.09f,
                    x + dir * w * 0.015f, ly - h * 0.12f,
                )
                cubicTo(
                    x + dir * w * 0.005f, ly - h * 0.07f,
                    x + dir * w * 0.01f, ly - h * 0.03f,
                    x, ly,
                )
            }
            drawPath(leafPath, c, style = stroke)
        }
    }

    // Ложка
    drawOval(
        c,
        topLeft = Offset(w * 0.82f, h * 0.16f),
        size = Size(w * 0.07f, h * 0.11f),
        style = stroke,
    )
    drawLine(
        c,
        Offset(w * 0.855f, h * 0.27f),
        Offset(w * 0.855f, h * 0.55f),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round,
    )

    // Горошины-специи
    repeat(6) { i ->
        val x = w * (0.1f + (i % 3) * 0.28f)
        val y = h * (0.06f + (i / 3) * 0.06f)
        drawCircle(c, radius = 5f, center = Offset(x, y), style = stroke)
    }
}

private fun DrawScope.drawTasks(c: Color, stroke: Stroke) {
    val w = size.width
    val h = size.height

    for (row in 0..2) {
        val path = Path().apply {
            val yBase = h * (0.25f + row * 0.28f)
            moveTo(0f, yBase)
            var x = 0f
            while (x < w) {
                val y = yBase + sin((x / w) * Math.PI.toFloat() * 2.5f + row) * h * 0.06f
                lineTo(x, y)
                x += w / 28f
            }
        }
        drawPath(path, c, style = stroke)
    }

    // Листья на волнах
    for (i in 0..3) {
        val x = w * (0.16f + i * 0.22f)
        val y = h * (0.3f + (i % 3) * 0.22f)
        val leaf = Path().apply {
            moveTo(x, y)
            cubicTo(x + w * 0.05f, y - h * 0.1f, x + w * 0.12f, y - h * 0.08f, x + w * 0.13f, y)
            cubicTo(x + w * 0.08f, y + h * 0.07f, x + w * 0.03f, y + h * 0.05f, x, y)
        }
        drawPath(leaf, c, style = stroke)
    }
}

private fun DrawScope.drawFinance(c: Color, stroke: Stroke) {
    val w = size.width
    val h = size.height

    // Минималистичные мягкие линии-контуры
    for (i in 0..3) {
        val path = Path().apply {
            val yBase = h * (0.2f + i * 0.2f)
            moveTo(0f, yBase)
            cubicTo(w * 0.25f, yBase - h * 0.12f, w * 0.75f, yBase - h * 0.12f, w, yBase)
        }
        drawPath(path, c, style = stroke)
    }

    drawCircle(c, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.52f), style = stroke)
    drawCircle(c, radius = w * 0.02f, center = Offset(w * 0.15f, h * 0.82f), style = stroke)
    drawCircle(c, radius = w * 0.02f, center = Offset(w * 0.85f, h * 0.82f), style = stroke)
}
