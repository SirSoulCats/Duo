package app.duo.home.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.theme.DuoStyle
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.model.CoupleDoodle
import kotlin.math.roundToInt

/** Один мазок: точки в координатах холста (px), цвет, толщина (px), ластик и точечная кисть Nothing. */
internal data class DoodleStroke(
    val points: List<Offset>,
    val color: Color,
    val width: Float,
    val eraser: Boolean = false,
    val dots: Boolean = false,
)

/** Палитры: уютная — тёплые цвета на бумажном фоне; Nothing — белый, красный, чёрный на чёрном. */
internal object DoodlePalette {
    val cozy: List<Color> = listOf(Color(0xFF2B2B2B), Color(0xFFC9825B), Color(0xFFD84B5A), Color(0xFF3B8BD9), Color(0xFF3FA66B), Color(0xFFF2B33D), Color(0xFF8E5BD9))
    val cozyBackground = Color(0xFFFFF8F0)
    val nothing: List<Color> = listOf(Color.White, DuoStyle.NothingRed, Color.Black)
    val nothingBackground = Color.Black
    val widthsDp: List<Float> = listOf(3f, 7f, 14f)
    /** Шаг сетки точечной кисти на итоговой картинке 400×250 (px). */
    const val DOT_GRID = 8f
}

/**
 * ✏️ «Живая записка»: мини-холст для рисунка пальцем. Толщина линии, ластик, быстрые цвета,
 * а в режиме Nothing OS — точечная кисть Dot-Matrix в бело-красно-чёрной гамме.
 * «Отправить ❤️» рендерит рисунок в Bitmap 400×250 → [onSend] (сжатие в WebP делает ViewModel).
 */
