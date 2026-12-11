package app.duo.home.vpn

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.SectionTitle
import app.duo.home.core.designsystem.SettingRow
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.vpn.VpnDiagnostics
import app.duo.home.vpn.masque.MasqueTunnel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Вкладка «VPN» нижней навигации: круглая Power Button, 3 режима, быстрый диплинк Telegram,
 * подбор обхода за 3 секунды, карточка Split Tunneling и «Живая диагностика».
 * Работает в обеих темах (Cozy M3 и Nothing OS) — все компоненты из designsystem.
 */
@Composable
fun VpnScreen(
    contentPadding: PaddingValues,
    viewModel: VpnViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingStart by viewModel.pendingStart.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Системное согласие VpnService.prepare → (выдали) → старт DuoVpnService
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) viewModel.startVpn() else viewModel.consumeStartRequest()
    }
    LaunchedEffect(pendingStart) {
        if (!pendingStart) return@LaunchedEffect
        val consent = VpnService.prepare(context)
        if (consent == null) viewModel.startVpn() else consentLauncher.launch(consent)
    }

    // Честные замеры через движки — при открытии и при включении VPN
    LaunchedEffect(state.runtime.enabled) {
        if (state.runtime.enabled) viewModel.runDiagnostics()
    }

    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(12.dp))
            DuoHeadline("VPN", modifier = Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(4.dp))

            PowerCard(state = state, onToggle = { viewModel.toggleVpn() })

            // ------------------------------------------- MASQUE: второй транспорт
            val masque by viewModel.masqueStatus.collectAsState()
            val masqueWanted = MasqueTunnel.isWanted(context)
            SectionTitle("Обход чёрных дыр")
            DuoCard(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                SettingRow(
                    title = "🛡 WARP MASQUE (H2/TCP)",
                    subtitle = masqueSubtitle(masque, masqueWanted),
                    onClick = { viewModel.toggleMasque() },
                    trailing = {
                        Switch(
                            checked = masqueWanted,
                            onCheckedChange = { viewModel.toggleMasque() },
                        )
                    },
                )
            }

            // --------------------------------------------------3 режима
            SectionTitle("Режим работы")
            DuoCard(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                VpnMode.entries.forEach { mode ->
                    val selected = state.mode == mode
                    SettingRow(
                        title = "${mode.emoji} ${mode.title}",
                        subtitle = mode.subtitle,
                        trailing = {
                            Icon(
                                if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) DuoTheme.style.accent else MaterialTheme.colorScheme.outlineVariant,
                            )
                        },
                        onClick = { viewModel.selectMode(mode) },
                    )
                }
            }
            if (state.mode == VpnMode.FAMILY && state.sharedStatus != null) {
                Text(
                    state.sharedStatus.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }

            // -------------------------------------------------- быстрые действия
            SectionTitle("Быстрые действия")
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DuoPrimaryButton(
                    text = "Подключить прокси в Telegram (1 клик)",
                    icon = Icons.Default.Send,
                    onClick = { openTelegramSocks(context) },
                    modifier = Modifier.fillMaxWidth(),
                )
                DuoPrimaryButton(
                    text = if (state.probing) "Замеряю отклик…" else "🔧 Подобрать обход (3 сек)",
                    onClick = { viewModel.autoPick() },
                    enabled = !state.probing,
                    loading = state.probing,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.probeStatus?.let { status ->
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.probeResults.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        state.probeResults.forEach { probe ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(
                                    probe.strategy.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    probe.latencyMs?.let { "$it мс" } ?: "нет отклика",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (probe.latencyMs != null) DuoTheme.style.accent
                                    else MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }

            // -------------------------------------------------- split tunneling
            SectionTitle("Split Tunneling")
            DuoCard(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                EXCLUDED_APPS.forEach { (emoji, title, pkg) ->
                    SettingRow(
                        title = "$emoji  $title",
                        subtitle = pkg,
                        trailing = {
                            Text(
                                "мимо VPN",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        },
                    )
                }
            }
            Text(
                "Эти приложения всегда ходят в сеть напрямую: банки, маркетплейсы, Яндекс, Госуслуги и само Duo — " +
                    "без перехвата и без смены маршрута.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )

            // -------------------------------------------------- WARP-сканер
            SectionTitle("WARP-сканер")
            DuoCard(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                state.warpStatus?.let { status ->
                    val blocked = status.contains("UDP заблокирован")
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (blocked) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                state.warpEndpoints.forEach { endpoint ->
                    Text(
                        "${endpoint.ip}:${endpoint.port} — ${endpoint.latencyMs} мс",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp),
                    )
                }
                DuoPrimaryButton(
                    text = if (state.warpScanning) "Сканирую эндпоинты…" else "🔍 Найти быстрые WARP-эндпоинты",
                    onClick = { viewModel.scanWarp() },
                    enabled = !state.warpScanning,
                    loading = state.warpScanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            // -------------------------------------------------- живая диагностика
            SectionTitle("Живая диагностика")
            DuoCard(
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                if (!state.runtime.enabled) {
                    // Движки не запущены — серый статус вместо красных/зелёных замеров
                    Text(
                        "VPN выключен",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                } else if (state.diagnosticsRunning && state.diagnostics.isEmpty()) {
                    Text(
                        "Меряю отклик через движки…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                state.diagnostics.forEach { ping ->
                    // Серый — VPN выключен (не ошибка); красный — живой VPN, но молчит; акцент — живой пинг
                    val color = when {
                        ping.inactive -> MaterialTheme.colorScheme.outline
                        ping.latencyMs != null -> DuoTheme.style.accent
                        else -> MaterialTheme.colorScheme.error
                    }
                    SettingRow(
                        title = "${ping.emoji} ${ping.label}",
                        subtitle = ping.host,
                        trailing = {
                            Text(
                                text = when {
                                    ping.inactive -> "—"
                                    ping.latencyMs != null -> "${ping.latencyMs} мс"
                                    else -> "✗"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = color,
                            )
                        },
                    )
                }
                // Blockcheck >40 КБ: пинг не видит заморозку ТСПУ после ~16–33 КБ —
                // качаем страницу через движок (2 пробы, худший вердикт)
                if (state.runtime.enabled) {
                    TextButton(
                        onClick = { viewModel.runBlockcheck() },
                        enabled = !state.blockcheckRunning,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(
                            if (state.blockcheckRunning) {
                                "Проверяю скачивание >40 КБ…"
                            } else {
                                "🔍 Blockcheck (>40 КБ)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                state.blockcheck.forEach { r ->
                    val color = when {
                        r.ok -> DuoTheme.style.accent
                        r.rank >= 11 -> MaterialTheme.colorScheme.outline
                        else -> MaterialTheme.colorScheme.error
                    }
                    SettingRow(
                        title = "${r.emoji} ${r.label}",
                        subtitle = if (r.detail.isNotEmpty()) r.detail else "скачивание через движок",
                        trailing = {
                            Text(
                                r.verdict,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = color,
                            )
                        },
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                SessionStats(state = state)

                if (state.runtime.log.isNotEmpty()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        state.runtime.log.take(8).forEach { line ->
                            Text(
                                line,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    TextButton(
                        onClick = { viewModel.runDiagnostics() },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text("🔄 Обновить замеры", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    TextButton(
                        onClick = { viewModel.runDiagnostics() },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text("🔄 Замерить отклик", style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Одноклик-самодиагностика: сквозной self-test + копирование отчёта в буфер
                Button(
                    onClick = {
                        scope.launch { VpnDiagnostics.runAndCopyDiagnostics(context) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("📋 Скопировать лог самодиагностики", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

// ================================================================ Power Button

/** Подпись тумблера MASQUE: что сейчас происходит с H2-туннелем. */
private fun masqueSubtitle(st: MasqueTunnel.Status, wanted: Boolean): String = when {
    !wanted -> "Выключен. Обходит блокировки Telegram/Meta по H2-TCP, когда прямые SYN уходят в никуда"
    st.state == MasqueTunnel.State.UP ->
        "Поднят ${st.endpoint} · туннельный IP ${st.tunnelV4} · пакеты ↑${st.packetsOut}/↓${st.packetsIn}"
    st.state == MasqueTunnel.State.RECONNECTING ->
        "Реконнект #${st.reconnects}: ${st.lastError}"
    st.state == MasqueTunnel.State.REGISTERING ->
        "Регистрация WARP: ${st.phase.ifEmpty { "…" }}"
    st.state == MasqueTunnel.State.CONNECTING -> "Подключение…"
    else -> "Включён — поднимется при старте VPN"
}

@Composable
private fun PowerCard(state: VpnUiState, onToggle: () -> Unit) {
    val accent = DuoTheme.style.accent
    val active = state.runtime.enabled
    val infinite = rememberInfiniteTransition(label = "vpnPower")
    val pulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1_100), RepeatMode.Reverse),
        label = "vpnPulse",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) accent else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(400),
        label = "vpnBorder",
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(400),
        label = "vpnIcon",
    )

    DuoCard(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .scale(if (active) pulse else 1f)
                    .clip(CircleShape)
                    .background(
                        if (active) accent.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                    )
                    .border(width = 3.dp, color = borderColor, shape = CircleShape)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.VpnLock,
                    contentDescription = if (active) "Выключить VPN" else "Включить VPN",
                    modifier = Modifier.size(56.dp),
                    tint = iconTint,
                )
            }
            Spacer(Modifier.height(16.dp))
            // Тумблер: активен → «Выключить • Активно XX:YY» (тикает раз в секунду), иначе → «Включить»
            val startedAt = state.runtime.startedAt
            var uptimeTick by remember(startedAt, active) { mutableStateOf(0) }
            LaunchedEffect(startedAt, active) {
                while (active) {
                    delay(1_000)
                    uptimeTick++
                }
            }
            val uptime = remember(startedAt, uptimeTick) {
                val seconds = if (startedAt > 0) {
                    (System.currentTimeMillis() - startedAt) / 1_000 + uptimeTick
                } else {
                    0L
                }
                if (seconds >= 3_600) {
                    "%d:%02d:%02d".format(seconds / 3_600, (seconds % 3_600) / 60, seconds % 60)
                } else {
                    "%02d:%02d".format(seconds / 60, seconds % 60)
                }
            }
            Text(
                text = if (active) "Выключить • Активно $uptime" else "Включить",
                style = MaterialTheme.typography.titleLarge,
                color = if (active) accent else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (active) {
                    "Защита активна · Telegram, YouTube, Instagram, Discord доступны"
                } else {
                    "Нажмите, чтобы включить семейный обход"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ================================================================ статистика и лог

@Composable
private fun SessionStats(state: VpnUiState) {
    val accent = DuoTheme.style.accent
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                "Прокачано",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                formatBytes(state.bytes),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Text(
                "QUIC отброшен · DNS перенаправлен",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${state.runtime.quicDropped} · ${state.runtime.dnsForwarded}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Text(
                "TG-сессий · проходов обхода",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${state.runtime.tgBridges} · ${state.runtime.dpiConnections}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            "Стратегия: ${state.strategy.title}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ================================================================ прочее

/** Диплинк Telegram: SOCKS5-прокси Duo уже слушает `127.0.0.1:10808`. */
private fun openTelegramSocks(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("tg://socks?server=127.0.0.1&port=10808"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure {
            VpnRuntime.log("Telegram не установлен или не открыл SOCKS-настройки")
            Toast.makeText(context, "Telegram не установлен", Toast.LENGTH_SHORT).show()
        }
}

private fun formatBytes(value: Long): String = when {
    value < 1_024 -> "$value Б"
    value < 1_024 * 1_024 -> "${value / 1_024} КБ"
    else -> "%.1f МБ".format(value / 1_024.0 / 1_024.0)
}

/** Приложения, которые всегда идут мимо VPN (список из DuoVpnService.DISALLOWED_PACKAGES). */
private val EXCLUDED_APPS = listOf(
    Triple("🏦", "Сбербанк", "ru.sberbankmobile"),
    Triple("💳", "Т-Банк", "com.idamob.tinkoff.android"),
    Triple("🏦", "ВТБ", "ru.vtb24.mobapp"),
    Triple("🏦", "Альфа-Банк", "ru.alfabank.mobile"),
    Triple("🛒", "Ozon", "ru.ozon.app.android"),
    Triple("🛍️", "Wildberries", "com.wildberries"),
    Triple("🧭", "Яндекс · Браузер / Поиск / Go", "com.yandex.browser, ru.yandex.searchplugin, ru.yandex.taxi"),
    Triple("🏛", "Госуслуги", "ru.gosuslugi.android"),
    Triple("🏠", "Duo (само приложение)", "app.duo.home · app.duo.home.debug"),
)
