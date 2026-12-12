package app.duo.home.vpn

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.security.FamilyCrypto
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.UserRepository
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.engine.ProbeResult
import app.duo.home.vpn.masque.MasqueTunnel
import app.duo.home.vpn.warp.WarpEndpointScanner
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Состояние экрана «VPN». */
data class VpnUiState(
    val mode: VpnMode = VpnMode.SMART,
    val strategy: BypassStrategy = BypassStrategy.TLS_RECORD_SPLIT,
    val runtime: VpnRuntimeState = VpnRuntimeState(),
    val bytes: Long = 0L,
    val familyId: String? = null,
    val probing: Boolean = false,
    val probeResults: List<ProbeResult> = emptyList(),
    val probeStatus: String? = null,
    val diagnostics: List<PingResult> = emptyList(),
    val diagnosticsRunning: Boolean = false,
    val blockcheck: List<BlockcheckResult> = emptyList(),
    val blockcheckRunning: Boolean = false,
    val shared: FamilyVpnConfig? = null,
    val sharedStatus: String? = null,
    val warpScanning: Boolean = false,
    val warpStatus: String? = null,
    val warpEndpoints: List<WarpEndpointScanner.Endpoint> = emptyList(),
)

/**
 * Логика раздела «VPN»: режимы, системный старт/стоп, диагностика, подбор обхода
 * и «Семейный ключ» — общий конфиг в `families/{familyId}/vpn/sharedConfig`,
 * зашифрованный существующим [FamilyCrypto] (AES-256-GCM).
 */
