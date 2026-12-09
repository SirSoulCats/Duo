package app.duo.home.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.data.model.DeviceInfo
import app.duo.home.presentation.components.CozySection
import app.duo.home.presentation.components.DuoEmptyState
import app.duo.home.presentation.components.DuoErrorState
import app.duo.home.presentation.components.DuoLoadingState
import app.duo.home.presentation.components.DuoScreenContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun DevicesScreen(
    prefs: DuoPreferences,
    onBack: () -> Unit,
    onPrimaryDeviceChange: suspend (Boolean) -> Unit,
    viewModel: DevicesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    DuoScreenContainer(section = CozySection.TASKS, prefs = prefs) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            SettingsHeader(title = "Наши устройства", onBack = onBack)

            SettingsGroup(title = "Мой статус") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Основной телефон со мной",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Заряд батареи и «Еду домой» отправляются только с этого " +
                                "устройства, чтобы телефон на зарядке дома не перебивал статус",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.isPrimaryStatusDevice,
                        onCheckedChange = { checked ->
                            scope.launch { onPrimaryDeviceChange(checked) }
                            viewModel.setPrimaryFlag(checked)
                        }
                    )
                }
            }

            when {
                state.loading -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                ) { DuoLoadingState() }

                state.error != null -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                ) {
                    DuoErrorState(
                        message = state.error.orEmpty(),
                        onRetry = viewModel::retry
                    )
                }

                state.members.isEmpty() -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    DuoEmptyState(
                        title = "Пока только мы вдвоём",
                        description = "Зайдите с другого телефона под тем же аккаунтом — " +
                            "он появится здесь и получит свои пуши."
                    )
                }

                else -> state.members.forEach { member ->
                    SettingsGroup(title = member.name) {
                        member.devices.forEachIndexed { index, device ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant
                                        .copy(alpha = 0.4f)
                                )
                            }
                            DeviceRow(
                                device = device,
                                isActive = device.deviceId == member.activeStatusDeviceId,
                                isThisDevice = device.deviceId == state.thisDeviceId
                            )
                        }
                        if (member.devices.isEmpty()) {
                            Text(
                                text = "Устройства ещё не зарегистрированы",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
            }

            if (state.members.any { member ->
                    member.devices.any { it.deviceId == state.thisDeviceId && member.activeStatusDeviceId != state.thisDeviceId }
                }
            ) {
                TextButton(
                    onClick = viewModel::makeThisDevicePrimary,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Text("Сделать этот телефон основным")
                }
            }

            Text(
                text = "Пуши приходят на ВСЕ активные устройства партнёра. " +
                    "Статусы (заряд, ETA) — только с основного телефона.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DeviceRow(device: DeviceInfo, isActive: Boolean, isThisDevice: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(
                    color = if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
        )
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.deviceName.ifBlank { "Android" },
                style = MaterialTheme.typography.bodyLarge
            )
            val details = buildList {
                if (isThisDevice) add("этот телефон")
                add(if (isActive) "отправляет статусы" else "резервный")
                device.lastActiveAt?.toDate()?.let { add(formatLastActive(it)) }
            }.joinToString(" · ")
            Text(
                text = details,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatLastActive(date: Date): String {
    val formatter = SimpleDateFormat("d MMM, HH:mm", Locale("ru"))
    return "был(а) ${formatter.format(date)}"
}
