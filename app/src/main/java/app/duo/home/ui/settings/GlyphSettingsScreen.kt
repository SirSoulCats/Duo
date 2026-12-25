package app.duo.home.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.nothing.DuoGlyphManager
import app.duo.home.core.nothing.GlyphPattern
import app.duo.home.core.designsystem.DuoSwitch

/**
 * «Глифы»: световая подсветка Nothing Phone (3a) Pro — паттерны на уведомления,
 * живой прогресс покупок/таймеров/ETA на кольце камеры. Работает на Glyph SDK;
 * на других устройствах экран показывает статус «недоступно».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlyphSettingsScreen(onBack: () -> Unit, viewModel: GlyphSettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val glyphOn = settings?.glyphEnabled == true
    val deviceOk = DuoGlyphManager.isNothingDevice

    // Статус SDK живёт отдельно: сервис подключается и register() отвечает асинхронно.
    var available by remember { mutableStateOf(DuoGlyphManager.isAvailable()) }
    var registered by remember { mutableStateOf(DuoGlyphManager.isRegistered()) }
    var serviceOk by remember { mutableStateOf(DuoGlyphManager.isServiceConnected()) }
    LaunchedEffect(Unit) {
        while (true) {
            available = DuoGlyphManager.isAvailable()
            registered = DuoGlyphManager.isRegistered()
            serviceOk = DuoGlyphManager.isServiceConnected()
            delay(1_000)
        }
    }

    var progress by remember { mutableFloatStateOf(12f) }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Глифы", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Spacer(Modifier.height(4.dp))

                // ---- Статус ----
                DuoCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DuoLabel("СТАТУС")
                        StatusRow("Устройство Nothing (Android 14+)", deviceOk)
                        StatusRow("Glyph SDK зарегистрирован", registered)
                        StatusRow("Сервис подключён", serviceOk)
                        Text(
                            text = when {
                                available -> "Готово к работе"
                                !deviceOk -> "Нужен Nothing Phone (3a / 3a Pro и др.) с Glyph Interface"
                                !serviceOk -> "Сервис Glyph подключается…"
                                else -> "SDK не зарегистрирован: включите отладку (adb ниже) и нажмите «Повторить регистрацию»"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        )
                        if (deviceOk && serviceOk && !registered) {
                            OutlinedButton(onClick = {
                                DuoGlyphManager.tryRegister()
                                available = DuoGlyphManager.isAvailable()
                                registered = DuoGlyphManager.isRegistered()
                            }) {
                                Text("Повторить регистрацию")
                            }
                        }
                    }
                }

                // ---- Тумблер ----
                DuoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Глифы на уведомления", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Световые паттерны при уведомлениях Duo и живой прогресс покупок, таймеров и «Еду домой» на кольце камеры",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            )
                        }
                        DuoSwitch(
                            checked = glyphOn,
                            enabled = available,
                            onCheckedChange = { v -> viewModel.update { it.copy(glyphEnabled = v) } },
                        )
                    }
                }

                // ---- Тест ----
                if (available) {
                    DuoCard(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            DuoLabel("ТЕСТ (когда тумблер включён)")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                TestButton("Пульс", glyphOn, Modifier.weight(1f)) { DuoGlyphManager.playPattern(GlyphPattern.PULSE) }
                                TestButton("Сердце", glyphOn, Modifier.weight(1f)) { DuoGlyphManager.playPattern(GlyphPattern.HEARTBEAT) }
                                TestButton("Вспышка", glyphOn, Modifier.weight(1f)) { DuoGlyphManager.playPattern(GlyphPattern.FLASH_ALL) }
                            }
                            Text(
                                "Прогресс на кольце: ${progress.toInt()} / ${DuoGlyphManager.LED_COUNT}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Slider(
                                value = progress,
                                onValueChange = { v ->
                                    progress = v
                                    if (glyphOn) DuoGlyphManager.setProgress(v.toInt())
                                },
                                valueRange = 0f..DuoGlyphManager.LED_COUNT.toFloat(),
                                enabled = glyphOn,
                            )
                            // Погасить можно всегда — в т.ч. при выключенном тумблере
                            // (иначе зависшее кольцо нечем было бы потушить, 25.12.2026).
                            OutlinedButton(onClick = { DuoGlyphManager.turnOffAll() }) {
                                Text("Погасить")
                            }
                        }
                    }
                }

                // ---- Справка ----
                DuoCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DuoLabel("ЕСЛИ СВЕТ НЕ ЗАЖИГАЕТСЯ")
                        Text(
                            "Debug-сборка использует тест-ключ Glyph SDK. Разрешите отладку на 48 часов:",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "adb shell settings put global nt_glyph_interface_debug_enable 1",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            "Для релизной сборки нужен настоящий API-ключ Nothing (с targetSdk 36+ — не требуется): раздел «Глифы» в docs/SETUP.md.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✓" else "—", style = MaterialTheme.typography.bodyMedium, color = if (ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        Spacer(Modifier.padding(4.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TestButton(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
