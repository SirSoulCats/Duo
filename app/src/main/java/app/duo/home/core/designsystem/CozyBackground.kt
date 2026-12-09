package app.duo.home.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import app.duo.home.core.theme.AnimalFigures
import app.duo.home.core.theme.FigureRole
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.DuoTheme
import kotlin.math.sin

/** Какой фоновый узор рисовать под экраном. */
enum class BackgroundKind { HOME, KITCHEN, TASKS, FINANCE, PLAIN }

/**
 * Обёртка экрана: фон темы + полупрозрачная уютная иллюстрация + контент.
 * Прозрачность и включение управляются настройками (см. [DuoTheme.style]).
 */
@Composable
fun DuoScreenContainer(
    kind: BackgroundKind,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = DuoTheme.style
    val tint = if (style.nothingMode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (style.backgroundAlpha > 0.001f && style.animalTheme != null) {
            AnimalBackground(
                figureKey = style.animalTheme.figureKey,
                alpha = style.backgroundAlpha,
                tint = tint,
                surface = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (style.backgroundAlpha > 0.001f) {
            CozyBackground(
                kind = kind,
                alpha = style.backgroundAlpha,
                tint = tint,
                nothingMode = style.nothingMode,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Scaffold с прозрачным фоном не задаёт цвет контента, поэтому явно: текст = onBackground.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

@Composable
fun CozyBackground(
    kind: BackgroundKind,
    alpha: Float,
    tint: Color,
    nothingMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val strokeWidth = with(androidx.compose.ui.platform.LocalDensity.current) { 1.6.dp.toPx() }
    val color = tint.copy(alpha = alpha.coerceIn(0f, 0.3f))
    Canvas(modifier = modifier) {
        if (nothingMode) {
            drawDotGrid(color)
            return@Canvas
        }
        when (kind) {
            BackgroundKind.HOME -> drawHome(color, strokeWidth)
            BackgroundKind.KITCHEN -> drawKitchen(color, strokeWidth)
            BackgroundKind.TASKS -> drawTasks(color, strokeWidth)
            BackgroundKind.FINANCE -> drawFinance(color, strokeWidth)
            BackgroundKind.PLAIN -> drawSoftLines(color, strokeWidth)
        }
    }
}

// ---- Nothing: строгая точечная сетка ---------------------------------------

private fun DrawScope.drawDotGrid(color: Color) {
    val step = 22.dp.toPx()
    val r = 1.2.dp.toPx()
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            drawCircle(color, r, Offset(x, y))
            x += step
        }
        y += step
    }
}

// ---- Дашборд: домик с тёплым окошком и переплетающиеся линии ---------------

private fun DrawScope.drawHome(color: Color, sw: Float) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = sw)

    // Переплетающиеся линии в верхней трети
    repeat(3) { i ->
        val yBase = h * (0.12f + i * 0.05f)
        val path = Path().apply {
            moveTo(-w * 0.1f, yBase)
            cubicTo(w * 0.25f, yBase - h * 0.08f, w * 0.45f, yBase + h * 0.08f, w * 0.7f, yBase - h * 0.02f)
            cubicTo(w * 0.85f, yBase - h * 0.07f, w * 0.95f, yBase + h * 0.04f, w * 1.1f, yBase)
        }
        drawPath(path, color, style = stroke)
    }

    // Домик в правом нижнем углу
    val houseW = w * 0.55f
    val left = w * 0.55f
    val bottom = h * 0.96f
    val wallTop = bottom - houseW * 0.55f
    val roofTop = wallTop - houseW * 0.42f
    val cx = left + houseW / 2

    val roof = Path().apply {
        moveTo(left - houseW * 0.08f, wallTop)
        lineTo(cx, roofTop)
        lineTo(left + houseW * 1.08f, wallTop)
    }
    drawPath(roof, color, style = Stroke(width = sw * 1.4f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    drawRoundRect(
        color = color,
        topLeft = Offset(left, wallTop),
        size = Size(houseW, bottom - wallTop),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(houseW * 0.04f),
        style = stroke,
    )
    // Труба
    drawRoundRect(
        color = color,
        topLeft = Offset(left + houseW * 0.72f, roofTop + houseW * 0.12f),
        size = Size(houseW * 0.1f, houseW * 0.2f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(houseW * 0.02f),
        style = stroke,
    )
    // Освещённое окошко (заливка + переплёт)
    val winSize = houseW * 0.26f
    val winLeft = cx - winSize / 2
    val winTop = wallTop + (bottom - wallTop) * 0.22f
    drawRoundRect(
        color = color.copy(alpha = color.alpha * 0.6f),
        topLeft = Offset(winLeft, winTop),
        size = Size(winSize, winSize),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(winSize * 0.1f),
    )
    drawLine(color, Offset(cx, winTop), Offset(cx, winTop + winSize), sw)
    drawLine(color, Offset(winLeft, winTop + winSize / 2), Offset(winLeft + winSize, winTop + winSize / 2), sw)
    // Дымок
    val smoke = Path().apply {
        val sx = left + houseW * 0.77f
        val sy = roofTop + houseW * 0.1f
        moveTo(sx, sy)
        cubicTo(sx - houseW * 0.06f, sy - houseW * 0.08f, sx + houseW * 0.08f, sy - houseW * 0.14f, sx, sy - houseW * 0.22f)
    }
    drawPath(smoke, color, style = stroke)
}

// ---- Кухня: травы, специи, ложка --------------------------------------------

private fun DrawScope.drawKitchen(color: Color, sw: Float) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)

    // Веточка розмарина слева сверху
    drawHerb(Offset(w * 0.1f, h * 0.06f), length = h * 0.22f, angleDeg = 18f, color = color, sw = sw)
    // Веточка справа снизу
    drawHerb(Offset(w * 0.86f, h * 0.9f), length = h * 0.2f, angleDeg = 200f, color = color, sw = sw)

    // Ложка
    translate(left = w * 0.72f, top = h * 0.12f) {
        rotate(degrees = -35f, pivot = Offset.Zero) {
            drawOval(color, topLeft = Offset(-w * 0.05f, 0f), size = Size(w * 0.1f, w * 0.14f), style = stroke)
            drawLine(color, Offset(0f, w * 0.14f), Offset(0f, w * 0.42f), sw)
        }
    }

    // Специи — маленькие кружочки
    val seeds = listOf(0.2f to 0.55f, 0.26f to 0.6f, 0.17f to 0.63f, 0.3f to 0.52f, 0.6f to 0.75f, 0.66f to 0.8f, 0.58f to 0.82f)
    seeds.forEach { (fx, fy) -> drawCircle(color, radius = w * 0.012f, center = Offset(w * fx, h * fy), style = stroke) }

    // Контур чашки внизу слева
    translate(left = w * 0.08f, top = h * 0.78f) {
        val cupW = w * 0.2f
        val cupH = w * 0.14f
        val cup = Path().apply {
            moveTo(0f, 0f)
            lineTo(cupW * 0.1f, cupH)
            lineTo(cupW * 0.9f, cupH)
            lineTo(cupW, 0f)
            close()
        }
        drawPath(cup, color, style = stroke)
        drawArc(color, startAngle = -90f, sweepAngle = 180f, useCenter = false, topLeft = Offset(cupW * 0.9f, cupH * 0.2f), size = Size(cupW * 0.3f, cupH * 0.5f), style = stroke)
        // пар
        repeat(2) { i ->
            val sx = cupW * (0.35f + i * 0.3f)
            val steam = Path().apply {
                moveTo(sx, -cupH * 0.1f)
                cubicTo(sx - cupW * 0.06f, -cupH * 0.35f, sx + cupW * 0.06f, -cupH * 0.55f, sx, -cupH * 0.8f)
            }
            drawPath(steam, color, style = stroke)
        }
    }
}

private fun DrawScope.drawHerb(origin: Offset, length: Float, angleDeg: Float, color: Color, sw: Float) {
    rotate(degrees = angleDeg, pivot = origin) {
        drawLine(color, origin, Offset(origin.x, origin.y + length), sw)
        val leaves = 6
        for (i in 1..leaves) {
            val y = origin.y + length * i / (leaves + 1)
            val leafLen = length * 0.16f
            val dir = if (i % 2 == 0) 1f else -1f
            val leaf = Path().apply {
                moveTo(origin.x, y)
                quadraticTo(origin.x + dir * leafLen * 0.6f, y - leafLen * 0.55f, origin.x + dir * leafLen, y - leafLen * 0.2f)
                quadraticTo(origin.x + dir * leafLen * 0.5f, y + leafLen * 0.05f, origin.x, y)
            }
            drawPath(leaf, color, style = Stroke(width = sw))
        }
    }
}

// ---- Задачи: геометрические волны и листья ----------------------------------

private fun DrawScope.drawTasks(color: Color, sw: Float) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = sw)

    // Волны внизу
    repeat(4) { i ->
        val yBase = h * (0.78f + i * 0.055f)
        val amp = h * 0.018f
        val path = Path()
        var x = 0f
        path.moveTo(0f, yBase)
        while (x <= w) {
            val y = yBase + amp * sin((x / w) * 4f * Math.PI + i * 0.9).toFloat()
            path.lineTo(x, y)
            x += 6f
        }
        drawPath(path, color, style = stroke)
    }

    // Листья вверху справа
    val leafPositions = listOf(Offset(w * 0.78f, h * 0.08f) to -30f, Offset(w * 0.9f, h * 0.16f) to 20f, Offset(w * 0.7f, h * 0.2f) to -70f)
    leafPositions.forEach { (pos, ang) ->
        rotate(degrees = ang, pivot = pos) {
            val l = w * 0.16f
            val leaf = Path().apply {
                moveTo(pos.x, pos.y)
                quadraticTo(pos.x + l * 0.5f, pos.y - l * 0.45f, pos.x + l, pos.y)
                quadraticTo(pos.x + l * 0.5f, pos.y + l * 0.45f, pos.x, pos.y)
            }
            drawPath(leaf, color, style = stroke)
            drawLine(color, pos, Offset(pos.x + l, pos.y), sw * 0.8f)
        }
    }
}

// ---- Финансы и ЖКХ: минималистичные мягкие линии ----------------------------

private fun DrawScope.drawFinance(color: Color, sw: Float) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = sw)
    repeat(5) { i ->
        val t = i / 4f
        val path = Path().apply {
            moveTo(-w * 0.05f, h * (0.3f + t * 0.5f))
            cubicTo(w * 0.3f, h * (0.1f + t * 0.5f), w * 0.6f, h * (0.5f + t * 0.4f), w * 1.05f, h * (0.25f + t * 0.45f))
        }
        drawPath(path, color, style = stroke)
    }
    // «Монетки»
    listOf(0.15f to 0.12f, 0.82f to 0.08f, 0.88f to 0.9f).forEach { (fx, fy) ->
        drawCircle(color, radius = w * 0.04f, center = Offset(w * fx, h * fy), style = stroke)
        drawCircle(color, radius = w * 0.025f, center = Offset(w * fx, h * fy), style = stroke)
    }
}

