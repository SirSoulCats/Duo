package app.duo.home.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.theme.DuoTheme

fun parseHexColor(hex: String?, fallback: Color = Color(0xFFC9825B)): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(fallback)

/**
 * Круглая аватарка: фото из base64 либо инициал на цветном фоне.
 */
@Composable
fun DuoAvatar(
    name: String,
    avatarBase64: String?,
    colorHex: String?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    borderColor: Color? = null,
    /** Толщина рамки. П.4: маркер цвета пары — линия 3dp (единый стиль, включая Nothing). */
    borderWidth: Dp = 2.dp,
) {
    val bg = parseHexColor(colorHex)
    val style = DuoTheme.style
    val shape = CircleShape
    val borderMod = if (borderColor != null) Modifier.border(borderWidth, borderColor, shape) else Modifier
    Box(
        modifier = modifier
            .size(size)
            .then(borderMod)
            .clip(shape)
            .background(if (style.nothingMode) MaterialTheme.colorScheme.surfaceContainerHigh else bg),
        contentAlignment = Alignment.Center,
    ) {
        // Фото декодируется асинхронно (Base64BitmapCache, IO); пока его нет — инициал.
        DuoBase64Image(
            base64 = avatarBase64,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size),
            placeholder = {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♥"
                    Text(
                        text = initial,
                        color = if (style.nothingMode) MaterialTheme.colorScheme.onSurface else Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.42f).sp,
                    )
                }
            },
        )
    }
}

/** Две переплетённые аватарки пары (для шапки дашборда и экрана профиля). */
@Composable
fun PairAvatars(
    meName: String,
    meAvatar: String?,
    meColor: String?,
    partnerName: String?,
    partnerAvatar: String?,
    partnerColor: String?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    val overlap = size * 0.3f
    // П.4: рамка = та же линия 3dp, но замкнутая — цветом участника (единый маркер, Nothing тоже с цветом).
    val meRing = parseHexColor(meColor)
    val partnerRing = partnerColor?.let { parseHexColor(it) } ?: meRing
    Box(modifier = modifier.width(size * 2 - overlap)) {
        DuoAvatar(name = meName, avatarBase64 = meAvatar, colorHex = meColor, size = size, borderColor = meRing, borderWidth = 3.dp)
        if (partnerName != null) {
            DuoAvatar(
                name = partnerName,
                avatarBase64 = partnerAvatar,
                colorHex = partnerColor,
                size = size,
                borderColor = partnerRing,
                borderWidth = 3.dp,
                modifier = Modifier.offset(x = size - overlap),
            )
        } else {
            Box(
                modifier = Modifier
                    .offset(x = size - overlap)
                    .size(size)
                    .border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("?", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
            }
        }
    }
}
