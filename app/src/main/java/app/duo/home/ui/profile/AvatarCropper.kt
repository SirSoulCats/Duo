package app.duo.home.ui.profile

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Диалог круговой обрезки аватарки: перетаскивание и масштабирование щипком.
 * На выходе — квадратный Bitmap, который дальше сжимается в WebP 256×256.
 */
@Composable
fun AvatarCropDialog(
    source: Bitmap,
    onDismiss: () -> Unit,
    onCropped: (Bitmap) -> Unit,
) {
    val image = remember(source) { source.asImageBitmap() }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val baseScale: Float = if (boxSize.width == 0) 1f else max(
        boxSize.width.toFloat() / source.width,
        boxSize.height.toFloat() / source.height,
    )

    fun clampOffset(o: Offset, s: Float): Offset {
        if (boxSize.width == 0) return o
        val total = baseScale * s
        val maxX = max(0f, (source.width * total - boxSize.width) / 2f)
        val maxY = max(0f, (source.height * total - boxSize.height) / 2f)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Обрежем аватарку") },
        text = {
            Column {
                Text(
                    "Двигайте и масштабируйте фото щипком — в круге останется то, что увидит партнёр.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(Color.Black)
                        .onSizeChanged { boxSize = it }
                        .pointerInput(baseScale) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 6f)
                                scale = newScale
                                offset = clampOffset(offset + pan, newScale)
                            }
                        },
                ) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                    Canvas(
                        Modifier
                            .matchParentSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                    ) {
                        drawRect(Color.Black.copy(alpha = 0.55f))
                        drawCircle(Color.Transparent, radius = size.minDimension / 2f, blendMode = BlendMode.Clear)
                        drawCircle(Color.White.copy(alpha = 0.9f), radius = size.minDimension / 2f, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
                TextButton(onClick = {
                    onCropped(cropSquare(source, boxSize, baseScale, scale, offset))
                }) { Text("Готово") }
            }
        },
    )
}

private fun cropSquare(source: Bitmap, box: IntSize, baseScale: Float, scale: Float, offset: Offset): Bitmap {
    if (box.width == 0 || box.height == 0) {
        val side = min(source.width, source.height)
        return Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    }
    val total = baseScale * scale
    val cx = source.width / 2f - offset.x / total
    val cy = source.height / 2f - offset.y / total
    val half = box.width / (2f * total)
    val side = (half * 2).roundToInt().coerceIn(1, min(source.width, source.height))
    val left = (cx - half).roundToInt().coerceIn(0, source.width - side)
    val top = (cy - half).roundToInt().coerceIn(0, source.height - side)
    return Bitmap.createBitmap(source, left, top, side, side)
}
