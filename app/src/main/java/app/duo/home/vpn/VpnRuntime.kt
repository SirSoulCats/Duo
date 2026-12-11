package app.duo.home.vpn

import app.duo.home.data.vpn.NativeStats
import app.duo.home.vpn.engine.BypassStrategy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Снимок состояния системного сервиса VPN (живой для UI и плитки шторки). */
data class VpnRuntimeState(
    val enabled: Boolean = false,
    val mode: VpnMode = VpnMode.SMART,
    val strategy: BypassStrategy = BypassStrategy.TLS_RECORD_SPLIT,
    val startedAt: Long = 0L,
    /** Целей Telegram, прошедших через SOCKS/HTTP-прокси (нативный счётчик tg_sess). */
    val tgBridges: Int = 0,
    /** Применений DPI-desync первого полёта (нативный счётчик desync). */
    val dpiConnections: Int = 0,
    val quicDropped: Long = 0L,
    val dnsForwarded: Long = 0L,
    /** Последние строки журнала (сверху — новые). */
    val log: List<String> = emptyList(),
)

/**
 * Единое in-process состояние VPN: сервис пишет, UI и плитка шторки читают.
 * Счётчики байтов/QUIC/DNS накапливаются в атомарах и в StateFlow выгружаются
 * не чаще раза в ~800 мс, чтобы пайп не дёргал рекомпозицию на каждый чанк.
 */
object VpnRuntime {

    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    private val _bytes = MutableStateFlow(0L)
    /** Байтов, прокачанных движками за текущую сессию. */
    val bytes: StateFlow<Long> = _bytes.asStateFlow()

    private val _pendingStart = MutableStateFlow(false)
    /** UI должен пройти системный диалог согласия VpnService.prepare и запустить сервис. */
    val pendingStart: StateFlow<Boolean> = _pendingStart.asStateFlow()

    private val pendingBytes = AtomicLong()
    private val pendingQuic = AtomicLong()
    private val pendingDns = AtomicLong()
    @Volatile private var lastFlushAt = 0L

    // Пакеты tun0 — для VpnDiagnostics; без StateFlow, чтобы не дёргать рекомпозицию
    private val _rxPackets = AtomicLong()
    private val _txPackets = AtomicLong()

    /** Живой размер таблицы TCP-сессий (легаси-счётчик туннельного стека) — для диагностики. */
    @Volatile
    var tcpSessions: Int = 0

    // ------------------------------------------------------------ запрос запуска из плитки

    fun requestStart() {
        _pendingStart.value = true
    }

    fun consumeStartRequest() {
        _pendingStart.value = false
    }

    // ------------------------------------------------------------ жизнь сервиса

    fun onStarted(mode: VpnMode, strategy: BypassStrategy) {
        _rxPackets.set(0)
        _txPackets.set(0)
        tcpSessions = 0
        _state.value = VpnRuntimeState(
            enabled = true,
            mode = mode,
            strategy = strategy,
            startedAt = System.currentTimeMillis(),
        )
        log("Сервис запущен · ${mode.emoji} ${mode.title} · обход: ${strategy.title}")
    }

    fun onStopped() {
        flushStats(true)
        // Идемпотентно: onDestroy и ACTION_STOP могут прилететь в одном стопе
        if (_state.value.enabled) {
            log("Сервис остановлен")
            _state.update { it.copy(enabled = false) }
        }
    }

    fun log(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _state.update { it.copy(log = (listOf("$stamp  $line") + it.log).take(60)) }
    }

    fun onTgBridge() {
        _state.update { it.copy(tgBridges = it.tgBridges + 1) }
    }

    fun onDpiConnection() {
        _state.update { it.copy(dpiConnections = it.dpiConnections + 1) }
    }

    fun addBytes(n: Long) {
        if (n <= 0) return
        pendingBytes.addAndGet(n)
        flushStats(false)
    }

    fun onQuicDropped() {
        pendingQuic.incrementAndGet()
        flushStats(false)
    }

    fun onDnsForwarded() {
        pendingDns.incrementAndGet()
        flushStats(false)
    }

    // ------------------------------------------------------------ снимок нативного движка

    /**
     * Абсолютный снимок статистики `libduovpn.so` (вызывается сервисом ~1 раз/с).
     * Нативный движок — единственный источник правды: пакеты считает он, Kotlin только
     * отражает числа в UI и диагностику. StateFlow сам дедуплицирует неизменённые значения.
     */
    fun applyNativeStats(st: NativeStats) {
        _rxPackets.set(st.tunRxPkts)
        _txPackets.set(st.tunTxPkts)
        tcpSessions = st.tcpActive.toInt()
        _bytes.value = st.totalBytes
        _state.update {
            it.copy(
                quicDropped = st.quic,
                dnsForwarded = st.dnsOk,
                tgBridges = st.tgSessions.toInt(),
                dpiConnections = st.desync.toInt(),
            )
        }
    }

    // ------------------------------------------------------------ счётчики пакетов (VpnDiagnostics)

    /** Пакетов прочитано из tun0. */
    val rxPackets: Long get() = _rxPackets.get()

    /** Пакетов записано в tun0. */
    val txPackets: Long get() = _txPackets.get()

    /** Живой счётчик QUIC: выгруженное в state + ещё не выгруженное из буфера. */
    val quicDroppedLive: Long get() = _state.value.quicDropped + pendingQuic.get()

    fun onPacketFromTun() {
        _rxPackets.incrementAndGet()
    }

    fun onPacketToTun() {
        _txPackets.incrementAndGet()
    }

    /** [force] — немедленная выгрузка (остановка сервиса, диагностика). */
    fun flushStats(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastFlushAt < FLUSH_INTERVAL_MS) return
        lastFlushAt = now
        val bytes = pendingBytes.getAndSet(0L)
        val quic = pendingQuic.getAndSet(0L)
        val dns = pendingDns.getAndSet(0L)
        if (bytes != 0L) _bytes.update { it + bytes }
        if (quic != 0L || dns != 0L) {
            _state.update { it.copy(quicDropped = it.quicDropped + quic, dnsForwarded = it.dnsForwarded + dns) }
        }
    }

    private const val FLUSH_INTERVAL_MS = 800L
}
