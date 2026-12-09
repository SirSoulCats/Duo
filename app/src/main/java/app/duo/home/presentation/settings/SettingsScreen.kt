package app.duo.home.presentation.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.duo.home.core.datastore.AppIconChoice
import app.duo.home.core.datastore.DuoPreferences
import app.duo.home.core.theme.ThemeMode
import app.duo.home.presentation.auth.AuthUiState
import app.duo.home.presentation.components.CozySection
import app.duo.home.presentation.components.DuoScreenContainer

@Composable
fun SettingsScreen(
    prefs: DuoPreferences,
    authState: AuthUiState,
    onOpenAppearance: () -> Unit,
    onOpenIcons: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenPermissions: () -> Unit,
    onSignOut: () -> Unit
) {
    DuoScreenContainer(section = CozySection.FINANCE, prefs = prefs) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Настройки",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp, top = 28.dp, bottom = 16.dp)
            )

            SettingsCard {
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "Внешний вид",
                    subtitle = themeSummary(prefs),
                    onClick = onOpenAppearance
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Image,
                    title = "Иконка приложения",
                    subtitle = iconSummary(prefs),
                    onClick = onOpenIcons
                )
            }

            Spacer(Modifier.height(12.dp))

            SettingsCard {
                SettingsRow(
                    icon = Icons.Rounded.Devices,
                    title = "Наши устройства",
                    subtitle = "Телефоны, синхронизация, основной телефон",
                    onClick = onOpenDevices
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Shield,
                    title = "Разрешения",
                    subtitle = "Уведомления, батарея, особый доступ",
                    onClick = onOpenPermissions
                )
            }

            Spacer(Modifier.height(12.dp))

            SettingsCard {
                SettingsRow(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    title = "Выйти из аккаунта",
                    subtitle = "Данные семьи останутся в облаке",
                    onClick = onSignOut,
                    danger = true
                )
            }

            Spacer(Modifier.height(24.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Duo · версия 0.1.0 (Фаза 0)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val userId = authState.userId
                if (userId != null) {
                    Text(
                        text = "аккаунт: ${userId.take(8)}…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    danger: Boolean = false
) {
    val contentColor = if (danger) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (danger) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = contentColor)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!danger) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun themeSummary(prefs: DuoPreferences): String {
    if (prefs.nothingOsMode) return "Стиль Nothing OS · AMOLED"
    val mode = when (prefs.themeMode) {
        ThemeMode.SYSTEM -> "Системная"
        ThemeMode.LIGHT -> "Светлая"
        ThemeMode.DARK -> "Тёмная"
        ThemeMode.AMOLED -> "AMOLED Black"
    }
    return "$mode · ${prefs.preset.label}"
}

@Composable
internal fun iconSummary(prefs: DuoPreferences): String = when (prefs.iconChoice) {
    AppIconChoice.AUTO -> "Автоматически под тему"
    AppIconChoice.LIGHT -> "Светлая уютная"
    AppIconChoice.DARK -> "Тёмная уютная"
    AppIconChoice.NOTHING -> "Nothing OS"
    AppIconChoice.COZY -> "Символичная"
}