@HiltViewModel
class VpnViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val users: UserRepository,
    private val crypto: FamilyCrypto,
    private val db: FirebaseFirestore,
    private val localState: LocalStatePreferences,
) : ViewModel() {

    private data class LocalSel(val mode: VpnMode, val strategy: BypassStrategy)

    private data class Extra(
        val probing: Boolean = false,
        val probeResults: List<ProbeResult> = emptyList(),
        val probeStatus: String? = null,
        val diagnostics: List<PingResult> = emptyList(),
        val diagnosticsRunning: Boolean = false,
        val blockcheck: List<BlockcheckResult> = emptyList(),
        val blockcheckRunning: Boolean = false,
        val shared: FamilyVpnConfig? = null,
        val sharedStatus: String? = null,
        val warpScanning: Boolean = false,
        val warpStatus: String? = null,
        val warpEndpoints: List<WarpEndpointScanner.Endpoint> = emptyList(),
    )

    private val local = MutableStateFlow(LocalSel(VpnMode.SMART, BypassStrategy.TLS_RECORD_SPLIT))
    private val extra = MutableStateFlow(Extra())

    @Volatile private var familyId: String? = null
    private var loadedFamily: String? = null

    /** Запрос системного согласия: UI показывает `VpnService.prepare` и запускает сервис. */
    val pendingStart: StateFlow<Boolean> = VpnRuntime.pendingStart

    /** Живое состояние «VPN включён»: сервис пишет в VpnRuntime, дублируется в DataStore. */
    val isRunning: StateFlow<Boolean> = VpnRuntime.state
        .map { it.enabled }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VpnRuntime.state.value.enabled)

    val uiState: StateFlow<VpnUiState> = combine(
        users.observeMe(),
        VpnRuntime.state,
        local,
        extra,
        VpnRuntime.bytes,
    ) { me, runtime, sel, ex, bytes ->
        VpnUiState(
            mode = sel.mode,
            strategy = sel.strategy,
            runtime = runtime,
            bytes = bytes,
            familyId = me?.familyId?.takeIf { it.isNotBlank() },
            probing = ex.probing,
            probeResults = ex.probeResults,
            probeStatus = ex.probeStatus,
            diagnostics = ex.diagnostics,
            diagnosticsRunning = ex.diagnosticsRunning,
            blockcheck = ex.blockcheck,
            blockcheckRunning = ex.blockcheckRunning,
            shared = ex.shared,
            sharedStatus = ex.sharedStatus,
            warpScanning = ex.warpScanning,
            warpStatus = ex.warpStatus,
            warpEndpoints = ex.warpEndpoints,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), VpnUiState())

    init {
        viewModelScope.launch {
            users.observeMe().collect { me ->
                val fid = me?.familyId?.takeIf { it.isNotBlank() }
                familyId = fid
                if (fid != null && loadedFamily != fid) {
                    loadedFamily = fid
                    loadShared(fid)
                }
            }
        }
        // Зеркалим состояние в DataStore: переживает рестарт процесса и поднимает UI мгновенно
        viewModelScope.launch {
            VpnRuntime.state.collect { st -> localState.setVpnRunning(st.enabled) }
        }
    }

    // ------------------------------------------------------------ режимы

    fun selectMode(mode: VpnMode) {
        local.update { it.copy(mode = mode) }
        if (mode == VpnMode.FAMILY) {
            // Сначала читаем конфиг партнёра — не затираем его своим до загрузки
            loadShared(familyId ?: return)
        } else {
            pushShared()
        }
    }

    fun selectStrategy(strategy: BypassStrategy) {
        local.update { it.copy(strategy = strategy) }
        pushShared()
    }

    // ------------------------------------------------------------ старт / стоп

    fun requestStart() = VpnRuntime.requestStart()

    fun consumeStartRequest() = VpnRuntime.consumeStartRequest()

    fun startVpn() {
        val sel = local.value
        runCatching { DuoVpnService.start(context, sel.mode, sel.strategy) }
            .onFailure { VpnRuntime.log("Не удалось запустить: ${it.message}") }
        VpnRuntime.consumeStartRequest()
    }

    fun stopVpn() {
        DuoVpnService.stop(context)
    }

    /** Тумблер Power-кнопки: запущен → ACTION_STOP, остановлен → prepare() + старт. */
    fun toggleVpn() {
        if (isRunning.value) {
            stopVpn()
        } else {
            requestStart()
        }
    }

    // ------------------------------------------------------------ MASQUE (второй транспорт)

    /** Живое состояние H2-туннеля MASQUE — его читает тумблер на экране. */
    internal val masqueStatus: StateFlow<MasqueTunnel.Status> = MasqueTunnel.status

    /**
     * Тумблер WARP MASQUE: обход чёрных дыр (Telegram DC режутся на уровне маршрута —
     * прямые SYN уходят в никуда) по H2/TCP через капсулы Cloudflare. Желание
     * сохраняется в SharedPreferences; при живом сервисе туннель поднимается/гаснет
     * сразу, иначе — при следующем старте VPN.
     */
    fun toggleMasque() {
        val wanted = !MasqueTunnel.isWanted(context)
        MasqueTunnel.setWanted(context, wanted)
        if (wanted) {
            val svc = DuoVpnService.vpnServiceRef
            if (svc != null && VpnRuntime.state.value.enabled) {
                MasqueTunnel.start(context) { s -> svc.protect(s) }
                VpnRuntime.log("MASQUE: тумблер включён — поднимаем H2-туннель")
            } else {
                VpnRuntime.log("MASQUE: тумблер включён — поднимется при старте VPN")
            }
        } else {
            MasqueTunnel.stop()
            VpnRuntime.log("MASQUE: тумблер выключен")
        }
    }

    // ------------------------------------------------------------ диагностика и подбор

    fun runDiagnostics() {
        if (extra.value.diagnosticsRunning) return
        if (!VpnRuntime.state.value.enabled) {
            // Движки не запущены — не ходим в сеть: серые строки «—» (не ошибка, не красный)
            updateExtra {
                it.copy(diagnostics = VpnPingTester.inactiveTargets(), diagnosticsRunning = false)
            }
            return
        }
        viewModelScope.launch {
            updateExtra { it.copy(diagnosticsRunning = true) }
            val results = VpnPingTester.runAll()
            updateExtra { it.copy(diagnostics = results, diagnosticsRunning = false) }
        }
    }

    /**
     * Blockcheck >40 КБ (методика zapret/blockcheck): пинг не видит заморозку ТСПУ после
     * ~16–33 КБ — здесь реально качаем страницу через движок и засчитываем худший из
     * двух прогонов. Вердикты дублируются в журнал [VpnRuntime] и на экран.
     */
    fun runBlockcheck() {
        if (extra.value.blockcheckRunning) return
        viewModelScope.launch {
            updateExtra { it.copy(blockcheckRunning = true) }
            val results = VpnBlockcheck.run()
            updateExtra { it.copy(blockcheck = results, blockcheckRunning = false) }
            results.forEach {
                val d = if (it.detail.isNotEmpty()) " (${it.detail})" else ""
                VpnRuntime.log("blockcheck: ${it.label} → ${it.verdict}$d")
            }
        }
    }

    /**
     * «🔧 Подобрать обход»: последовательный перебор (1.5 с на стратегию), первая,
     * вернувшая валидный ответ от youtube/discord, и сохраняется активной.
     */
    fun autoPick() {
        if (extra.value.probing) return
        viewModelScope.launch {
            updateExtra { it.copy(probing = true, probeResults = emptyList(), probeStatus = null) }
            val results = VpnProbes.probeAllStrategies()
            // Первая вернувшая latency — победитель (порядок ORDER, а не «самая быстрая»)
            val best = results.firstOrNull { it.latencyMs != null }?.strategy
            updateExtra {
                it.copy(
                    probing = false,
                    probeResults = results,
                    probeStatus = if (best != null) {
                        "Лучший: ${best.title} — сервер ответил"
                    } else {
                        "Серверы молчат — оставляю текущую стратегию"
                    },
                )
            }
            if (best != null) {
                local.update { sel -> sel.copy(strategy = best) }
                pushShared()
            }
        }
    }

    // ------------------------------------------------------------ WARP-сканер

    /**
     * Скан WARP-эндпоинтов: 60 IP × 4 порта, WireGuard initiation + ожидание ответа.
     * Если UDP не отвечает вовсе — статус «UDP заблокирован провайдером…» и авто-переключение
     * на Режим 2 (Турбо), а не ошибка.
     */
    fun scanWarp() {
        if (extra.value.warpScanning) return
        viewModelScope.launch {
            updateExtra {
                it.copy(warpScanning = true, warpStatus = "Сканирую WARP-эндпоинты (60 IP × 4 порта)…", warpEndpoints = emptyList())
            }
            val scanner = WarpEndpointScanner(protect = DuoVpnService.datagramProtector)
            val result = scanner.scan()
            if (result.udpBlocked) {
                updateExtra {
                    it.copy(
                        warpScanning = false,
                        warpEndpoints = emptyList(),
                        warpStatus = "UDP заблокирован провайдером, работает Турбо-режим (YouTube+TG)",
                    )
                }
                selectMode(VpnMode.TURBO) // Режим 2 — вместо ошибки
            } else {
                updateExtra {
                    it.copy(
                        warpScanning = false,
                        warpEndpoints = result.top3,
                        warpStatus = "Живых: ${result.endpoints.size} · топ-3 по скорости",
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ «Семейный ключ» (Firestore + FamilyCrypto)

    /** Записать конфиг в `families/{fid}/vpn/sharedConfig` (поле `payload` — ENCv1-строка). */
    private fun pushShared() {
        val fid = familyId ?: return
        val cfg = FamilyVpnConfig(
            mode = local.value.mode.id,
            strategy = local.value.strategy.id,
            updatedAt = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            val key = crypto.keyFor(fid)
            if (key == null) {
                updateExtra { it.copy(sharedStatus = "🔒 Нет секрета семьи — конфиг не сохранён") }
                return@launch
            }
            val payload = withContext(Dispatchers.Default) { FamilyCrypto.encryptString(key, cfg.encode()) }
            runCatching {
                sharedRef(fid).set(
                    mapOf(
                        "payload" to payload,
                        "updatedAt" to cfg.updatedAt,
                    ),
                ).await()
            }.onSuccess {
                updateExtra { e -> e.copy(shared = cfg, sharedStatus = "✅ Конфиг синхронизирован с партнёром") }
            }.onFailure { err ->
                updateExtra { e -> e.copy(sharedStatus = "⚠️ Не удалось сохранить конфиг: ${err.message}") }
            }
        }
    }

    /** Прочитать конфиг партнёра и применить его стратегию. */
    private fun loadShared(fid: String) {
        viewModelScope.launch {
            updateExtra { it.copy(sharedStatus = "Читаю конфиг партнёра…") }
            runCatching {
                val doc = sharedRef(fid).get().await()
                val payload = doc.getString("payload") ?: return@runCatching null
                val key = crypto.keyFor(fid) ?: return@runCatching null
                val plain = withContext(Dispatchers.Default) { FamilyCrypto.decryptString(key, payload) }
                FamilyVpnConfig.decode(plain)
            }.onSuccess { cfg ->
                if (cfg != null) {
                    updateExtra {
                        it.copy(
                            shared = cfg,
                            sharedStatus = "Конфиг партнёра: ${VpnMode.byId(cfg.mode).emoji} " +
                                "${VpnMode.byId(cfg.mode).title} · ${BypassStrategy.byId(cfg.strategy).title}",
                        )
                    }
                    local.update { sel -> sel.copy(strategy = BypassStrategy.byId(cfg.strategy)) }
                } else {
                    updateExtra { it.copy(sharedStatus = "У партнёра пока нет конфига — сохранится при первом изменении") }
                }
            }.onFailure { err ->
                updateExtra { it.copy(sharedStatus = "⚠️ Не удалось прочитать конфиг: ${err.message}") }
            }
        }
    }

    private fun sharedRef(fid: String) = db
        .collection(FirestorePaths.FAMILIES)
        .document(fid)
        .collection(FirestorePaths.VPN)
        .document(FirestorePaths.VPN_SHARED_CONFIG)

    private fun updateExtra(transform: (Extra) -> Extra) = extra.update(transform)
}
