package app.duo.home.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.design.DuoAvatar
import app.duo.home.core.design.DuoCard
import app.duo.home.core.design.DuoChoiceChip
import app.duo.home.core.design.DuoInfoRow
import app.duo.home.core.design.DuoScreenContainer
import app.duo.home.core.design.DuoSectionHeader
import app.duo.home.core.design.rememberDuoHaptics
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.FamilyMember
import app.duo.home.domain.model.ThemeMode
import app.duo.home.presentation.SessionState
import app.duo.home.presentation.common.Labels
import kotlinx.coroutines.launch

/**
 * Главный экран «Сегодня» — пока в объёме Фазы 0: показывает, кто вы, вашу семью,
 * как выглядит Duo и что появится дальше. Остальные карточки приедут в Фазе 1.
 */
@Composable
fun HomeScreen(
    session: SessionState.Ready,
    settings: AppearanceSettings,
    bottomBar: @Composable () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSection: (String) -> Unit
) {
    val haptics = rememberDuoHaptics()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val myMember = session.snapshot.memberOf(session.user.uid)
    val partner = session.snapshot.partnerOf(session.user.uid)
    val inviteCode = session.snapshot.family.inviteCode
    val displayName = myMember?.displayName?.takeIf { it.isNotBlank() }
        ?: session.user.displayName?.takeIf { it.isNotBlank() }
        ?: "Дорогой человек"

    fun copyCode() {
        clipboard.setText(AnnotatedString(inviteCode))
        haptics.confirm()
        scope.launch {
            snackbarHostState.showSnackbar("Код скопирован — отправьте его любимому человеку")
        }
    }

    DuoScreenContainer(
        motif = BackgroundMotif.HOME,
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { padding: PaddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Labels.greeting(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                DuoAvatar(
                    initial = displayName,
                    color = Color(myMember?.avatarColorArgb ?: 0xFFC68A5B),
                    size = 44.dp
                )
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Настройки",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // --- вторая половинка ---------------------------------------------
            DuoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DuoAvatar(
                        initial = partner?.displayName ?: "?",
                        color = MaterialTheme.colorScheme.tertiary,
                        size = 44.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = partner?.displayName ?: "Вторая половинка",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (partner == null) {
                                "Ещё не подключилась — ждём по коду"
                            } else {
                                val devices = partner.devices
                                if (devices.isEmpty()) {
                                    "Телефон ещё не зарегистрирован"
                                } else {
                                    "Устройств в семье: ${devices.size}"
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Код для второй половинки",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = inviteCode,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { copyCode() }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Скопировать код",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // --- как выглядит Duo ---------------------------------------------
            DuoSectionHeader(title = "Как выглядит Duo")
            Spacer(Modifier.height(10.dp))
            DuoCard {
                DuoInfoRow(label = "Тема", value = Labels.themeMode(settings.themeMode))
                DuoInfoRow(
                    label = "Палитра",
                    value = if (settings.nothingMode) {
                        "Nothing OS"
                    } else {
                        Labels.palette(settings.paletteId)
                    },
                    leadingIcon = Icons.Rounded.Palette
                )
                DuoInfoRow(
                    label = "Иконка",
                    value = Labels.icon(settings.resolveIcon(isSystemDarkPreview(settings))),
                    leadingIcon = Icons.Rounded.PhoneAndroid
                )
                DuoInfoRow(
                    label = "Фоновый узор",
                    value = if (settings.cozyBackgroundEnabled) {
                        "${(settings.cozyBackgroundAlpha * 100).toInt()} %"
                    } else {
                        "выключен"
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DuoChoiceChip(
                        text = "Настроить",
                        selected = true,
                        onClick = {
                            haptics.tap()
                            onOpenAppearance()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DuoChoiceChip(
                        text = "Устройства",
                        selected = false,
                        onClick = {
                            haptics.tap()
                            onOpenDevices()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // --- семья ---------------------------------------------------------
            DuoSectionHeader(title = "Наша семья")
            Spacer(Modifier.height(10.dp))
            DuoCard {
                session.snapshot.members.forEach { member ->
                    MemberRow(member = member, isMe = member.uid == session.user.uid)
                    Spacer(Modifier.height(10.dp))
                }
                if (session.snapshot.members.size < 2) {
                    Text(
                        text = "Ждём вторую половинку. Как только она подключится, здесь станет теплее.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // --- что дальше -----------------------------------------------------
            DuoSectionHeader(title = "Дальше будет")
            Spacer(Modifier.height(10.dp))
            UpcomingCard(
                title = "Задачи и дела",
                phase = "2",
                description = "Приоритеты, ротация «чья очередь» и вежливый «подпихнуть».",
                onClick = { onOpenSection("tasks") }
            )
            Spacer(Modifier.height(10.dp))
            UpcomingCard(
                title = "Покупки и холодильник",
                phase = "3",
                description = "Список, который синхронизируется за секунду, и режим «В магазине».",
                onClick = { onOpenSection("shopping") }
            )
            Spacer(Modifier.height(10.dp))
            UpcomingCard(
                title = "Рецепты и меню",
                phase = "4",
                description = "Импорт по ссылке, таймеры из шагов и план ужинов на неделю.",
                onClick = { onOpenSection("recipes") }
            )
            Spacer(Modifier.height(10.dp))
            UpcomingCard(
                title = "Деньги и чеки",
                phase = "5",
                description = "Расходы 50/50, сканер QR чеков ФНС, ЖКХ и счётчики.",
                onClick = { onOpenSection("finance") }
            )
            Spacer(Modifier.height(10.dp))
            UpcomingCard(
                title = "Статусы и Nothing-экосистема",
                phase = "6",
                description = "«Еду домой» с ETA, виджет 4×2, плитки в шторке и Essential Key.",
                onClick = { /* появится в Фазе 6 */ }
            )

            Spacer(Modifier.height(28.dp))
            Text(
                text = "Duo · сделано с любовью для двоих",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MemberRow(member: FamilyMember, isMe: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        DuoAvatar(
            initial = member.displayName,
            color = Color(member.avatarColorArgb),
            size = 38.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = member.displayName + if (isMe) " · это вы" else "",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (member.devices.isEmpty()) {
                    "Телефон пока не привязан"
                } else {
                    member.devices.joinToString(", ") { it.deviceName }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UpcomingCard(
    title: String,
    phase: String,
    description: String,
    onClick: () -> Unit
) {
    DuoCard(onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            BoxPhase(phase)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BoxPhase(phase: String) {
    Text(
        text = "Фаза $phase",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .padding(start = 8.dp)
    )
}

/** Для предпросмотра иконки в карточке: системная тема не важна. */
private fun isSystemDarkPreview(settings: AppearanceSettings): Boolean =
    settings.themeMode == ThemeMode.DARK || settings.themeMode == ThemeMode.AMOLED
