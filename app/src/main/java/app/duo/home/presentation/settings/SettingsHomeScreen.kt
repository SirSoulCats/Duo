package app.duo.home.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.duo.home.core.ui.BackgroundSection
import app.duo.home.core.ui.DuoCard
import app.duo.home.core.ui.DuoScreenContainer
import app.duo.home.core.ui.SectionTitle
import app.duo.home.core.ui.SettingsRow

/** Центр настроек: внешний вид, иконка, устройства, аккаунт. */
@Composable
fun SettingsHomeScreen(
    onOpenAppearance: () -> Unit,
    onOpenIcon: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenAccount: () -> Unit,
) {
    DuoScreenContainer(section = BackgroundSection.NEUTRAL) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Настройки", style = MaterialTheme.typography.headlineMedium)

            SectionTitle("Оформление")
            DuoCard {
                SettingsRow(
                    icon = Icons.Filled.Palette,
                    title = "Внешний вид",
                    subtitle = "Тема, палитра, Nothing OS стиль и фоны",
                    trailing = { IconArrow() },
                    onClick = onOpenAppearance,
                )
                SettingsRow(
                    icon = Icons.Filled.Apps,
                    title = "Иконка приложения",
                    subtitle = "Автоматически или любая из 4 иконок",
                    trailing = { IconArrow() },
                    onClick = onOpenIcon,
                )
            }

            SectionTitle("Семья")
            DuoCard {
                SettingsRow(
                    icon = Icons.Filled.Devices,
                    title = "Устройства",
                    subtitle = "Смартфоны, участвующие в синхронизации",
                    trailing = { IconArrow() },
                    onClick = onOpenDevices,
                )
                SettingsRow(
                    icon = Icons.Filled.Person,
                    title = "Аккаунт и семья",
                    subtitle = "Вход, семейный код, синхронизация",
                    trailing = { IconArrow() },
                    onClick = onOpenAccount,
                )
            }
        }
    }
}

@Composable
private fun IconArrow() {
    androidx.compose.material3.Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
