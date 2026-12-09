package app.duo.home.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.SchemeGenerator

/**
 * Простой HSV Color Picker: полоса оттенка + квадрат насыщенность/яркость.
 */
@Composable
fun ColorPicker(
    initial: Color,
    modifier: Modifier = Modifier,
    onColorChanged: (Color) -> Unit,
) {
    val (h0, s0, v0) = remember(initial) { SchemeGenerator.colorToHsv(initial) }
    var hue by remember { mutableFloatStateOf(h0) }
    var sat by remember { mutableFloatStateOf(s0) }
    var value by remember { mutableFloatStateOf(v0) }

    fun emit() = onColorChanged(SchemeGenerator.hsvToColor(hue, sat, value))

    Column(modifier) {
        // Квадрат S/V
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        sat = (p.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (p.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, SchemeGenerator.hsvToColor(hue, 1f, 1f))))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val cx = sat * size.width
                val cy = (1f - value) * size.height
                drawCircle(Color.White, radius = 10.dp.toPx(), center = Offset(cx, cy), style = Stroke(3.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.5f), radius = 11.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            }
        }
        Spacer(Modifier.height(16.dp))
        // Полоса оттенка
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        hue = (p.x / size.width).coerceIn(0f, 1f) * 360f
                        emit()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        hue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                        emit()
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val stops = (0..12).map { SchemeGenerator.hsvToColor(it * 30f, 1f, 1f) }
                drawRect(Brush.horizontalGradient(stops))
                val x = hue / 360f * size.width
                drawCircle(Color.White, radius = 11.dp.toPx(), center = Offset(x, size.height / 2), style = Stroke(3.dp.toPx()))
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val c = SchemeGenerator.hsvToColor(hue, sat, value)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(c)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
            Text(
                text = "#%06X".format(0xFFFFFF and c.toArgb()),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
fun ColorPickerDialog(
    title: String,
    initial: Color,
    onDismiss: () -> Unit,
    onConfirm: (Color) -> Unit,
) {
    var picked by remember { androidx.compose.runtime.mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { ColorPicker(initial = initial, onColorChanged = { picked = it }) },
        confirmButton = { TextButton(onClick = { onConfirm(picked) }) { Text("Выбрать") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Строка круглых цветовых свотчей с отметкой выбранного. */
@Composable
fun ColorSwatchRow(
    colors: List<Color>,
    selected: Color?,
    onSelect: (Color) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { c ->
            val isSelected = selected != null && c.toArgb() == selected.toArgb()
            Box(
                modifier = Modifier
                    .size(if (isSelected) 40.dp else 34.dp)
                    .clip(CircleShape)
                    .background(c)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .pointerInput(c) { detectTapGestures { onSelect(c) } },
            )
        }
        trailing?.invoke()
    }
}
