package app.duo.home.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld
import app.duo.home.ui.theme.NothingColors

/**
 * Карточка Duo: скруглённая и тёплая в Cozy-мире, строгая с обводкой — в Nothing.
 * Тень мягкая, но заметная: карточки должны «пружинить», а не сливаться с фоном.
 */
@Composable
fun DuoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val extended = DuoTheme.extended
    val clickable = if (onClick != null) Modifier.clickable { onClick() } else Modifier

    Card(
        modifier = modifier.fillMaxWidth().then(clickable),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = extended.cardSurface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (extended.world == DuoWorld.NOTHING) 0.dp else 1.dp,
        ),
        border = if (extended.world == DuoWorld.NOTHING) {
            BorderStroke(1.dp, NothingColors.outline)
        } else {
            null
        },
    ) {
        Column(modifier = Modifier.padding(18.dp), content = content)
    }
}

/** Заголовок раздела: «Дела на сегодня», «Ближайшее». */
@Composable
fun DuoSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (DuoTheme.extended.world == DuoWorld.NOTHING) title.uppercase() else title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing?.invoke()
    }
}

/** Строка настройки: иконка, заголовок, подпись, справа — контрол. */
@Composable
fun DuoSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val clickable = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickable)
            .padding(horizontal = 4.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DuoIconBubble(icon)
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

/** Круглая «пузырьковая» иконка — фирменный элемент Cozy-мира. */
@Composable
fun DuoIconBubble(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    background: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(if (DuoTheme.extended.world == DuoWorld.NOTHING) MaterialTheme.shapes.small else CircleShape)
            .background(if (DuoTheme.extended.world == DuoWorld.NOTHING) NothingColors.card else background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Маленькая точка-индикатор (в Nothing — красная, в Cozy — акцентная). */
@Composable
fun DuoDot(color: Color = DuoTheme.extended.indicator, size: Int = 6) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color)
    )
}

/** Плашка-бейдж: «Партнёр рядом», «Новое», «Скоро». */
@Composable
fun DuoPill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        modifier = modifier,
        shape = if (DuoTheme.extended.world == DuoWorld.NOTHING) MaterialTheme.shapes.extraSmall
        else CircleShape,
        color = container,
        contentColor = content,
        border = if (DuoTheme.extended.world == DuoWorld.NOTHING) {
            BorderStroke(1.dp, NothingColors.outlineStrong)
        } else null,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Заглушка «здесь пока пусто» — с милой иконкой и подсказкой, без грусти. */
@Composable
fun DuoEmptyState(
    emoji: String,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
}