private fun DrawScope.drawSoftLines(color: Color, sw: Float) {
    val w = size.width
    val h = size.height
    repeat(3) { i ->
        val yBase = h * (0.2f + i * 0.3f)
        val path = Path().apply {
            moveTo(-w * 0.1f, yBase)
            cubicTo(w * 0.3f, yBase - h * 0.1f, w * 0.6f, yBase + h * 0.1f, w * 1.1f, yBase)
        }
        drawPath(path, color, style = Stroke(width = sw))
    }
}

// ---- Зверо-темы: пара зверят, рассыпанная по экрану --------------------------

private class ParsedFigure(val path: Path, val role: FigureRole)

/** Разбираем pathData один раз на фигуру (кэш на процесс). */
private val figureCache = HashMap<String, List<ParsedFigure>>()

private fun parsedFigure(key: String): List<ParsedFigure> = figureCache.getOrPut(key) {
    (AnimalFigures.byKey(key) ?: AnimalFigures.CATS).map { shape ->
        val path = PathParser().parsePathString(shape.pathData).toPath()
        if (shape.evenOdd) path.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ParsedFigure(path, shape.role)
    }
}

/** Маленькое сердечко для «рассыпки» между фигурами. */
private val tinyHeart: Path by lazy {
    PathParser().parsePathString(
        "M54,58.95 C52.9,57.85 48.5,55.1 48.5,52.35 C48.5,50.15 50.04,49.05 51.25,49.05 C52.68,49.05 54,50.15 54,51.58 " +
            "C54,50.15 55.32,49.05 56.75,49.05 C57.96,49.05 59.5,50.15 59.5,52.35 C59.5,55.1 55.1,57.85 54,58.95 Z",
    ).toPath()
}

