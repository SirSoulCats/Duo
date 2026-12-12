package app.duo.home.vpn

import app.duo.home.vpn.engine.ProxyProto
import app.duo.home.vpn.engine.TlsClientHello
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Результат одного замера: [latencyMs] == null → недоступен (красный при живом VPN).
 * [inactive] == true → VPN выключен, строка серая (не ошибка).
 */
data class PingResult(
    val label: String,
    val emoji: String,
    val host: String,
    val latencyMs: Long?,
    val inactive: Boolean = false,
)

/**
 * Честная диагностика раздела «VPN» — только через запущенный нативный движок
 * (`libduovpn.so`, 127.0.0.1:10808), без фейковых прямых пингов мимо VPN:
 *
 *  - [pingViaEngine] — реальный TCP+TLS путь через `127.0.0.1:10808` (нативный HTTP CONNECT):
 *    CONNECT → «200 Connection Established» → настоящий TLS ClientHello
 *    (движок применяет активную стратегию desync) → первый байт ответа сервера, замер `System.nanoTime()`;
 *  - [pingTelegramWs] — реальный SOCKS5-handshake через тот же нативный прокси `127.0.0.1:10808`
 *    до `kws1.web.telegram.org:443` — ровно тот путь, что падал симптомом
 *    «Прокси недоступен», замер от приветствия до ответа на CONNECT;
 *  - VPN выключен → [inactiveTargets] (серые строки в UI), а не красные ошибки.
 */
object VpnPingTester {

    private const val ENGINE_HOST = "127.0.0.1"
    private const val DPI_PORT = 10808 // нативный прокси (HTTP CONNECT)
    private const val TG_PORT = 10808 // нативный прокси (SOCKS5)
    private const val TIMEOUT_MS = 4_000
    private const val TG_HOST = "kws1.web.telegram.org"

    /** Серые «заглушенные» строки, когда движки не запущены. */
    fun inactiveTargets(): List<PingResult> = listOf(
        PingResult("YouTube", "🎬", "www.youtube.com", latencyMs = null, inactive = true),
        PingResult("Discord", "🎮", "discord.com", latencyMs = null, inactive = true),
        PingResult("Instagram", "📸", "www.instagram.com", latencyMs = null, inactive = true),
        PingResult("Telegram WS", "✈️", TG_HOST, latencyMs = null, inactive = true),
    )

    /** Замеры через DPI-движок: YouTube, Discord, Instagram — CONNECT + TLS-сплит + отклик. */
    suspend fun pingViaEngine(): List<PingResult> = withContext(Dispatchers.IO) {
        listOf(
            PingResult("YouTube", "🎬", "www.youtube.com", null),
            PingResult("Discord", "🎮", "discord.com", null),
            PingResult("Instagram", "📸", "www.instagram.com", null),
        ).map { target -> target.copy(latencyMs = engineTlsPing(target.host)) }
    }

    /**
     * Путь через 127.0.0.1:10808 (нативный движок): CONNECT → 200 → TLS ClientHello
     * (движок применяет активную стратегию desync) → первый байт ответа `www.host:443`.
     * `null` — движок молчит.
     */
    private fun engineTlsPing(host: String): Long? = runCatching {
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(ENGINE_HOST, DPI_PORT), TIMEOUT_MS)
            socket.soTimeout = TIMEOUT_MS
            val out = socket.getOutputStream()
            val inp = socket.getInputStream()
            out.write("CONNECT $host:443 HTTP/1.1\r\nHost: $host:443\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            val line = readHttpLine(inp)
            if (!line.contains(" 200 ")) return null
            // Настоящий ClientHello — движок применит активную стратегию обхода
            out.write(TlsClientHello.build(host))
            out.flush()
            val firstByte = inp.read()
            if (firstByte >= 0) (System.nanoTime() - started) / 1_000_000 else null
        }
    }.getOrNull()

    /** SOCKS5 через локальный прокси 10808: приветствие → CONNECT kws1:443 → ответ. */
    suspend fun pingTelegramWs(): PingResult = withContext(Dispatchers.IO) {
        val latencyMs = runCatching {
            val started = System.nanoTime()
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(ENGINE_HOST, TG_PORT), TIMEOUT_MS)
                socket.soTimeout = TIMEOUT_MS
                val out = socket.getOutputStream()
                val inp = socket.getInputStream()

                // RFC 1928: [05 01 00] → [05 00]
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val greet = ProxyProto.readFully(inp, 2)
                if (greet == null || greet[0].toInt() != 5 || greet[1].toInt() != 0) return@use null

                // CONNECT kws1.web.telegram.org:443 (ATYP=0x03 Domain)
                val hostBytes = TG_HOST.toByteArray(Charsets.US_ASCII)
                val request = byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()) +
                    hostBytes +
                    byteArrayOf(((443 shr 8) and 0xFF).toByte(), (443 and 0xFF).toByte())
                out.write(request)
                out.flush()
                val reply = ProxyProto.readFully(inp, 10)
                if (reply != null && reply[0].toInt() == 5 && reply[1].toInt() == 0) {
                    (System.nanoTime() - started) / 1_000_000
                } else {
                    null
                }
            }
        }.getOrNull()
        PingResult("Telegram WS", "✈️", TG_HOST, latencyMs)
    }

    /** Полный набор: engine-пинги + Telegram через SOCKS 10808. */
    suspend fun runAll(): List<PingResult> = pingViaEngine() + pingTelegramWs()

    /** Строка статуса HTTP до `\n` (без `\r`). */
    private fun readHttpLine(input: java.io.InputStream): String {
        val bytes = ArrayList<Byte>()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) bytes.add(b.toByte())
        }
        return String(bytes.toByteArray(), Charsets.US_ASCII)
    }
}
