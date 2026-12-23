package app.duo.home.ui.pairing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.theme.DuoStyle
import app.duo.home.core.theme.DuoTheme
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

private data class Confetto(val x: Float, val delay: Float, val speed: Float, val size: Float, val color: Color, val spin: Float, val sway: Float)

/**
 * Праздничная анимация в момент объединения пары: конфетти + бьющееся сердце + двойное «сердцебиение» вибро.
 * Показывается на обоих телефонах.
 */
@Composable
fun CelebrationOverlay(partnerName: String?, onFinished: () -> Unit) {
    val context = LocalContext.current
    val haptics = remember { DuoHaptics(context.applicationContext) }
    val nothing = DuoTheme.style.nothingMode
    val reducedMotion = app.duo.home.core.effects.rememberReducedMotion()
    val palette = remember(nothing) {
        if (nothing) listOf(Color.White, Color.White, DuoStyle.NothingRed, Color(0xFFBBBBBB))
        else listOf(Color(0xFFE0585B), Color(0xFFFFB38A), Color(0xFFB9A7FF), Color(0xFF7FA37F), Color(0xFFFFD166), Color(0xFF4A90A4))
    }
    val confetti = remember(palette) {
        val rnd = Random(42)
        List(90) {
            Confetto(
                x = rnd.nextFloat(),
                delay = rnd.nextFloat() * 0.5f,
                speed = 0.6f + rnd.nextFloat() * 0.8f,
                size = 6f + rnd.nextFloat() * 8f,
                color = palette[rnd.nextInt(palette.size)],
                spin = rnd.nextFloat() * 720f - 360f,
                sway = rnd.nextFloat() * 40f + 10f,
            )
        }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        haptics.heartbeat()
        delay(900)
        haptics.heartbeat()
        progress.animateTo(1f, tween(5000, easing = LinearEasing))
    }
    val pulse = rememberInfiniteTransition(label = "heart")
    val heartScale by pulse.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "heartScale",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)),
    ) {
        // P3-14: при Reduce motion конфетти и пульс сердца не анимируются — только финальный экран.
        if (!reducedMotion) Canvas(Modifier.fillMaxSize()) {
            val t = progress.value
            confetti.forEach { c ->
                val local = ((t - c.delay) / (1f - c.delay)).coerceIn(0f, 1f)
                if (local <= 0f) return@forEach
                val y = local * c.speed * size.height * 1.3f - c.size
                if (y > size.height) return@forEach
                val x = c.x * size.width + sin(local * 6f + c.x * 10f) * c.sway
                rotate(degrees = c.spin * local, pivot = Offset(x, y)) {
                    if (nothing) {
                        drawCircle(c.color, radius = c.size / 2.4f, center = Offset(x, y))
                    } else {
                        drawRect(c.color, topLeft = Offset(x - c.size / 2, y - c.size / 2), size = Size(c.size, c.size * 0.6f))
                    }
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("❤️", fontSize = 88.sp, modifier = Modifier.scale(heartScale))
            Spacer(Modifier.height(20.dp))
            DuoHeadline("Теперь вы вместе", color = Color.White, rows = 10)
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (partnerName.isNullOrBlank()) "Ваш общий дом в Duo создан. Добро пожаловать!" else "$partnerName теперь с вами в Duo. Добро пожаловать домой!",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            DuoPrimaryButton(text = "Ура! 🎉", onClick = onFinished)
        }
    }
}

/** Диалог для второго/третьего смартфона одного аккаунта. */
@Composable
fun NewDeviceDialog(
    name: String,
    deviceName: String,
    onMakePrimary: () -> Unit,
    onKeepSecondary: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeepSecondary,
        title = { Text("Привет, ${name.ifBlank { "это снова вы" }}! 👋") },
        text = {
            Text(
                "Сделать этот смартфон ($deviceName) основным для отправки заряда батареи и геолокации партнёру, " +
                    "или оставить дополнительным?\n\nОсновной телефон — тот, что обычно с вами. Изменить выбор можно в профиле.",
            )
        },
        confirmButton = { TextButton(onClick = onMakePrimary) { Text("Сделать основным") } },
        dismissButton = { TextButton(onClick = onKeepSecondary) { Text("Оставить дополнительным") } },
    )
}
