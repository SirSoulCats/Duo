package app.duo.home.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.designsystem.DuoSwitch

/**
 * Разрешения, нужные Duo для работы в фоне, и инструкция по обходу Restricted Settings
 * (Android 13–16 для APK не из Google Play).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onBack: () -> Unit, viewModel: PermissionsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val calendarLog by viewModel.calendarLogEnabled.collectAsStateWithLifecycle()
    var calendarGranted by remember { mutableStateOf(hasCalendarPermission(context)) }
    val calendarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        calendarGranted = hasCalendarPermission(context)
        viewModel.setCalendarLog(calendarGranted)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var batteryIgnored by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    // Единый хаб (замечание 23.12): статус службы спец. возможностей — той же, что
    // нужны аппаратной кнопке и плитке «QR посылки».
    var accessibilityGranted by remember { mutableStateOf(app.duo.home.quick.DuoHardwareKeyService.isEnabled(context)) }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsGranted = hasNotificationPermission(context)
    }

    // Промо из уведомлений и СМС
    val promoFromSms by viewModel.promoFromSms.collectAsStateWithLifecycle()
    val promoFromNotifications by viewModel.promoFromNotifications.collectAsStateWithLifecycle()
    val parcelFromNotifications by viewModel.parcelFromNotifications.collectAsStateWithLifecycle()
    // Ключ Gemini для ИИ-функций
    val geminiKey by viewModel.geminiApiKey.collectAsStateWithLifecycle()
    var geminiHelp by remember { mutableStateOf(false) }
    var smsGranted by remember { mutableStateOf(hasSmsPermission(context)) }
    var listenerGranted by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        smsGranted = hasSmsPermission(context)
        if (smsGranted) viewModel.setPromoFromSms(true)
    }

    // Обновляем статусы, когда возвращаемся из системных настроек
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = hasNotificationPermission(context)
                batteryIgnored = isIgnoringBatteryOptimizations(context)
                calendarGranted = hasCalendarPermission(context)
                smsGranted = hasSmsPermission(context)
                listenerGranted = isNotificationListenerEnabled(context)
                accessibilityGranted = app.duo.home.quick.DuoHardwareKeyService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DuoScreenContainer(kind = BackgroundKind.FINANCE) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Разрешения и фон", style = MaterialTheme.typography.titleLarge, rows = 8) },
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
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
            ) {
            var advanced by rememberSaveable { mutableStateOf(false) }
                PermissionCard(
                    title = "Уведомления",
                    granted = notificationsGranted,
                    description = "Чтобы видеть статусы партнёра, посылки и напоминания. Каналы разделены — на Nothing Phone к каждому можно привязать свой Glyph-паттерн.",
                    actionText = if (notificationsGranted) "Настроить каналы" else "Разрешить",
                    onAction = {
                        if (!notificationsGranted && Build.VERSION.SDK_INT >= 33) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    },
                )
                Spacer(Modifier.height(12.dp))
                // Единый хаб разрешений (замечание 23.12): всё, что просит Duo, — сюда
                // и с живым статусом; включённая, но «висящая» служба тоже видна.
                PermissionCard(
                    title = "Служба спец. возможностей",
                    granted = accessibilityGranted,
                    description = "Нужна аппаратной кнопке Duo и плитке «QR посылки» (снимок экрана с кодом). Duo читает нажатия и делает скриншот только по вашему действию.",
                    actionText = if (accessibilityGranted) "Включена — открыть" else "Открыть настройки",
                    onAction = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                )
                Spacer(Modifier.height(12.dp))
                PermissionCard(
                    title = "Без ограничений батареи",
                    granted = batteryIgnored,
                    description = "Чтобы заряд и статус «Еду домой» доходили до партнёра вовремя, а синхронизация не засыпала.",
                    actionText = if (batteryIgnored) "Готово" else "Отключить оптимизацию",
                    onAction = {
                        if (!batteryIgnored) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                                )
                            }.onFailure {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    },
                )
                Spacer(Modifier.height(12.dp))
                PermissionCard(
                    title = "Слушатель уведомлений (доступ)",
                    granted = listenerGranted,
                    description = "Системный доступ: Duo видит тексты пушей других приложений. Сам сбор включается тумблерами ниже — доступ только открывает дверь, ничего не собирает само по себе. Обработка только на телефоне. Сначала Android 13–16 для APK потребует «Разрешить настройки с ограниченным доступом» (инструкция ниже).",
                    actionText = if (listenerGranted) "Включён — открыть" else "Выдать доступ",
                    onAction = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                )
                Spacer(Modifier.height(12.dp))
                DuoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Промокоды из уведомлений", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (listenerGranted) "Находит промокоды в пушах и сам сохраняет их в список. Выключите — и слушатель будет игнорироваться, даже если доступ в Android выдан."
                                else "Сначала выдайте доступ слушателя карточкой выше, иначе собирать нечего.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        DuoSwitch(
                            checked = promoFromNotifications,
                            onCheckedChange = { on -> viewModel.setPromoFromNotifications(on) },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Посылки из уведомлений", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (listenerGranted) "Только от известных сервисов доставки и маркетплейсов (Ozon, Wildberries, СДЭК, Boxberry…), и только при явных признаках посылки: трек, код пункта выдачи или «прибыла». Уведомление придёт только о прибытии."
                                else "Сначала выдайте доступ слушателя карточкой выше, иначе собирать нечего.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        DuoSwitch(
                            checked = parcelFromNotifications,
                            onCheckedChange = { on -> viewModel.setParcelFromNotifications(on) },
                        )
                    }
                }
                // Онбординг после сохранения ключа (замечание 22.12): где искать кнопки ИИ.
                if (geminiHelp) {
                    AlertDialog(
                        onDismissRequest = { geminiHelp = false },
                        title = { Text("✨ Gemini включён") },
                        text = {
                            Text(
                                "🎤 Диктовка задач — микрофон в заголовке задачи и в окне «Быстро добавить»: говорите, Duo сделает заголовок и дату.\n\n" +
                                    "🔗 Автосортировка ссылок — срабатывает сама после «Поделиться → Duo» (ручная кнопка-сортировщик убрана).\n\n" +
                                    "Чат-режима нет — Gemini работает только этой диктовкой и автосортировкой.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = { geminiHelp = false }) { Text("Понятно") }
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                DuoCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Настройки с ограниченным доступом", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Duo установлен из APK, а не из Google Play, поэтому Android 13–16 по умолчанию блокирует доступ к специальным возможностям и чтению уведомлений (они понадобятся для авто-парсера промокодов и кнопки Essential Key).\n\nРазблокировать можно в 2 клика:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Step(1, "Нажмите кнопку ниже — откроется страница «О приложении».")
                    Step(2, "В правом верхнем углу нажмите ⋮ и выберите «Разрешить настройки с ограниченным доступом». Подтвердите блокировкой экрана.")
                    Step(3, "Вернитесь в Duo — нужные переключатели станут доступны.")
                    Spacer(Modifier.height(12.dp))
                    DuoPrimaryButton(
                        text = "Открыть «О приложении»",
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Если пункта в меню нет — значит, ограничение уже снято или не требуется на вашей прошивке.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                // P2-7: редкие/специфичные разрешения — за одной кнопкой «Расширенное» (2 тапа).
                TextButton(onClick = { advanced = !advanced }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (advanced) "Скрыть расширенное ▴" else "Расширенное ▾",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (advanced) {
                    Spacer(Modifier.height(12.dp))
                    DuoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Задачи → календарь", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Задачи со сроком появляются событиями в вашем основном Google Календаре на этом телефоне (на день или на время — с напоминанием за 30 минут), перенос срока двигает событие, а закрытая задача становится «✅ название». Только на этом устройстве." +
                                        if (calendarLog && !calendarGranted) " Сейчас разрешение на календарь не выдано — без него не работает." else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            DuoSwitch(
                                checked = calendarLog,
                                onCheckedChange = { on ->
                                    if (!on) viewModel.setCalendarLog(false)
                                    else if (calendarGranted) viewModel.setCalendarLog(true)
                                    else calendarLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DuoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("СМС от магазинов", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Промокоды и трек-номера посылок из входящих СМС Duo разбирает и сохраняет автоматически. Читаются только входящие, локально." +
                                        if (promoFromSms && !smsGranted) " Сейчас разрешение на СМС не выдано — без него не работает." else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            DuoSwitch(
                                checked = promoFromSms,
                                onCheckedChange = { on ->
                                    if (!on) viewModel.setPromoFromSms(false)
                                    else if (smsGranted) viewModel.setPromoFromSms(true)
                                    else smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DuoCard(modifier = Modifier.fillMaxWidth()) {
                        Text("ИИ-функции (Gemini)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Умный голосовой ввод и автосортировка ссылок при «Поделиться». Ключ бесплатный, без карты: aistudio.google.com/apikey — он хранится только на этом устройстве и наружу не уходит. Без ключа ИИ-функции молча выключены. Важно про бесплатный тариф: Google может использовать содержимое запросов для улучшения своих продуктов (кроме EEA/Швейцарии/Великобритании) — не диктуйте и не вставляйте секреты.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        var keyDraft by remember(geminiKey) { mutableStateOf(geminiKey) }
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = { keyDraft = it },
                            label = { Text("API-ключ Gemini") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                            trailingIcon = {
                                if (geminiKey.isNotBlank()) Icon(Icons.Filled.CheckCircle, contentDescription = "Ключ задан", tint = DuoTheme.style.accent)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DuoPrimaryButton(
                                text = if (geminiKey.isBlank()) "Сохранить ключ" else "Обновить ключ",
                                onClick = {
                                    viewModel.saveGeminiKey(keyDraft)
                                    if (keyDraft.isNotBlank()) geminiHelp = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (geminiKey.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = { viewModel.saveGeminiKey(""); keyDraft = "" }) { Text("Очистить") }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (geminiKey.isNotBlank()) "Ключ задан ✓ — ИИ включён" else "Ключ не задан — ИИ выключен",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (geminiKey.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Где кнопки: 🎤 микрофон — в заголовке задачи и в окне «Быстро добавить» (диктовка → задача с датой); " +
                                    "🔗 автосортировка ссылок — сама после «Поделиться → Duo».",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(title: String, granted: Boolean, description: String, actionText: String, onAction: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (granted) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onAction, enabled = !(granted && actionText == "Готово")) { Text(actionText) }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text("$n.", style = MaterialTheme.typography.bodyMedium, color = DuoTheme.style.accent)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun hasCalendarPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

private fun hasSmsPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

private fun isNotificationListenerEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
