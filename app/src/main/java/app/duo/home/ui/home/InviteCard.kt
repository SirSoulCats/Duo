package app.duo.home.ui.home

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.StatusDot
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.InviteCodes
import app.duo.home.core.designsystem.Base64BitmapCache
import app.duo.home.core.designsystem.rememberCachedBitmap
import app.duo.home.core.util.QrCodeGenerator
import app.duo.home.data.model.Family

/** Карточка «Ждём партнёра»: QR + 4-значный код, пока дом неполный. */
@Composable
fun InviteCard(family: Family) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val style = DuoTheme.style
    val fg = if (style.nothingMode) Color.White else MaterialTheme.colorScheme.onSurface
    val bg = MaterialTheme.colorScheme.surfaceContainerLowest
    val payload = remember(family.id, family.inviteCode) { InviteCodes.buildQrPayload(family.id, family.inviteCode) }
    val sizePx = with(density) { 220.dp.roundToPx() }
    // QR рисуется в фоне (ZXing + Canvas ≈ 10–30 мс) и живёт в общем кэше картинок — композиция не блокируется.
    val qrKey = remember(payload, fg, bg, sizePx) { Base64BitmapCache.keyOf("qr:$payload:$sizePx:${fg.toArgb()}:${bg.toArgb()}") }
    val qr = rememberCachedBitmap(qrKey) { QrCodeGenerator.encode(payload, sizePx, fg.toArgb(), bg.toArgb(), dotStyle = true).asImageBitmap() }

    DuoCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot()
            Spacer(Modifier.width(8.dp))
            Text("Ждём партнёра", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Покажите этот QR партнёру или назовите код. Как только партнёр войдёт в Duo, он увидит приглашение и сам.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(style.smallCorner))
                .background(bg)
                .padding(12.dp),
        ) {
            if (qr != null) Image(bitmap = qr, contentDescription = "QR-код приглашения", modifier = Modifier.size(220.dp))
            else Box(Modifier.size(220.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = family.inviteCode.toCharArray().joinToString(" "),
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 6.sp,
                color = style.accent,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(family.inviteCode)) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Копировать", maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            }
            OutlinedButton(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "Присоединяйся к нашему дому в Duo ❤️ Код: ${family.inviteCode}\n$payload")
                    }
                    context.startActivity(Intent.createChooser(send, "Отправить приглашение"))
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Отправить", maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            }
        }
    }
}

