package app.duo.home.vpn

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Результат одного замера: [latencyMs] == null → недоступен («—», красный). */
data class PingResult(val label: String, val emoji: String, val host: String, val latencyMs: Long?)

/**
 * Честная диагностика раздела «VPN» — только через запущенные движки, без фейковых
 * прямых пингов мимо VPN:
 *
 *  - [pingViaEngine] — TCP-connect через `127.0.0.1:10809` (DpiBypassProxyEngine)
 *    до youtube.com:443 / discord.com:443 / instagram.com:443, время от `System.nanoTime()`
 *    до «200 Connection Established» (то есть реальный путь через обход DPI);
 *  - [pingTelegramWs] — настоящий WebSocket-handshake до `wss://kws1.web.telegram.org/apiws`,
 *    время открытия (`onOpen`).
 *
 * Если движки не запущены — вызывающая сторона (VpnViewModel) не ходит в сеть и UI
 * показывает серый статус «VPN выключен».
 */
object VpnPingTester {

    private const val PROXY_HOST = "127.0.0.1"
    private const val PROXY_PORT = 10809
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val WS_URL = "wss://kws1.web.telegram.org/apiws"
    private const val WS_OPEN_TIMEOUT_MS = 5_000L

    /** Замеры через DPI-движок: YouTube, Discord, Instagram. */
    suspend fun pingViaEngine(): List<PingResult> = withContext(Dispatchers.IO) {
        listOf(
            PingResult("YouTube", "🎬", "www.youtube.com", null),
            PingResult("Discord", "🎮", "discord.com", null),
            PingResult("Instagram", "📸", "www.instagram.com", null),
        ).map { target -> target.copy(latencyMs = httpConnectThroughEngine(target.host)) }
    }

    /** HTTP CONNECT через 127.0.0.1:10809; `null`, если движок молчит или отклонил. */
    private fun httpConnectThroughEngine(host: String): Long? = runCatching {
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(PROXY_HOST, PROXY_PORT), CONNECT_TIMEOUT_MS)
            socket.soTimeout = CONNECT_TIMEOUT_MS
            val out = socket.getOutputStream()
            out.write("CONNECT $host:443 HTTP/1.1\r\nHost: $host:443\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            val input = socket.getInputStream()
            val line = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0 || b == '\n'.code) break
                if (b != '\r'.code) line.append(b.toChar())
            }
            if (line.toString().contains(" 200 ")) {
                (System.nanoTime() - started) / 1_000_000
            } else {
                null
            }
        }
    }.getOrNull()

    /** Реальный WS-handshake до Telegram-шлюза; замер от отправки запроса до `onOpen`. */
    suspend fun pingTelegramWs(): PingResult = withContext(Dispatchers.IO) {
        val latencyMs = runCatching {
            val started = System.nanoTime()
            val opened = CompletableDeferred<Unit>()
            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened.complete(Unit)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    opened.completeExceptionally(t)
                }
            }
            val request = Request.Builder()
                .url(WS_URL)
                .header("Sec-WebSocket-Protocol", "binary")
                .header("Origin", "https://web.telegram.org")
                .build()
            val ws = wsClient.newWebSocket(request, listener)
            val ok = runCatching {
                withTimeoutOrNull(WS_OPEN_TIMEOUT_MS) { opened.await() } != null
            }.getOrDefault(false)
            runCatching { ws.close(1000, "ping done") }
            if (ok) (System.nanoTime() - started) / 1_000_000 else null
        }.getOrNull()
        PingResult("Telegram WS", "✈️", "kws1.web.telegram.org", latencyMs)
    }

    /** Полный набор: engine-пинги + Telegram WS. */
    suspend fun runAll(): List<PingResult> = pingViaEngine() + pingTelegramWs()

    private val wsClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .pingInterval(10, TimeUnit.SECONDS)
            .build()
    }
}
