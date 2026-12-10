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

/**
 * «🔧 Подобрать обход (3 сек)»: прогон всех 5 стратегий по реальному ClientHello
 * с бюджетом ~3 секунды и выбор лучшей ([BypassPicker]). Всё на `Dispatchers.IO`.
 * Пинги живой диагностики — в [VpnPingTester] (честные, через движки).
 */
object VpnProbes {

    private const val PROBE_HOST = "www.youtube.com"
    private const val PROBE_TOTAL_BUDGET_MS = 3_000L
    private const val PROBE_PER_STRATEGY_MS = 700L

    private val doh = DohResolver()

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
