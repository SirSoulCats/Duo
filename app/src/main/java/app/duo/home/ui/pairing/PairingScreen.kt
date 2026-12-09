package app.duo.home.ui.pairing

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.StatusDot
import app.duo.home.core.util.InviteCodes

/** Шаг 3: сопряжение пары. */
@Composable
fun PairingScreen(
    pendingJoin: InviteCodes.JoinPayload?,
    onPendingJoinConsumed: () -> Unit,
    onScanQr: () -> Unit,
    scannedPayload: String?,
    onScannedConsumed: () -> Unit,
    viewModel: PairingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(pendingJoin) {
        if (pendingJoin != null) {
            viewModel.joinFromPayload(pendingJoin)
            onPendingJoinConsumed()
        }
    }
    LaunchedEffect(scannedPayload) {
        if (scannedPayload != null) {
            viewModel.onScannedRaw(scannedPayload)
            onScannedConsumed()
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it)
            viewModel.clearError()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    DuoHeadline("Ваш дом в Duo")
                    Text(
                        "Осталось найти друг друга ❤️",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = viewModel::signOut) { Icon(Icons.Filled.Logout, contentDescription = "Выйти из аккаунта") }
            }
            Spacer(Modifier.height(20.dp))

            // --- Авто-обнаружение ---
            DuoCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(active = state.openFamilies.isNotEmpty())
                    Spacer(Modifier.width(8.dp))
                    Text("Поиск пространства партнёра", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = viewModel::discover, enabled = !state.discovering) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Обновить")
                    }
                }
                when {
                    state.discovering -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Ищем, не создал ли партнёр дом раньше вас…", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.discoveryError != null -> Text(
                        "Не удалось проверить: ${state.discoveryError}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    state.openFamilies.isEmpty() -> Text(
                        "Пока никто не ждёт. Если вы первые — создайте дом ниже, а партнёр найдёт его автоматически.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    else -> state.openFamilies.forEach { open ->
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DuoAvatar(
                                name = open.founder?.displayName ?: "?",
                                avatarBase64 = open.founder?.avatarBase64Webp,
                                colorHex = open.founder?.avatarColorHex,
                                size = 56.dp,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Найдено пространство Duo от ${open.founder?.displayName ?: "партнёра"} ❤️",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    "«${open.family.familyName}» · ждёт второго участника",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        DuoPrimaryButton(
                            text = "Присоединиться в 1 клик",
                            onClick = { viewModel.joinOpenFamily(open) },
                            loading = state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // --- Альтернативы: QR и код ---
            DuoCard(modifier = Modifier.fillMaxWidth()) {
                Text("Или по приглашению", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onScanQr, modifier = Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Сканировать QR-код с экрана партнёра")
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = state.codeInput,
                        onValueChange = viewModel::onCodeInput,
                        label = { Text("4-значный код") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                    DuoPrimaryButton(
                        text = "Войти",
                        onClick = viewModel::joinByCode,
                        enabled = state.canJoinByCode,
                        loading = state.busy,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // --- Создать дом ---
            AnimatedVisibility(visible = !state.discovering) {
                DuoCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Вы первые?", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Создайте дом — появится QR и код, а партнёр увидит приглашение автоматически.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = state.familyName,
                        onValueChange = viewModel::onFamilyName,
                        label = { Text("Название дома") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    DuoPrimaryButton(
                        text = "Создать наш дом в Duo",
                        onClick = viewModel::createHome,
                        loading = state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
            Text(
                "Duo создан для двоих: в доме может быть только два участника.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(24.dp))
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(16.dp),
        )
    }
}
