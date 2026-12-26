package app.duo.home.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.DuoTheme

/** Карточка в стиле текущего «мира»: уютная (скругления 20dp, мягкая тень) или Nothing (строгая, тонкая рамка). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DuoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    /** Длинный тап (например, вход в режим удаления). Работает только вместе с [onClick]. */
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = DuoTheme.style
    val shape = RoundedCornerShape(style.cardCorner)
    val border = if (style.nothingMode) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    val elevation = if (style.nothingMode) CardDefaults.cardElevation(0.dp) else CardDefaults.cardElevation(defaultElevation = 1.dp)
    // contentColor задаём явно: contentColorFor() для «пользовательских» цветов фона возвращает чёрный по умолчанию.
    val colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = MaterialTheme.colorScheme.onSurface)

    if (onClick != null && onLongClick != null) {
        Card(
            modifier = modifier.clip(shape).combinedClickable(onClick = onClick, onLongClick = onLongClick),
            shape = shape, colors = colors, elevation = elevation, border = border,
        ) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

/** Главная кнопка действия. В Nothing-режиме — белая на чёрном, иначе — primary. */
@Composable
fun DuoPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    val style = DuoTheme.style
    Button(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        enabled = enabled && !loading,
        shape = if (style.nothingMode) RoundedCornerShape(50) else RoundedCornerShape(style.smallCorner + 4.dp),
        colors = ButtonDefaults.buttonColors(),
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Красная точка статуса Nothing (или акцентная точка палитры). */
@Composable
fun StatusDot(modifier: Modifier = Modifier, active: Boolean = true, size: androidx.compose.ui.unit.Dp = 8.dp) {
    val style = DuoTheme.style
    val color = style.signal
    val alpha by animateFloatAsState(if (active) 1f else 0f, tween(300), label = "dot")
    Box(
        modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

/** Полноэкранное состояние загрузки. */
@Composable
fun LoadingState(modifier: Modifier = Modifier, message: String = "Секундочку…") {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = DuoTheme.style.accent)
        Spacer(Modifier.height(16.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Пустое состояние с эмодзи-иллюстрацией и подсказкой. */
@Suppress("LongParameterList")
@Composable
fun EmptyState(
    emoji: String,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionText: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(emoji, style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(12.dp))
        DuoHeadline(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            DuoPrimaryButton(text = actionText, onClick = onAction)
        }
        if (secondaryActionText != null && onSecondaryAction != null) {
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.OutlinedButton(onClick = onSecondaryAction) { Text(secondaryActionText) }
        }
    }
}

/** Состояние ошибки с кнопкой «Повторить». */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("🫠", style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(12.dp))
        DuoHeadline("Что-то пошло не так", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Spacer(Modifier.height(20.dp))
            DuoPrimaryButton(text = "Попробовать снова", onClick = onRetry)
        }
    }
}

/**
 * Единый переключатель Duo (P2-9): в Nothing-режиме активный трек — инверсия
 * (тёмный трек / светлый кноб), а не цветная заливка; в обычной теме — стандартный M3.
 */
@Composable
fun DuoSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    if (DuoTheme.style.nothingMode) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.onSurface,
                checkedThumbColor = MaterialTheme.colorScheme.surface,
                checkedBorderColor = MaterialTheme.colorScheme.onSurface,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
    } else {
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** D5: радиус кликабельной строки настроек (Nothing — r13); высота строки ≥44dp — за счёт паддингов. */
private const val SETTING_ROW_CORNER_DP = 13

/** Строка настройки: заголовок + подпись + произвольный trailing-элемент. */
@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val clickableModifier = if (onClick != null) {
        Modifier
            .clip(RoundedCornerShape(SETTING_ROW_CORNER_DP.dp))
            .clickable(onClick = onClick)
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.size(12.dp))
            trailing()
        }
    }
}

/** Заголовок секции настроек. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    DuoLabel(
        text = text,
        modifier = modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
        color = DuoTheme.style.accent,
    )
}