/** Позиции фигур: доли ширины/высоты, масштаб относительно ширины экрана, поворот. */
private data class Placement(val fx: Float, val fy: Float, val scale: Float, val rot: Float, val heart: Boolean = false)

private val placements = listOf(
    Placement(0.78f, 0.10f, 0.50f, -8f),
    Placement(0.12f, 0.30f, 0.34f, 10f, heart = true),
    Placement(0.70f, 0.47f, 0.30f, 6f, heart = true),
    Placement(0.18f, 0.66f, 0.46f, -6f),
    Placement(0.82f, 0.86f, 0.38f, 9f, heart = true),
    Placement(0.40f, 0.92f, 0.26f, -12f),
)

@Composable
fun AnimalBackground(
    figureKey: String,
    alpha: Float,
    tint: Color,
    surface: Color,
    modifier: Modifier = Modifier,
) {
    val figure = remember(figureKey) { parsedFigure(figureKey) }
    val a = alpha.coerceIn(0f, 0.3f)
    val body = tint.copy(alpha = a)
    val detail = tint.copy(alpha = (a * 2.2f).coerceAtMost(0.6f))
    val accent = tint.copy(alpha = (a * 1.6f).coerceAtMost(0.5f))
    val light = surface.copy(alpha = 0.55f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        placements.forEach { p ->
            // Фигура занимает ~60 из 108 единиц; масштаб считаем от ширины экрана
            val s = w * p.scale / 108f
            withTransform({
                translate(w * p.fx - 54f * s, h * p.fy - 54f * s)
                scale(s, s, pivot = Offset.Zero)
                rotate(p.rot, pivot = Offset(54f, 54f))
            }) {
                figure.forEach { f ->
                    val color = when (f.role) {
                        FigureRole.BODY -> body
                        FigureRole.LIGHT -> light
                        FigureRole.DETAIL -> detail
                        FigureRole.ACCENT -> accent
                    }
                    drawPath(f.path, color)
                }
            }
            if (p.heart) {
                // Сердечко ~ 2.5 % ширины экрана, рядом с фигурой
                val hs = w * 0.025f / 11f
                withTransform({
                    translate(w * (p.fx + 0.24f) - 54f, h * (p.fy + 0.05f) - 54f)
                    scale(hs, hs, pivot = Offset(54f, 54f))
                    rotate(p.rot * 2f, pivot = Offset(54f, 54f))
                }) {
                    drawPath(tinyHeart, accent)
                }
            }
        }
    }
}
