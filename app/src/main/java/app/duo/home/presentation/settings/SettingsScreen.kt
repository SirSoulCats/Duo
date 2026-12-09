package app.duo.home.presentation.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.duo.home.BuildConfig
import app.duo.home.core.design.BackgroundMotif
import app.duo.home.core.design.DuoAvatar
import app.duo.home.core.design.DuoCard
import app.duo.home.core.design.DuoInfoRow
import app.duo.home.core.design.DuoScreenContainer
import app.duo.home.core.design.DuoSectionHeader
import app.duo.home.core.design.rememberDuoHaptics
import app.duo.home.core.theme.DuoTheme
import app.duo.home.presentation.SessionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: SessionState.Ready,
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDevices: () -> Unit,
    onSignOut: () -> Unit
) {
    val haptics = rememberDuoHaptics()
    var confirmSignOut by remember { mutableStateOf(false) }
    val myMember = session.snapshot.memberOf(session.user.uid)
    val displayName = myMember?.displayName?.takeIf { it.isNotBlank() }
        ?: session.user.displayName
        ?: "Дорогой человек"
    val dimens = DuoTheme.dimens

    DuoScreenContainer(
        motif = BackgroundMotif.DUO,
        topBar = {
            TopAppBar(
                title = { Text("Настройки", style = MaterialTheme.typography.titleLarge) },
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
            DuoCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DuoAvatar(
                        initial = displayName,
                        color = Color(myMember?.avatarColorArgb ?: 0xFFC68A5B),
                        size = 48.dp
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = session.user.email ?: "почта не указана",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            DuoSectionHeader(title = "Приложение")
            Spacer(Modifier.height(10.dp))
            DuoCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "Внешний вид и иконка",
                    subtitle = "Тема, палитра, фоновые узоры",
                    onClick = onOpenAppearance
                )
                SettingsRow(
                    icon = Icons.Rounded.PhoneAndroid,
                    title = "Мои устройства",
                    subtitle = "Какой телефон считается основным",
                    onClick = onOpenDevices
                )
            }

            Spacer(Modifier.height(20.dp))
            DuoSectionHeader(title = "О приложении")
            Spacer(Modifier.height(10.dp))
            DuoCard {
                DuoInfoRow(label = "Версия", value = BuildConfig.VERSION_NAME)
                DuoInfoRow(label = "Пакет", value = BuildConfig.APPLICATION_ID)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Duo — приватное семейное приложение для двоих. Данные живут в вашем Firebase-проекте, картинки сжимаются на устройстве, никакой рекламы и платных сервисов.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(20.dp))
            DuoCard(onClick = { confirmSignOut = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Logout,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Выйти из аккаунта",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                text = "Сделано для двоих · ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(28.dp))
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Выйти?") },
            text = { Text("Данные семьи останутся в облаке — вернётесь и всё найдёте на месте.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptics.reject()
                        confirmSignOut = false
                        onSignOut()
                    }
                ) { Text("Выйти") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("Остаться") }
            }
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val haptics = rememberDuoHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = {
                haptics.tap()
                onClick()
            })
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
