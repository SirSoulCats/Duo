package app.duo.home.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.security.SecureWindow
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.LoadingState
import app.duo.home.core.designsystem.SectionTitle
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Экран «Профиль и пара» в настройках. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showStartPicker by remember { mutableStateOf(false) }

    LaunchedEffect(s.message) {
        s.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // 🔒 Профиль и код приглашения: пока мы на экране — окно FLAG_SECURE.
    SecureWindow()

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Профиль и пара", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            val me = s.me
            if (me == null) {
                LoadingState(Modifier.padding(padding))
                return@Scaffold
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
                SectionTitle("Обо мне")
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                    ProfileForm(
                        state = s.form,
                        onName = viewModel::onName,
                        onColor = viewModel::onColor,
                        onBirthDate = viewModel::onBirthDate,
                        onImagePicked = viewModel::onImagePicked,
                        onCameraBitmap = viewModel::onCameraBitmap,
                        onRemoveAvatar = viewModel::removeAvatar,
                        onCropCancelled = viewModel::onCropCancelled,
                        onCropped = viewModel::onCropped,
                    )
                    Spacer(Modifier.height(16.dp))
                    DuoPrimaryButton(
                        text = "Сохранить профиль",
                        onClick = viewModel::saveProfile,
                        enabled = s.formDirty && s.form.canSave,
                        loading = s.form.saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // ---- Партнёр ----
                s.partner?.let { partner ->
                    SectionTitle("Партнёр")
                    DuoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DuoAvatar(name = partner.displayName, avatarBase64 = partner.avatarBase64Webp, colorHex = partner.avatarColorHex, size = 56.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(partner.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (s.myNicknameFromPartner.isNotBlank()) "Называет вас: «${s.myNicknameFromPartner}»" else "Пока не дал(а) вам прозвище",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = s.partnerNickname,
                            onValueChange = viewModel::onPartnerNickname,
                            label = { Text("Как я называю партнёра") },
                            placeholder = { Text("Котик / Зайка / Любимая") },
                            singleLine = true,
                            supportingText = { Text("Прозвище даёте вы — так партнёр будет подписан у вас в карточках и уведомлениях") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(onClick = viewModel::savePartnerNickname, modifier = Modifier.align(Alignment.End)) { Text("Сохранить прозвище") }
                    }
                }

                // ---- Наш дом ----
                s.family?.let { family ->
                    SectionTitle("Наш дом")
                    DuoCard(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = s.familyName,
                            onValueChange = viewModel::onFamilyName,
                            label = { Text("Название дома") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showStartPicker = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp), tint = DuoTheme.style.accent)
                            Spacer(Modifier.width(8.dp))
                            Text(s.relationshipStart?.let { "Вместе с ${Dates.human(Dates.toIso(it))}" } ?: "Дата начала отношений")
                        }
                        Dates.daysTogether(s.relationshipStart?.let(Dates::toIso))?.let { days ->
                            Text(
                                "Уже ${Dates.pluralDays(days)} вместе ❤️",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DuoTheme.style.accent,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = viewModel::saveFamily) { Text("Сохранить") }
                        }
                        Text(
                            "Код приглашения: ${family.inviteCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // ---- Мои устройства ----
                SectionTitle("Мои смартфоны")
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    Text(
                        "Заряд батареи и ETA «Еду домой» отправляет только основной телефон — тот, что с вами.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    val primaryId = me.activeStatusDeviceId.ifBlank { me.primaryDevice?.deviceId.orEmpty() }
                    me.devices.sortedByDescending { it.lastActiveAt }.forEach { device ->
                        val isPrimary = device.deviceId == primaryId
                        val isThis = device.deviceId == s.currentDeviceId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = if (isPrimary) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    buildString {
                                        append(device.name.ifBlank { "Смартфон" })
                                        if (isThis) append(" · этот")
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    buildString {
                                        append(if (isPrimary) "Основной со мной" else "Дополнительный")
                                        if (!isThis && device.name.isNotBlank() && me.devices.count { it.name == device.name } > 1) append(" · похоже, дубль")
                                        if (device.lastActiveAt > 0) append(" · активен ${formatRelative(device.lastActiveAt)}")
                                        if (device.fcmToken.isBlank()) append(" · без push")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { viewModel.makePrimary(device.deviceId) }, enabled = !isPrimary) {
                                Icon(
                                    imageVector = if (isPrimary) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = if (isPrimary) "Основной телефон" else "Сделать основным",
                                    tint = if (isPrimary) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!isThis) {
                                // 🗑 в один тап: старый/неактуальный телефон исчезает из профиля (и из получателей push).
                                IconButton(onClick = { viewModel.removeDevice(device.deviceId) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Удалить устройство «${device.name.ifBlank { "Смартфон" }}»", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                    if (me.devices.isEmpty()) {
                        Text("Устройства появятся после первого входа в сеть.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                    }
                }

                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = viewModel::signOut, modifier = Modifier.fillMaxWidth()) { Text("Выйти из аккаунта") }
            }
        }
    }

    if (showStartPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (s.relationshipStart ?: LocalDate.now()).let(Dates::localDateToUtcMillis),
        )
        DatePickerDialog(
            onDismissRequest = { showStartPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        viewModel.onRelationshipStart(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    showStartPicker = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showStartPicker = false }) { Text("Отмена") } },
        ) { DatePicker(state = pickerState) }
    }
}

private fun formatRelative(millis: Long): String {
    val diff = System.currentTimeMillis() - millis
    val minutes = diff / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 2 -> "только что"
        minutes < 60 -> "$minutes мин назад"
        hours < 24 -> "$hours ч назад"
        days < 7 -> "$days дн назад"
        else -> Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM", Locale("ru")))
    }
}
