package app.duo.home.vpn

import android.os.SystemClock
import app.duo.home.vpn.engine.BypassPicker
import app.duo.home.vpn.engine.BypassStrategies
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.engine.DohResolver
import app.duo.home.vpn.engine.ProbeResult
import app.duo.home.vpn.engine.TlsClientHello
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Живой замер пинга (TCP connect до :443) для одной цели диагностики. */
data class PingResult(val label: String, val emoji: String, val host: String, val latencyMs: Long?)

/**
 * Реальные сетевые замеры раздела «VPN»:
 *  - «Живая диагностика» — TCP-connect до Telegram / YouTube / Instagram / Discord;
 *  - «🔧 Подобрать обход (3 сек)» — прогон всех 5 стратегий по реальному ClientHello
 *    с бюджетом ~3 секунды и выбор лучшей ([BypassPicker]).
 * Всё на `Dispatchers.IO`, без блокировки UI.
 */
object VpnProbes {

    val DIAGNOSTIC_TARGETS = listOf(
        PingResult("Telegram", "✈️", "web.telegram.org", null),
        PingResult("YouTube", "🎬", "www.youtube.com", null),
        PingResult("Instagram", "📸", "www.instagram.com", null),
        PingResult("Discord", "🎮", "discord.com", null),
    )

    private const val PROBE_HOST = "www.youtube.com"
    private const val PROBE_TOTAL_BUDGET_MS = 3_000L
    private const val PROBE_PER_STRATEGY_MS = 700L
    private const val PING_TIMEOUT_MS = 1_500

    private val doh = DohResolver()

    /** Параллельный пинг всех целей; при обрыве — `null` («—» в UI). */
    suspend fun runDiagnostics(): List<PingResult> = withContext(Dispatchers.IO) {
        DIAGNOSTIC_TARGETS.map { target ->
            val latency = runCatching {
                val started = SystemClock.elapsedRealtime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(target.host, 443), PING_TIMEOUT_MS)
                    SystemClock.elapsedRealtime() - started
                }
            }.getOrNull()
            target.copy(latencyMs = latency)
        }
    }

    /** Прогон всех стратегий с общим бюджетом ~3 с; результат — по каждой стратегии. */
    suspend fun probeAllStrategies(): List<ProbeResult> = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + PROBE_TOTAL_BUDGET_MS
        BypassStrategy.entries.map { strategy ->
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 100) {
                ProbeResult(strategy, null)
            } else {
                val timeout = minOf(PROBE_PER_STRATEGY_MS, remaining)
                ProbeResult(strategy, probeOnce(strategy, timeout))
            }
        }
    }

    /** Замер одной стратегии: подключение, отправка ClientHello по плану, первый байт-ответ. */
    private suspend fun probeOnce(strategy: BypassStrategy, timeoutMs: Long): Long? {
        val started = SystemClock.elapsedRealtime()
        return runCatching {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.soTimeout = timeoutMs.toInt().coerceAtLeast(150)
                val ip = doh.resolve(PROBE_HOST)?.firstOrNull() ?: PROBE_HOST
                socket.connect(InetSocketAddress(ip, 443), timeoutMs.toInt().coerceAtLeast(150))

                val flight = TlsClientHello.build(PROBE_HOST)
                val plan = BypassStrategies.plan(strategy, flight)
                val out = socket.getOutputStream()
                for (chunk in plan) {
                    chunk.urgentByte?.let { urgent -> runCatching { socket.sendUrgentData(urgent) } }
                    if (chunk.bytes.isNotEmpty()) {
                        out.write(chunk.bytes)
                        out.flush()
                    }
                    if (chunk.delayMs > 0) Thread.sleep(chunk.delayMs)
                }
                val firstByte = socket.getInputStream().read()
                if (firstByte >= 0) SystemClock.elapsedRealtime() - started else null
            }
        }.getOrNull()
    }

    /** Лучшая стратегия по замерам; `null` — никто не ответил. */
    fun pickBest(results: List<ProbeResult>): BypassStrategy? = BypassPicker.pick(results)
}