@Composable
fun DoodleCanvasDialog(
    partnerName: String,
    replyTo: CoupleDoodle?,
    sending: Boolean,
    onDismiss: () -> Unit,
    onSend: (bitmap: Bitmap, caption: String, nothingStyle: Boolean) -> Unit,
) {
    val style = DuoTheme.style
    val nothing = style.nothingMode
    val palette = if (nothing) DoodlePalette.nothing else DoodlePalette.cozy
    val background = if (nothing) DoodlePalette.nothingBackground else DoodlePalette.cozyBackground

    val strokes = remember { mutableStateListOf<DoodleStroke>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var color by remember { mutableStateOf(palette.first()) }
    var widthIndex by remember { mutableStateOf(1) }
    var eraser by remember { mutableStateOf(false) }
    var dots by remember { mutableStateOf(nothing) }
    var caption by remember { mutableStateOf("") }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val strokePx = with(density) { DoodlePalette.widthsDp[widthIndex].dp.toPx() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    DuoLabel(if (replyTo != null) "Ответить рисунком" else "Живая записка", color = style.accent)
                    Text("Рисунок на экран ${partnerName.ifBlank { "партнёра" }}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
            }

            // Холст 16:10 — те же пропорции, что у итоговых 400×250.
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(CoupleDoodle.WIDTH.toFloat() / CoupleDoodle.HEIGHT)
                    .clip(RoundedCornerShape(style.cardCorner))
                    .background(background)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(style.cardCorner))
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(eraser, dots, color, strokePx) {
                        detectDragGestures(
                            onDragStart = { pos -> current = listOf(pos) },
                            onDrag = { change, _ -> change.consume(); current = current + change.position },
                            onDragEnd = {
                                if (current.isNotEmpty()) strokes += DoodleStroke(current, if (eraser) background else color, strokePx, eraser = eraser, dots = dots && !eraser)
                                current = emptyList()
                            },
                            onDragCancel = { current = emptyList() },
                        )
                    }
                    .pointerInput(eraser, dots, color, strokePx) {
                        // Одиночный тап — точка (сердечко в один палец, точка над «ё»).
                        detectTapGestures(
                            onTap = { pos: Offset ->
                                strokes += DoodleStroke(listOf(pos), if (eraser) background else color, strokePx, eraser = eraser, dots = dots && !eraser)
                            },
                        )
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val gridPx = DoodlePalette.DOT_GRID * size.width / CoupleDoodle.WIDTH
                    strokes.forEach { drawStroke(it, gridPx) }
                    if (current.isNotEmpty()) drawStroke(DoodleStroke(current, if (eraser) background else color, strokePx, eraser = eraser, dots = dots && !eraser), gridPx)
                }
                if (strokes.isEmpty() && current.isEmpty()) {
                    Text(
                        if (dots) "Рисуйте точками — как на Glyph" else "Нарисуйте что-нибудь пальцем ✏️",
                        color = if (nothing) Color.White.copy(alpha = 0.5f) else Color(0xFF2B2B2B).copy(alpha = 0.35f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            // Цвета. Замечание 23.12: палитра прокручивается, а «Ластик»/кнопки измеряются
            // первыми — иначе узкий экран сжимал текст в вертикальный столбик.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                ) {
                    palette.forEach { c ->
                        val selected = !eraser && color == c
                        Box(
                            Modifier.size(if (selected) 34.dp else 28.dp).clip(CircleShape).background(c)
                                .border(if (selected) 3.dp else 1.dp, if (selected) style.accent else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .clickable { color = c; eraser = false },
                        )
                    }
                }
                FilterChip(
                    selected = eraser,
                    onClick = { eraser = !eraser },
                    label = { Text("🧽 Ластик", maxLines = 1, softWrap = false) },
                )
                if (nothing) {
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = dots,
                        onClick = { dots = !dots },
                        label = { Text(if (dots) "⠿ Dot-Matrix" else "〰 Линия", maxLines = 1, softWrap = false) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            // Толщина + кисть слева, действия — справа (замечание 23.12: кнопки не сжимаются).
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                ) {
                    DoodlePalette.widthsDp.forEachIndexed { i, w ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape)
                                .background(if (widthIndex == i) style.accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { widthIndex = i },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size((w + 4).dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface)) }
                    }
                }
                TextButton(onClick = { strokes.removeLastOrNull() }, enabled = strokes.isNotEmpty()) {
                    Text("↶ Отменить", maxLines = 1, softWrap = false)
                }
                TextButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) {
                    Text("Очистить", maxLines = 1, softWrap = false)
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it.take(80) },
                label = { Text("Подпись под рисунком") },
                placeholder = { Text("Люблю. Ужин в 8 🍝") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            DuoPrimaryButton(
                text = if (sending) "Отправляем…" else "Отправить ❤️",
                enabled = !sending && strokes.isNotEmpty() && canvasSize.width > 0,
                onClick = {
                    val bmp = renderDoodle(strokes, canvasSize, background)
                    onSend(bmp, caption, nothing)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Рисунок сожмётся до WebP 400×250 (≈5–10 КБ) и появится у партнёра на Главной и в виджете.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
            )
        }
    }
}

/** Мазок на Compose-холсте: линия со скруглениями либо точки по сетке (Dot-Matrix). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStroke(s: DoodleStroke, gridPx: Float) {
    if (s.dots) {
        dotCells(s.points, s.width, gridPx).forEach { cell -> drawCircle(s.color, radius = gridPx * 0.36f, center = Offset(cell.first * gridPx + gridPx / 2, cell.second * gridPx + gridPx / 2)) }
        return
    }
    if (s.points.size == 1) { drawCircle(s.color, radius = s.width / 2, center = s.points.first()); return }
    drawPath(pathOf(s.points), s.color, style = Stroke(width = s.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun pathOf(points: List<Offset>): Path = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val p = points[i - 1]; val c = points[i]
        quadraticTo(p.x, p.y, (p.x + c.x) / 2, (p.y + c.y) / 2)
    }
    lineTo(points.last().x, points.last().y)
}

/** Клетки сетки, которые задевает мазок (толстая кисть — соседние клетки тоже). */
internal fun dotCells(points: List<Offset>, width: Float, gridPx: Float): Set<Pair<Int, Int>> {
    val r = ((width / 2) / gridPx).roundToInt().coerceAtLeast(0)
    val cells = LinkedHashSet<Pair<Int, Int>>()
    fun addAround(p: Offset) {
        val cx = (p.x / gridPx).toInt(); val cy = (p.y / gridPx).toInt()
        for (dx in -r..r) for (dy in -r..r) if (dx * dx + dy * dy <= r * r + r) cells += (cx + dx) to (cy + dy)
    }
    if (points.size == 1) { addAround(points.first()); return cells }
    for (i in 1 until points.size) {
        val a = points[i - 1]; val b = points[i]
        val steps = (((b - a).getDistance()) / (gridPx / 2)).toInt().coerceAtLeast(1)
        for (k in 0..steps) addAround(Offset(a.x + (b.x - a.x) * k / steps, a.y + (b.y - a.y) * k / steps))
    }
    return cells
}

/** Рендер мазков в Bitmap 400×250 (масштаб от размера холста на экране). */
internal fun renderDoodle(strokes: List<DoodleStroke>, canvasSize: IntSize, background: Color): Bitmap {
    val bmp = Bitmap.createBitmap(CoupleDoodle.WIDTH, CoupleDoodle.HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(background.toArgb())
    val scale = CoupleDoodle.WIDTH.toFloat() / canvasSize.width.coerceAtLeast(1)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    strokes.forEach { s ->
        paint.color = s.color.toArgb()
        if (s.dots) {
            paint.style = android.graphics.Paint.Style.FILL
            val gridPx = DoodlePalette.DOT_GRID / scale
            dotCells(s.points, s.width, gridPx).forEach { (cx, cy) ->
                canvas.drawCircle((cx * gridPx + gridPx / 2) * scale, (cy * gridPx + gridPx / 2) * scale, DoodlePalette.DOT_GRID * 0.36f, paint)
            }
            return@forEach
        }
        if (s.points.size == 1) {
            paint.style = android.graphics.Paint.Style.FILL
            canvas.drawCircle(s.points.first().x * scale, s.points.first().y * scale, s.width * scale / 2, paint)
            return@forEach
        }
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = s.width * scale
        val path = android.graphics.Path()
        path.moveTo(s.points.first().x * scale, s.points.first().y * scale)
        for (i in 1 until s.points.size) {
            val p = s.points[i - 1]; val c = s.points[i]
            path.quadTo(p.x * scale, p.y * scale, (p.x + c.x) / 2 * scale, (p.y + c.y) / 2 * scale)
        }
        path.lineTo(s.points.last().x * scale, s.points.last().y * scale)
        canvas.drawPath(path, paint)
    }
    return bmp
}
