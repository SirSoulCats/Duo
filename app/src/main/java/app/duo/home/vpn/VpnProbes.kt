package app.duo.home.vpn

import app.duo.home.vpn.engine.BypassPicker
import app.duo.home.vpn.engine.BypassStrategies
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.engine.ProbeResult
import app.duo.home.vpn.engine.TlsClientHello
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * «🔧 Подобрать обход»: последовательный перебор стратегий по реальному ClientHello —
 * TLS_RECORD_SPLIT → TCP_MULTI_SPLIT → OOB_URGENT_DESYNC → CHUNKED_8B, таймаут 1.5 с
 * на каждую цель (всё на `Dispatchers.IO`). Первая стратегия, вернувшая ответ от сервера,
 * считается рабочей ([VpnViewModel] берёт `firstOrNull { latencyMs != null }`).
 * Пинги живой диагностики — в [VpnPingTester] (честные, через движки).
 */
object VpnProbes {

    private const val CONNECT_TIMEOUT_MS = 1_500
    private const val STRATEGY_TIMEOUT_MS = 1_500

    /** Тестовые цели: сервер должен ответить на ClientHello с применённой стратегией. */
    private val TARGETS = listOf("www.youtube.com", "discord.com")

    /** Порядок перебора «подобрать обход»: сначала самые щадящие. */
    private val ORDER = listOf(
        BypassStrategy.TLS_RECORD_SPLIT,
        BypassStrategy.TCP_MULTI_SPLIT,
        BypassStrategy.OOB_URGENT_DESYNC,
        BypassStrategy.CHUNKED_8B,
    )

    /** Последовательный прогон: по каждой стратегии — latency от первого ответа или null. */
    suspend fun probeAllStrategies(): List<ProbeResult> = withContext(Dispatchers.IO) {
        ORDER.map { strategy ->
            val latencyMs = probeStrategy(strategy)
            VpnRuntime.log("probe: ${strategy.name} → ${latencyMs?.let { "$it мс" } ?: "молчит"}")
            ProbeResult(strategy, latencyMs)
        }
    }

    /** Стратегия на всех целях: первый отвечавший сервер и даёт latency. */
    private fun probeStrategy(strategy: BypassStrategy): Long? {
        for (host in TARGETS) {
            val latencyMs = probeOnce(host, strategy)
            if (latencyMs != null) return latencyMs
        }
        return null
    }

    /**
     * Замер одной стратегии: TCP → план [BypassStrategies.plan] → первый байт ответа
     * сервера (0x16 = TLS ServerHello → дальше идёт HTTP 200/301/302; `-1`/сбой = молчит).
     */
    private fun probeOnce(host: String, strategy: BypassStrategy): Long? {
        val started = System.nanoTime()
        return runCatching {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, 443), CONNECT_TIMEOUT_MS)
                socket.soTimeout = STRATEGY_TIMEOUT_MS

                val flight = TlsClientHello.build(host)
                val plan = BypassStrategies.plan(strategy, flight)
                val out = socket.getOutputStream()
                for (chunk in plan) {
                    chunk.urgentByte?.let { urgent -> runCatching { socket.sendUrgentData(urgent) } }
                    if (chunk.bytes.isNotEmpty()) {
                        out.write(chunk.bytes)
                        out.flush()
                    }
                    if (chunk.delayMs > 0) Thread.sleep(minOf(chunk.delayMs, 200))
                }
                val firstByte = socket.getInputStream().read()
                if (firstByte >= 0) (System.nanoTime() - started) / 1_000_000 else null
            }
        }.getOrNull()
    }

    /** Лучшая стратегия по замерам; `null` — никто не ответил. */
    fun pickBest(results: List<ProbeResult>): BypassStrategy? = BypassPicker.pick(results)
}
