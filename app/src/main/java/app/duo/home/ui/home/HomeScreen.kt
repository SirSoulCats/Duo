package app.duo.home.ui.home

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.LoadingState
import app.duo.home.core.designsystem.PairAvatars
import app.duo.home.core.designsystem.StatusDot
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import app.duo.home.core.util.InviteCodes
import app.duo.home.core.util.QrCodeGenerator
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import java.time.LocalTime

/**
 * Главный экран (Фаза 0): шапка пары, приглашение партнёра (пока дом неполный) и карточка партнёра.
 * В Фазе 1 превратится в полноценный дашборд «Сегодня».
 */
@Composable
fun HomeScreen(onOpenSettings: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        if (state.loading || state.me == null) {
            LoadingState()
            return@DuoScreenContainer
        }
        val me = state.me!!
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PairAvatars(
                    meName = me.displayName,
                    meAvatar = me.avatarBase64Webp,
                    meColor = me.avatarColorHex,
                    partnerName = state.partner?.displayName,
                    partnerAvatar = state.partner?.avatarBase64Webp,
                    partnerColor = state.partner?.avatarColorHex,
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    DuoLabel(greeting())
                    // Если партнёр дал прозвище — встречаем им, иначе именем.
                    DuoHeadline(state.myNickname.ifBlank { me.displayName }, style = MaterialTheme.typography.headlineSmall, rows = 8)
                }
                IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, contentDescription = "Настройки") }
            }
            Spacer(Modifier.height(24.dp))

            val family = state.family
            if (family != null && !family.isComplete) {
                InviteCard(family = family)
                Spacer(Modifier.height(16.dp))
            }

            state.partner?.let { partner ->
                PartnerCard(partner = partner, family = family)
                Spacer(Modifier.height(16.dp))
            }

            family?.let { HomeInfoCard(it) }
            Spacer(Modifier.height(32.dp))
        }
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Доброе утро"
    in 12..17 -> "Добрый день"
    in 18..22 -> "Добрый вечер"
    else -> "Доброй ночи"
}

@Composable
private fun InviteCard(family: Family) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    val style = DuoTheme.style
    val fg = if (style.nothingMode) Color.White else MaterialTheme.colorScheme.onSurface
    val bg = if (style.nothingMode) Color.Black else MaterialTheme.colorScheme.surfaceContainerLowest
    val payload = remember(family.id, family.inviteCode) { InviteCodes.buildQrPayload(family.id, family.inviteCode) }
    val sizePx = with(density) { 220.dp.roundToPx() }
    val qr = remember(payload, fg, bg) {
        QrCodeGenerator.encode(payload, sizePx, fg.toArgb(), bg.toArgb(), dotStyle = true).asImageBitmap()
    }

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
            Image(bitmap = qr, contentDescription = "QR-код приглашения", modifier = Modifier.size(220.dp))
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

@Composable
private fun PartnerCard(partner: Member, family: Family?) {
    DuoCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DuoAvatar(
                name = partner.displayName,
                avatarBase64 = partner.avatarBase64Webp,
                colorHex = partner.avatarColorHex,
                size = 56.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val title = partner.customNicknameByPartner.ifBlank { partner.displayName }
                Text(title, style = MaterialTheme.typography.titleMedium)
                val device = partner.primaryDevice
                Text(
                    text = if (device != null) "Основной телефон: ${device.name}" else "Устройства ещё не зарегистрированы",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                partner.birthDate?.let {
                    Text("🎂 ${Dates.human(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val days = Dates.daysTogether(family?.relationshipStartDate)
        if (days != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Вместе уже ${Dates.pluralDays(days)} ❤️",
                style = MaterialTheme.typography.bodyMedium,
                color = DuoTheme.style.accent,
            )
        }
    }
}

@Composable
private fun HomeInfoCard(family: Family) {
    DuoCard(modifier = Modifier.fillMaxWidth()) {
        Text(family.familyName, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (family.isComplete) "Дом собран: вас двое. Дашборд «Сегодня», задачи, покупки и остальные разделы появятся в следующих обновлениях." else "Пока вы здесь одни. Приглашение выше ждёт партнёра.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
