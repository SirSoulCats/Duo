package app.duo.home.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.ui.BackgroundSection
import app.duo.home.core.ui.DuoCard
import app.duo.home.core.ui.DuoScreenContainer
import app.duo.home.core.ui.EmptyState
import app.duo.home.core.ui.LoadingState
import app.duo.home.core.ui.rememberDuoHaptics
import app.duo.home.domain.model.DeviceInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Устройства семьи: кто участвует в синхронизации и какой телефон «основной со мной». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    onBack: () -> Unit,
    viewModel: DevicesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = rememberDuoHaptics()

    DuoScreenContainer(section = BackgroundSection.TASKS) {
        Column(Modifier.fillMaxWidth()) {
            TopAppBar(
                title = { Text("Устройства") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
            )

            when {
                state.loading -> LoadingState()

                !state.signedIn -> EmptyState(
                    icon = Icons.Filled.PhoneAndroid,
                    title = "Пока ни одного устройства",
                    hint = "Войдите в аккаунт — и смартфоны появятся здесь",
                )

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "Основной телефон отвечает за статус и ETA — чтобы смартфон, лежащий дома на зарядке, их не перебивал.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        SectionHeader("Мои устройства")
                        val myDevices = state.self?.devices.orEmpty()
                        if (myDevices.isEmpty()) {
                            OutlinedButton(onClick = { viewModel.refreshDevices() }) {
                                Text("Зарегистрировать это устройство")
                            }
                        } else {
                            myDevices.forEach { device ->
                                DeviceCard(
                                    device = device,
                                    isPrimary = device.deviceId == state.self?.activeStatusDeviceId,
                                    onSetPrimary = {
                                        haptics.confirm()
                                        viewModel.setPrimaryDevice(device.deviceId)
                                    },
                                )
                            }
                        }

                        if (state.partnerDevices.isNotEmpty()) {
                            SectionHeader("Устройства партнёра")
                            state.partnerDevices.forEach { device ->
                                DeviceCard(device = device, isPrimary = false, onSetPrimary = null)
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun DeviceCard(
    device: DeviceInfo,
    isPrimary: Boolean,
    onSetPrimary: (() -> Unit)?,
) {
    DuoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.PhoneAndroid,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        device.name.ifBlank { "Смартфон" },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (isPrimary) {
                        Spacer(Modifier.size(8.dp))
                        AssistChip(
                            onClick = {},
                            label = { Text("Основной со мной") },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
                Text(
                    formatLastActive(device.lastActiveAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onSetPrimary != null && !isPrimary) {
                OutlinedButton(onClick = onSetPrimary) {
                    Text("Сделать основным")
                }
            }
        }
    }
}

private fun formatLastActive(millis: Long?): String {
    if (millis == null || millis <= 0L) return "Активность: недавно"
    val format = SimpleDateFormat("d MMM, HH:mm", Locale("ru"))
    return "Активность: ${format.format(Date(millis))}"
}
