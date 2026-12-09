package app.duo.home.presentation.devices

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.design.DuoCard
import app.duo.home.core.design.DuoChoiceChip
import app.duo.home.core.design.DuoInfoRow
import app.duo.home.core.design.DuoScreenContainer
import app.duo.home.core.design.DuoSectionHeader
import app.duo.home.core.design.rememberDuoHaptics
import app.duo.home.core.theme.DuoTheme
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.presentation.SessionState
import app.duo.home.presentation.common.Labels

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    session: SessionState.Ready,
    onBack: () -> Unit,
    viewModel: DevicesViewModel = hiltViewModel()
) {
    val haptics = rememberDuoHaptics()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val myMember = session.snapshot.memberOf(session.user.uid)
    val devices = myMember?.devices.orEmpty().sortedByDescending { it.lastActiveAt }
    val dimens = DuoTheme.dimens

    DuoScreenContainer(
        motif = BackgroundMotif.DUO,
        topBar = {
            TopAppBar(
                title = { Text("Мои устройства", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBack,
                            contentDescription = "Назад",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { padding: PaddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dimens.screenPadding)
        ) {
            Text(
                text = "Уведомления приходят на все ваши телефоны, а статус «Еду домой» и заряд — только с основного. Так телефон, лежащий дома на зарядке, не перебьёт реальный статус.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))

            if (devices.isEmpty()) {
                DuoCard {
                    Text(
                        text = "Пока не видно ни одного телефона",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Как только приложение подключится к облаку, устройство появится в списке.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                devices.forEach { device ->
                    DeviceCard(
                        device = device,
                        isCurrent = device.deviceId == viewModel.currentDeviceId
                    ) {
                        haptics.confirm()
                        viewModel.makePrimary(
                            uid = session.user.uid,
                            familyId = session.snapshot.family.id,
                            deviceId = device.deviceId
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(Modifier.height(18.dp))
            DuoSectionHeader(title = "Вторая половинка")
            Spacer(Modifier.height(10.dp))
            val partnerDevices = session.snapshot.partnerOf(session.user.uid)?.devices.orEmpty()
            DuoCard {
                if (partnerDevices.isEmpty()) {
                    Text(
                        text = "У партнёра пока нет подключённых телефонов.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    partnerDevices.forEach { device ->
                        DuoInfoRow(
                            label = device.deviceName,
                            value = Labels.relativeTime(device.lastActiveAt),
                            leadingIcon = Icons.Rounded.PhoneAndroid
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = "Всего устройств в семье: ${devices.size + partnerDevices.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DeviceCard(
    device: DeviceInfo,
    isCurrent: Boolean,
    onMakePrimary: () -> Unit
) {
    DuoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = device.deviceName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isCurrent) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "· это устройство",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Был в сети ${Labels.relativeTime(device.lastActiveAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (device.isPrimaryForStatus) {
                DuoChoiceChip(text = "Основной", selected = true, onClick = {})
            }
        }
        if (!device.isPrimaryForStatus) {
            Spacer(Modifier.height(12.dp))
            DuoChoiceChip(
                text = "Сделать основным",
                selected = false,
                onClick = onMakePrimary
            )
        }
    }
}
