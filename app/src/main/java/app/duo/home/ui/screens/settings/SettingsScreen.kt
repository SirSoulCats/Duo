package app.duo.home.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.BuildConfig
import app.duo.home.ui.AppViewModel
import app.duo.home.ui.components.DuoCard
import app.duo.home.ui.components.DuoDot
import app.duo.home.ui.components.DuoPattern
import app.duo.home.ui.components.DuoPill
import app.duo.home.ui.components.DuoScreenContainer
import app.duo.home.ui.components.DuoSettingsRow
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld
import app.duo.home.util.FirebaseStatus

/**
 * Настройки Duo: три «настоящих» раздела Фазы 0 — оформление, устройства, разрешения —
 * и карточка состояния. Всё кликабельное ведёт на рабочий экран, никаких «скоро».
 */
@Composable
fun SettingsScreen(
    appViewModel: AppViewModel,
    onOpenAppearance: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val appearance by appViewModel.appearance.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val extended = DuoTheme.extended
    val isNothingDevice = Build.MANUFACTURER.equals("Nothing", ignoreCase = true)

    DuoScreenContainer(
        pattern = DuoPattern.HOME,
        opacity = if (extended.world == DuoWorld.NOTHING) 0.03f
        else appearance.effectivePatternAlpha(extended.isAmoled),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 18.dp, end = 18.dp, top = 28.dp, bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text("Настройки", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (isNothingDevice) "Nothing Phone · её экосистема"
                            else "Уютный Duo для двоих",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        DuoPill(if (appearance.nothingMode) "Nothing OS" else "Cozy")
                    }
                }
            }

            // ------------------------------------------------ Внешний вид
            item {
                DuoCard {
                    DuoSettingsRow(
                        icon = Icons.Rounded.Palette,
                        title = "Оформление и иконка",
                        subtitle = buildString {
                            append(if (appearance.nothingMode) "Стиль Nothing OS" else appearance.themeMode.title)
                            appearance.palette?.let { append(" · ").append(it.title) }
                            append(" · иконка: ").append(appearance.appIcon.title.lowercase())
                        },
                        onClick = onOpenAppearance,
                        trailing = { DuoDot() },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DuoSettingsRow(
                        icon = Icons.Rounded.Devices,
                        title = "Мои устройства",
                        subtitle = "Основной телефон со мной, пуши на все устройства",
                        onClick = onOpenDevices,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DuoSettingsRow(
                        icon = Icons.Rounded.Lock,
                        title = "Разрешения и доступ",
                        subtitle = "Уведомления, доступность, батарея, restricted settings",
                        onClick = onOpenPermissions,
                    )
                }
            }

            // ------------------------------------------------ Состояние
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = if (FirebaseStatus.isConfigured(context)) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Синхронизация", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.weight(1f))
                        DuoPill(
                            if (FirebaseStatus.isConfigured(context)) "Включена" else "Офлайн",
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (FirebaseStatus.isConfigured(context)) {
                            "Firebase подключён: статусы, задачи и списки летают между телефонами, офлайн-кэш включён."
                        } else {
                            FirebaseStatus.NOT_CONFIGURED_HINT
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ------------------------------------------------ О приложении
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Duo", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Версия ${BuildConfig.VERSION_NAME} · ${Build.MODEL}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DuoPill("для двоих")
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Приватное приложение: никакой аналитики и рекламы. Данные семьи хранятся только в вашем Firebase-проекте и на телефоне.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
