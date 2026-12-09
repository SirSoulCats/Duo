package app.duo.home.ui.screens.permissions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import app.duo.home.BuildConfig
import app.duo.home.ui.components.DuoCard
import app.duo.home.ui.components.DuoPattern
import app.duo.home.ui.components.DuoPill
import app.duo.home.ui.components.DuoScreenContainer
import app.duo.home.ui.components.DuoSectionHeader
import app.duo.home.ui.theme.DuoTheme
import app.duo.home.ui.theme.DuoWorld

/**
 * Разрешения и доступ — самый «нервный» экран любого приватного APK.
 *
 * Задача этого экрана: объяснить человеческим языком, зачем нужно каждое разрешение,
 * и довести до нужного системного переключателя за 1–2 нажатия. Отдельно — инструкция
 * про **Restricted Settings** (Android 13+ и особенно 14–16): для приложений,
 * установленных не из Google Play, система прячет «Разрешить настройки с ограниченным
 * доступом», без которого не включить Accessibility/Notification Listener.
 */
@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val extended = DuoTheme.extended
    var notificationsGranted by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        )
    }
    var batteryOptimized by remember { mutableStateOf(!isIgnoringBattery(context)) }

    val notificationsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsGranted = granted }

    DuoScreenContainer(
        pattern = DuoPattern.HOME,
        opacity = if (extended.world == DuoWorld.NOTHING) 0.03f else 0.07f,
    ) {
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
                    Text("Разрешения", style = MaterialTheme.typography.headlineSmall)
                }
            }

            item {
                Text(
                    "Duo просит только то, без чего не работают конкретные функции. Всё остальное приложение работает и без них.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ------------------------------------------------ Уведомления
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Уведомления", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Статусы, «подпих», посылки и таймеры",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DuoPill(if (notificationsGranted) "Включено" else "Выключено")
                    }
                    Spacer(Modifier.height(10.dp))
                    if (notificationsGranted) {
                        OutlinedButton(onClick = { openNotificationSettings(context) }) {
                            Text("Настроить каналы и звук")
                        }
                    } else {
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openNotificationSettings(context)
                            }
                        }) {
                            Text("Разрешить уведомления")
                        }
                    }
                }
            }

            // ------------------------------------------------ Батарея
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.BatterySaver,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Не экономить батарею на Duo", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Иначе Android усыпит синхронизацию, и статусы будут приходить с опозданием.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DuoPill(if (batteryOptimized) "Нужно" else "Ок")
                    }
                    Spacer(Modifier.height(10.dp))
                    if (batteryOptimized) {
                        Button(onClick = {
                            askIgnoreBatteryOptimizations(context)
                            batteryOptimized = isIgnoringBattery(context)
                        }) {
                            Text("Разрешить работу в фоне")
                        }
                    } else {
                        Text(
                            "Спасибо! Duo больше не будет «засыпать».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ------------------------------------------------ Restricted Settings
            item { DuoSectionHeader("Доступ с ограничениями (APK не из Play)") }
            item {
                DuoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = extended.indicator,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Как разрешить доступность и чтение уведомлений", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Android 13+ прячет переключатели для приложений, установленных не из Google Play. Это защита от мошенников, но нам она мешает включить полезные функции (снимок по плитке, Essential Key, парсер промокодов).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    StepLine(1, "Нажмите «Открыть настройки приложения» ниже.")
                    StepLine(2, "В правом верхнем углу — три точки ⋮ → «Разрешить настройки с ограниченным доступом».")
                    StepLine(3, "Подтвердите и вернитесь в Duo: переключатели доступности станут активными.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { openAppDetails(context) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Открыть настройки приложения")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { openAccessibilitySettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Настройки доступности")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { openNotificationListenerSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Доступ к уведомлениям")
                    }
                }
            }

            item {
                Text(
                    "Пока доступность не включена, Duo работает полностью — недоступны только снимок по плитке и Essential Key.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StepLine(number: Int, text: String) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            "$number.",
            style = MaterialTheme.typography.bodySmall,
            color = DuoTheme.extended.indicator,
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

// --------------------------------------------------------------------- intents
private fun openAppDetails(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", BuildConfig.APPLICATION_ID, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openAccessibilitySettings(context: Context) {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openNotificationListenerSettings(context: Context) {
    val intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, BuildConfig.APPLICATION_ID)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.M)
private fun askIgnoreBatteryOptimizations(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${BuildConfig.APPLICATION_ID}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun isIgnoringBattery(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val manager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return manager.isIgnoringBatteryOptimizations(context.packageName)
}
