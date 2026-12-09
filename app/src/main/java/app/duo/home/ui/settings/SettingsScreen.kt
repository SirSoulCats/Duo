package app.duo.home.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.duo.home.core.util.BuildInfo
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.SettingRow
import app.duo.home.core.theme.DuoTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDev: () -> Unit,
) {
    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Настройки", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
                    SettingRow(
                        title = "Профиль и пара",
                        subtitle = "Аватарка, имя, прозвище партнёра, дата начала отношений, мои смартфоны",
                        leading = { Icon(Icons.Filled.Favorite, contentDescription = null, tint = DuoTheme.style.accent) },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        onClick = onOpenProfile,
                    )
                    SettingRow(
                        title = "Внешний вид",
                        subtitle = "Тема, палитры, стиль Nothing OS, иконка, фоновые иллюстрации",
                        leading = { Icon(Icons.Filled.Palette, contentDescription = null, tint = DuoTheme.style.accent) },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        onClick = onOpenAppearance,
                    )
                    SettingRow(
                        title = "Разрешения и фон",
                        subtitle = "Уведомления, оптимизация батареи, настройки с ограниченным доступом",
                        leading = { Icon(Icons.Filled.Security, contentDescription = null, tint = DuoTheme.style.accent) },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        onClick = onOpenPermissions,
                    )
                }
                Spacer(Modifier.height(16.dp))
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp)) {
                    SettingRow(
                        title = "Разработчику",
                        subtitle = "Тестовая половинка для проверки с одного телефона, сброс состояния, информация о сборке, последний сбой",
                        leading = { Icon(Icons.Filled.Build, contentDescription = null, tint = DuoTheme.style.accent) },
                        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                        onClick = onOpenDev,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    "Duo · приватное приложение для двоих\n${BuildInfo.summary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}
