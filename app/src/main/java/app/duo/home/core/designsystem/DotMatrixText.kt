package app.duo.home.core.designsystem

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.DuoFonts
import app.duo.home.core.theme.DuoTheme
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.ceil
import kotlin.math.max

/**
 * Точечная матричная типографика (резервный вариант без шрифта, используется для виджета/уведомлений).
 *
 * Текст растеризуется в крошечный Bitmap (высота = [rows] ячеек) и каждая «зажжённая» ячейка
 * рисуется кружком. Работает полностью офлайн и не требует шрифтов.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    rows: Int = 9,
    dotSize: Dp = 3.dp,
    gap: Dp = 1.5.dp,
    uppercase: Boolean = true,
    maxCols: Int = 160,
) {
    val source = if (uppercase) text.uppercase() else text
    val grid = remember(source, rows, maxCols) { DotRasterizer.rasterize(source, rows, maxCols) }
    val cell = dotSize + gap
    val density = LocalDensity.current
    val dotPx = with(density) { dotSize.toPx() }
    val cellPx = with(density) { cell.toPx() }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = text }
            .size(width = cell * grid.cols, height = cell * grid.rows),
    ) {
        val r = dotPx / 2f
        for (row in 0 until grid.rows) {
            for (col in 0 until grid.cols) {
                if (grid[col, row]) {
                    drawCircle(
                        color = color,
                        radius = r,
                        center = Offset(col * cellPx + r, row * cellPx + r),
                    )
                }
            }
        }
    }
}

/**
 * Заголовок. Nothing-режим 1 в 1 с Nothing OS 5: заголовки экранов (<30sp) — **Geist**
 * в обычном регистре (как системные заголовки OS 5); крупные акценты (≥30sp: секции,
 * поздравления, бренд-моменты) — точечный Handjet в верхнем регистре.
 * Параметр [rows] оставлен для совместимости и влияет только на [DotMatrixText].
 */
@Composable
fun DuoHeadline(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    @Suppress("UNUSED_PARAMETER") rows: Int = 9,
    maxLines: Int = 2,
) {
    val nothing = DuoTheme.style.nothingMode
    val keepDots = nothing &&
        style.fontSize != TextUnit.Unspecified &&
        style.fontSize.value >= 30f
    Text(
        text = if (keepDots) text.uppercase() else text,
        modifier = modifier,
        style = when {
            keepDots -> style.copy(fontFamily = DuoFonts.NothingDot, fontWeight = FontWeight.SemiBold)
            nothing -> style.copy(fontFamily = DuoFonts.Geist, fontWeight = FontWeight.SemiBold)
            else -> style
        },
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Небольшая капс-подпись в Nothing-стиле (моноширинная) либо обычный label. */
@Composable
fun DuoLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val nothing = DuoTheme.style.nothingMode
    Text(
        text = if (nothing) text.uppercase() else text,
        modifier = modifier,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

class DotGrid(val cols: Int, val rows: Int, private val bits: BooleanArray) {
    operator fun get(col: Int, row: Int): Boolean = bits[row * cols + col]
}

object DotRasterizer {
    private const val SUPERSAMPLE = 4

    fun rasterize(text: String, rows: Int, maxCols: Int): DotGrid {
        if (text.isBlank() || rows <= 0) return DotGrid(0, rows, BooleanArray(0))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 100f
        }
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        if (bounds.height() <= 0 || bounds.width() <= 0) return DotGrid(0, rows, BooleanArray(0))

        // Масштабируем так, чтобы высота текста заняла ровно rows ячеек (с учётом суперсэмплинга).
        val targetHeightPx = rows * SUPERSAMPLE
        val scale = targetHeightPx.toFloat() / bounds.height()
        paint.textSize = 100f * scale
        paint.getTextBounds(text, 0, text.length, bounds)

        val cols = max(1, ceil(bounds.width().toFloat() / SUPERSAMPLE).toInt()).coerceAtMost(maxCols)
        val bmpW = cols * SUPERSAMPLE
        val bmpH = rows * SUPERSAMPLE
        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        paint.color = android.graphics.Color.WHITE
        canvas.drawText(text, -bounds.left.toFloat(), -bounds.top.toFloat(), paint)

        val pixels = IntArray(bmpW * bmpH)
        bitmap.getPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
        bitmap.recycle()

        val bits = BooleanArray(cols * rows)
        val cellArea = SUPERSAMPLE * SUPERSAMPLE
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                var sum = 0
                for (dy in 0 until SUPERSAMPLE) {
                    val y = row * SUPERSAMPLE + dy
                    for (dx in 0 until SUPERSAMPLE) {
                        val x = col * SUPERSAMPLE + dx
                        sum += (pixels[y * bmpW + x] ushr 24) and 0xFF
                    }
                }
                bits[row * cols + col] = sum >= cellArea * 110
            }
        }
        return DotGrid(cols, rows, bits)
    }
}
