package app.duo.home.vpn.warp

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Сканер WARP-эндпоинтов Cloudflare: параллельно (пул корутин) проверяет пул
 * `162.159.192.1..20`, `162.159.193.1..20`, `188.114.96.1..20` на портах
 * `2408, 1701, 500, 4500`: шлёт WireGuard initiation (148 байт, type=1) и ждёт
 * ответ 92 байта с таймаутом 800 мс. Успешные сортируются по latency, в результат
 * попадает топ-3.
 *
 * Каждый DatagramSocket проходит `protect()` ДО bind/connect — трафик сканера
 * никогда не уходит обратно в tun0 (петля). Если UDP не отвечает вовсе —
 * [ScanResult.udpBlocked] = true, UI переключает приложение на Турбо-режим.
 */
class WarpEndpointScanner(
    private val protect: ((DatagramSocket) -> Unit)? = null,
) {

    data class Endpoint(val ip: String, val port: Int, val latencyMs: Long)

    data class ScanResult(
        /** Все живые эндпоинты, отсортированные по latency. */
        val endpoints: List<Endpoint>,
        /** Ни один UDP не ответил — провайдер режет UDP. */
        val udpBlocked: Boolean,
    ) {
        val top3: List<Endpoint> get() = endpoints.take(3)
    }

    /** Полный прогон: 60 IP × 4 порта, таймаут 800 мс на пробу, параллельность [BATCH]. */
    suspend fun scan(): ScanResult = withContext(Dispatchers.IO) {
        val initiation = AmneziaWgUdpRelay.buildWgInitiation()
        val targets = IPS.flatMap { ip -> PORTS.map { port -> ip to port } }
        val found = mutableListOf<Endpoint>()

        coroutineScope {
            targets.chunked(BATCH).forEach { batch ->
                val results = batch.map { (ip, port) ->
                    async { probe(ip, port, initiation) }
                }.awaitAll()
                found += results.filterNotNull()
            }
        }

        val sorted = found.sortedBy { it.latencyMs }
        ScanResult(endpoints = sorted, udpBlocked = sorted.isEmpty())
    }

    /** Одна проба: protect (до bind/connect) → junk×4 → initiation → ожидание 92-байтового ответа. */
    private fun probe(ip: String, port: Int, initiation: ByteArray): Endpoint? = runCatching {
        val started = System.nanoTime()
        val sock = DatagramSocket(null) // unbound: protect() успевает ДО bind
        try {
            protect?.invoke(sock)
            sock.soTimeout = TIMEOUT_MS
            val target = InetSocketAddress(InetAddress.getByName(ip), port)
            sock.connect(target)
            AmneziaWgUdpRelay.sendWithJunk(sock, target, initiation)
            val buffer = ByteArray(1500)
            val response = DatagramPacket(buffer, buffer.size)
            sock.receive(response)
            if (AmneziaWgUdpRelay.isValidWgResponse(buffer.copyOf(response.length))) {
                Endpoint(ip, port, (System.nanoTime() - started) / 1_000_000)
            } else {
                null
            }
        } finally {
            runCatching { sock.close() }
        }
    }.getOrNull()

    companion object {
        val IPS: List<String> =
            (1..20).map { "162.159.192.$it" } +
                (1..20).map { "162.159.193.$it" } +
                (1..20).map { "188.114.96.$it" }

        val PORTS: List<Int> = listOf(2408, 1701, 500, 4500)

        const val TIMEOUT_MS = 800
        const val BATCH = 32
    }
}
