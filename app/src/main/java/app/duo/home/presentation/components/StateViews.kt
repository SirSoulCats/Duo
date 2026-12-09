package app.duo.home.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun DuoLoadingState(
    text: String = "Загружаем…",
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun DuoEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CozyDoodle(modifier = Modifier.size(120.dp))
            Spacer(Modifier.height(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(20.dp))
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
fun DuoErrorState(
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String = "Попробовать снова",
    onRetry: () -> Unit
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Что-то пошло не так",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetry) { Text(retryLabel) }
        }
    }
}

/** Милая иллюстрация для пустых состояний: домик в сердечке. */
@Composable
fun CozyDoodle(modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.primary
    val fill = MaterialTheme.colorScheme.primaryContainer
    val hole = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // мягкое пятно-фон
        drawCircle(
            color = fill.copy(alpha = 0.45f),
            radius = w * 0.42f,
            center = Offset(w * 0.5f, h * 0.52f)
        )
        // сердечко-контур
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.80f)
            cubicTo(w * 0.18f, h * 0.58f, w * 0.24f, h * 0.26f, w * 0.5f, h * 0.44f)
            cubicTo(w * 0.76f, h * 0.26f, w * 0.82f, h * 0.58f, w * 0.5f, h * 0.80f)
        }
        drawPath(
            path,
            color = outline,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
        // домик внутри
        val house = Path().apply {
            moveTo(w * 0.40f, h * 0.55f)
            lineTo(w * 0.50f, h * 0.46f)
            lineTo(w * 0.60f, h * 0.55f)
            lineTo(w * 0.60f, h * 0.64f)
            lineTo(w * 0.40f, h * 0.64f)
            close()
        }
        drawPath(house, color = outline)
        drawCircle(
            color = hole.copy(alpha = 0.9f),
            radius = w * 0.022f,
            center = Offset(w * 0.535f, h * 0.60f)
        )
    }
}

/** Полоска-плейсхолдер, чтобы экраны не «прыгали» при загрузке. */
@Composable
fun DuoInlineLoading(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
    ) {
        androidx.compose.material3.LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary
        )
    }
}
