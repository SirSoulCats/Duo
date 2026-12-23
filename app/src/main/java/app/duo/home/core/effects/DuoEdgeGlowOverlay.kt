package app.duo.home.core.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.theme.DuoTheme
import kotlin.math.PI
import kotlin.math.sin

/**
 * Световая волна по краям экрана: мягкое свечение граней (оптимизировано под «водопад»
 * Honor X9b) с тремя пульсами — синхронно с тактильным стуком сердца в MainActivity.
 * Запускается событиями [EdgeGlowBus] («❤️ Обнимашки», новый рисунок) и живёт ~2.4 с.
 *
 * Не перехватывает касания (без pointerInput) и рисуется поверх контента.
 */
@Composable
fun DuoEdgeGlowOverlay() {
    val event by EdgeGlowBus.events.collectAsStateWithLifecycle(initialValue = 0L)
    val progress = remember { Animatable(0f) }
    val accent: Color = DuoTheme.style.accent
    val reducedMotion = rememberReducedMotion()

    LaunchedEffect(event) {
        // P3-14: при системном «Убрать анимации» волна глифа не запускается.
        if (event > 0L && !reducedMotion) {
            progress.snapTo(0f)
            progress.animateTo(1f, animationSpec = tween(durationMillis = 2_400, easing = LinearEasing))
        }
    }

    if (event > 0L && !reducedMotion && progress.value < 1f) {
        Canvas(Modifier.fillMaxSize()) {
            val p = progress.value
            // Три пульса «сердцебиения», затухающие к концу.
            val pulse = ((sin(p * PI * 3.0) * 0.5 + 0.5)).toFloat()
            val alpha = ((1f - p) * (0.30f + 0.70f * pulse)).coerceIn(0f, 1f)
            val stroke = 3.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val glow = accent.copy(alpha = alpha)
            val soft = accent.copy(alpha = alpha * 0.35f)

            val topLeft = Offset(inset, inset)
            val box = Size(size.width - inset * 2f, size.height - inset * 2f)
            val radius = CornerRadius(28.dp.toPx(), 28.dp.toPx())

            // Мягкий внешний контур + тонкая яркая линия сверху.
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(soft, glow, soft),
                    startY = 0f,
                    endY = box.height,
                ),
                topLeft = topLeft,
                size = box,
                cornerRadius = radius,
                style = Stroke(width = stroke * 2.5f),
            )
            drawRoundRect(
                color = glow,
                topLeft = topLeft,
                size = box,
                cornerRadius = radius,
                style = Stroke(width = stroke),
            )
        }
    }
}
