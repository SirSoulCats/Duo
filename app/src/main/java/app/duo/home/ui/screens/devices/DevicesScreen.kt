package app.duo.home.ui.screens.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.ui.components.DuoCard
import app.duo.home.ui.components.DuoDot
import app.duo.home.ui.components.DuoPattern
import app.duo.home.ui.components.DuoPill
import app.duo.home.ui.components.DuoScreenContainer
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld

/**
 * «Мои устройства»: какой телефон считается основным, куда летят пуши,
 * и что за устройства есть у партнёра.
 */
@Composable
fun DevicesScreen(
    onBack: () -> Unit,
    viewModel: DevicesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val extended = DuoTheme.extended

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    DuoScreenContainer(
        pattern = DuoPattern.HOME,
        opacity = if (extended.world == DuoWorld.NOTHING) 0.03f else 0.08f,
    ) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 18.dp, end = 18.dp, top = 12.dp, bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Мои устройства", style = MaterialTheme.typography.headlineSmall)
                    }
                }

                item {
                    DuoCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    state.thisDeviceName.ifBlank { "Этот телефон" },
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    state.thisDeviceModel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DuoPill("этот")
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Основной телефон со мной",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    "Только с него отправляются статус и заряд батареи. Пуши приходят на все устройства.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(checked = state.isPrimary, onCheckedChange = viewModel::setPrimary)
                        }
                    }
                }

                item {
                    DuoCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Устройства семьи", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.weight(1f))
                            if (state.cloudEnabled) DuoDot()
                        }
                        Spacer(Modifier.height(8.dp))
                        if (!state.cloudEnabled) {
                            Text(
                                "Список появится, когда подключится Firebase: сейчас видно только это устройство.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (state.familyDevices.isEmpty()) {
                            Text(
                                "Пока никого, кроме тебя. Второй телефон появится здесь после входа в тот же аккаунт.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            state.familyDevices.forEach { device ->
                                FamilyDeviceRow(device)
                            }
                        }
                    }
                }

                item {
                    Text(
                        "По-умному: если телефон больше 6 часов не выходил на связь, Duo сам переключит статус на тот, что активен сейчас.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun FamilyDeviceRow(device: DeviceInfo) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(
                    if (device.isPrimaryForStatus) DuoTheme.extended.indicator
                    else MaterialTheme.colorScheme.outlineVariant
                )
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(device.name.ifBlank { device.model }, style = MaterialTheme.typography.bodyMedium)
            Text(
                device.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (device.isPrimaryForStatus) DuoPill("основной")
    }
}
