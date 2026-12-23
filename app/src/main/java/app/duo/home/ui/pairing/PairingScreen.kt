package app.duo.home.ui.pairing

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
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.util.InviteCodes

/**
 * Шаг 3: сопряжение пары.
 *
 * v0.8.3 (**изоляция семей**): карточка авто-поиска чужих домов удалена —
 * присоединиться можно только по 4-значному коду приглашения или QR-коду
 * с экрана партнёра. Новые пары друзей не видят другие семьи.
 */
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

            // --- Сопряжение строго по коду или QR (изоляция семей, v0.8.3) ---
            DuoCard(modifier = Modifier.fillMaxWidth()) {
                Text("Присоединиться к дому", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Семьи в Duo изолированы друг от друга: чтобы стать парой, нужен код приглашения или QR-код — случайные дома не показываются.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onScanQr, modifier = Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Сканировать QR-код с экрана партнёра")
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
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

            // --- Создать дом: появится QR и код, партнёр введёт их у себя ---
            DuoCard(modifier = Modifier.fillMaxWidth()) {
                Text("Вы первые?", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Создайте дом — появятся QR и код приглашения. Партнёр введёт код или отсканирует QR у вас на экране, и вы станете парой.",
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

            Spacer(Modifier.height(24.dp))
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
