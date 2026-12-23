package app.duo.home.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.LoadingState
import app.duo.home.data.preferences.NotificationSettings
import app.duo.home.quick.DuoHardwareKeyService
import app.duo.home.quick.QuickAction
import app.duo.home.core.designsystem.DuoSwitch

/**
 * «Уведомления и забота»: тихие часы, заряд батареи для партнёра, уведомления о статусах,
 * прямые push-и, быстрые действия (плитки, виджет, аппаратная кнопка).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareSettingsScreen(onBack: () -> Unit, viewModel: CareSettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Уведомления и забота", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            val s = settings
            if (s == null) {
                LoadingState(modifier = Modifier.padding(padding))
                return@Scaffold
            }
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ---------------- Тихие часы
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    ToggleRow("Тихие часы", "Ночью обычные уведомления приходят беззвучно, без вибрации", s.quietEnabled) { v -> viewModel.update { it.copy(quietEnabled = v) } }
                    if (s.quietEnabled) {
                        Spacer(Modifier.height(8.dp))
                        TimeRow("С", s.quietFromMinutes) { m -> viewModel.update { it.copy(quietFromMinutes = m) } }
                        TimeRow("До", s.quietToMinutes) { m -> viewModel.update { it.copy(quietToMinutes = m) } }
                        Spacer(Modifier.height(4.dp))
                        ToggleRow("Срочное пробивается", "«Подпихнуть» и срочные «тыки» приходят со звуком даже ночью", s.urgentBreaksThrough) { v -> viewModel.update { it.copy(urgentBreaksThrough = v) } }
                        Text(
                            "Напоминания о платежах и так не приходят с 22:00 до 9:00. Режим «В магазине» и кулинарные таймеры тихими часами не приглушаются.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                // ---------------- Батарея и статусы
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    DuoLabel("Забота")
                    Spacer(Modifier.height(6.dp))
                    ToggleRow("Делиться зарядом", "Партнёр видит 🔋 % рядом с моим статусом — только с основного телефона (обновляется при открытии и раз в 15 минут)", s.shareBattery) { v -> viewModel.update { it.copy(shareBattery = v) } }
                    ToggleRow("«Телефон садится»", "Когда заряд ≤ ${NotificationSettings.LOW_BATTERY_THRESHOLD}% не на зарядке — партнёру придёт уведомление (раз в день)", s.lowBatteryAlerts && s.shareBattery, enabled = s.shareBattery) { v -> viewModel.update { it.copy(lowBatteryAlerts = v) } }
                    ToggleRow("Любая смена статуса", "Уведомлять не только о «Еду домой», но и о других статусах партнёра", s.statusChangeAlerts) { v -> viewModel.update { it.copy(statusChangeAlerts = v) } }
                    ToggleRow(
                        "Спрашивать, кто выполнил",
                        "При закрытии задачи Duo спросит, на кого её назначить: на отметившего (по умолчанию), на партнёра или «вместе». Без переключателя задача сразу достаётся отметившему",
                        s.completionOwnerAsk,
                    ) { v -> viewModel.update { it.copy(completionOwnerAsk = v) } }
                }

                // ---------------- Push
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    DuoLabel("Мгновенная доставка")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (viewModel.pushConfigured) "✅ Прямые push-уведомления включены: «тыки», «подпихивания», «еду домой» и «телефон садится» будят телефон партнёра сразу, даже если Duo закрыт."
                        else "⚠️ В этой сборке нет ключа для прямых push-уведомлений. Пока приложение закрыто, события доходят с фоновой проверкой — до 15 минут. Как включить: docs/SETUP.md → «Cloud Messaging».",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                // ---------------- Быстрые действия
                DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                    DuoLabel("Быстрые действия")
                    Spacer(Modifier.height(6.dp))
                    Text("Плитки в шторке", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Потяните шторку → карандаш → добавьте 4 плитки Duo: «Статус», «Быстро добавить», «Захват буфера» и «QR посылки» (снимок экрана через спец. возможности).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    ToggleRow(
                        "Долгое удержание громкости",
                        "Зажать кнопку громкости на 0,6 с — откроется быстрая шторка Duo поверх любого приложения (в «Режиме готовки» кнопки по-прежнему листают шаги)",
                        s.volumeLongPressQuickAdd,
                    ) { v -> viewModel.update { it.copy(volumeLongPressQuickAdd = v) } }
                    Spacer(Modifier.height(10.dp))
                    Text("Виджет", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Долгое нажатие на рабочий стол → Виджеты → Duo. Универсальный виджет 2.0: 4 вкладки (📅 Сегодня · 🏠 Дом: покупки и рецепты · ✅ Задачи · ❤️ Сводка с партнёром), отметки прямо на виджете, 4 скина (Cozy, Magic Glass, Warm Paper, Nothing Dot-Matrix) и ползунок прозрачности — всё в «Ещё → Настройка виджета». Работает и на экране блокировки.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Аппаратная кнопка (экспериментально)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Назначьте физическую клавишу на быстрое действие — например, Essential Key на Nothing Phone (3a), если прошивка передаёт её нажатия приложениям, или кнопку громкости. Нужна служба специальных возможностей Duo.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    val serviceOn = DuoHardwareKeyService.isEnabled(context)
                    val learning = DuoHardwareKeyService.learning
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                !serviceOn -> "Служба выключена"
                                learning -> "Нажмите клавишу…"
                                s.hardwareKeyCode == 0 -> "Клавиша не назначена"
                                else -> "Клавиша: ${DuoHardwareKeyService.keyName(s.hardwareKeyCode)}"
                            },
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        )
                        if (!serviceOn) {
                            TextButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }) { Text("Включить") }
                        } else {
                            TextButton(onClick = { DuoHardwareKeyService.learning = true }) { Text(if (s.hardwareKeyCode == 0) "Назначить" else "Сменить") }
                            if (s.hardwareKeyCode != 0) TextButton(onClick = { viewModel.update { it.copy(hardwareKeyCode = 0) } }) { Text("Сбросить") }
                        }
                    }
                    if (serviceOn && s.hardwareKeyCode != 0) {
                        Spacer(Modifier.height(4.dp))
                        Text("Действие", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickAction.entries.forEach { a ->
                                FilterChip(selected = s.hardwareKeyAction == a.id, onClick = { viewModel.update { it.copy(hardwareKeyAction = a.id) } }, label = { Text(a.title, maxLines = 1) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        DuoSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Время в минутах от полуночи с шагом 30 минут — без системного TimePicker, одной строкой. */
@Composable
private fun TimeRow(label: String, minutes: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(32.dp))
        OutlinedButton(onClick = { onChange((minutes - 30 + 24 * 60) % (24 * 60)) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("−30") }
        Text(NotificationSettings.label(minutes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp))
        OutlinedButton(onClick = { onChange((minutes + 30) % (24 * 60)) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("+30") }
    }
}
