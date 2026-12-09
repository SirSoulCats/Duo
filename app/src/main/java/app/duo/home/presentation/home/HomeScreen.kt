package app.duo.home.presentation.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.model.Member
import app.duo.home.presentation.auth.AuthUiState
import app.duo.home.presentation.components.CozySection
import app.duo.home.presentation.components.DuoEmptyState
import app.duo.home.presentation.components.DuoErrorState
import app.duo.home.presentation.components.DuoLoadingState
import app.duo.home.presentation.components.DuoScreenContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    prefs: DuoPreferences,
    authState: AuthUiState,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    DuoScreenContainer(section = CozySection.DASHBOARD, prefs = prefs) {
        Column(modifier = Modifier.fillMaxSize()) {
            HomeHeader(
                nothingMode = prefs.nothingOsMode,
                onOpenSettings = onOpenSettings
            )
            when (val s = state) {
                is MembersUiState.Loading -> DuoLoadingState()
                is MembersUiState.Error -> DuoErrorState(
                    message = s.message,
                    onRetry = {
                        haptics.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                        )
                        viewModel.retry()
                    }
                )
                is MembersUiState.Success -> {
                    if (s.members.isEmpty()) {
                        DuoEmptyState(
                            title = "Ещё никого рядом",
                            description = "Поделитесь кодом семьи со второй половинкой — " +
                                "и Duo станет вашим общим домом."
                        )
                    } else {
                        MembersContent(
                            prefs = prefs,
                            familyId = s.familyId,
                            members = s.members,
                            currentUserId = authState.userId
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(nothingMode: Boolean, onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 12.dp, top = 28.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Привет!",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (nothingMode) "NOTHING OS MODE" else "Только для нас двоих",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = "Настройки")
        }
    }
}

@Composable
private fun MembersContent(
    prefs: DuoPreferences,
    familyId: String,
    members: List<Member>,
    currentUserId: String?
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        visible = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, bottom = 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { FamilyCodeCard(familyId = familyId, nothingMode = prefs.nothingOsMode) }
        item {
            Text(
                text = "Наши телефоны",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 8.dp, start = 8.dp)
            )
        }
        items(members.size) { index ->
            val member = members[index]
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 })
            ) {
                MemberCard(member = member, isMe = member.userId == currentUserId)
            }
        }
        item {
            NextPhaseCard(nothingMode = prefs.nothingOsMode)
        }
    }
}

@Composable
private fun FamilyCodeCard(familyId: String, nothingMode: Boolean) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "Код семьи",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = familyId,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Передайте его второй половинке, чтобы она зашла с того же кода.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun MemberCard(member: Member, isMe: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            color = if (member.avatarColor != 0L) Color(member.avatarColor)
                            else MaterialTheme.colorScheme.primary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = member.name.firstOrNull()?.uppercase() ?: "?",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Spacer(Modifier.size(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMe) "${member.name} (я)" else member.name,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (member.devices.isEmpty()) "Устройства подключаются…"
                        else "Устройств: ${member.devices.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isMe) {
                    AssistChip(onClick = {}, label = { Text("этот аккаунт") })
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    member.devices.forEach { device ->
                        DeviceRow(
                            device = device,
                            activeDeviceId = member.activeStatusDeviceId
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(device: DeviceInfo, activeDeviceId: String?) {
    val isActive = device.deviceId == activeDeviceId
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(
                    color = if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
        )
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.deviceName.ifBlank { "Android" },
                style = MaterialTheme.typography.bodyLarge
            )
            val lastActive = device.lastActiveAt?.toDate()
            if (lastActive != null) {
                Text(
                    text = "Был(а) в сети: ${formatDate(lastActive)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (isActive) {
            Text(
                text = "статус",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun NextPhaseCard(nothingMode: Boolean) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Row(modifier = Modifier.padding(18.dp)) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.size(12.dp))
            Column {
                Text(
                    text = "Дальше",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "Дашборд «Сегодня» с задачами, ужином и посылками " +
                        "появится в следующей фазе. Фундамент уже готов: темы, иконки, " +
                        "фоны, семья и синхронизация.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}

private fun formatDate(date: Date): String =
    SimpleDateFormat("d MMM, HH:mm", Locale("ru")).format(date)
