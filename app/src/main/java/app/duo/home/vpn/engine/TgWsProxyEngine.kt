package app.duo.home.vpn.engine

import android.util.Log
import app.duo.home.vpn.VpnRuntime
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * Локальный SOCKS5-сервер на `127.0.0.1:10808` для MTProto-трафика Telegram.
 *
 * Путь клиента: SOCKS5-хендшейк (немедленные ответы RFC 1928) → 64 байта Obfuscated2 →
 * **напрямую к DC** с десинхронизацией заголовка (2 байта → 10 мс → остальное: ТСПУ режет
 * по энтропии цельного блока, разрыв её сбивает; латентность ~30 мс). Если DC недоступен
 * по IP (чёрная дыра) — запасной WebSocket-мост `wss://kws{dc}` через DPI-диспетчер
 * [dpiProxyPort]; если и он не поднялся — обычный прямой TCP-релей.
 *
 * Сокеты создаются через [socketProtector] (`VpnService.protect`), чтобы не уйти в петлю tun0.
 * Апстрим WS идёт через локальный DPI-диспетчер [dpiProxyPort] (10809): он режет TLS ClientHello
 * по SNI — прямое подключение к `kws*.web.telegram.org` срезается провайдерским ТСПУ.
 */
class TgWsProxyEngine(
    private val port: Int = DEFAULT_PORT,
    private val socketProtector: ((Socket) -> Unit)? = null,
    /** Локальный DPI-диспетчер: через него идёт апстрим WebSocket (разрез TLS по SNI). */
    private val dpiProxyPort: Int = DpiBypassProxyEngine.DEFAULT_PORT,
) {
    private var scope: CoroutineScope? = null
    private var server: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var running: Boolean = false
        private set

    fun start() {
        if (acceptJob?.isActive == true) return
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope
        acceptJob = newScope.launch {
            // Бинд на 127.0.0.1:10808, SO_REUSEADDR ДО bind: рестарт не падает на «Address already in use»
            val srv = ServerSocket()
            srv.reuseAddress = true
            srv.bind(InetSocketAddress("127.0.0.1", port), 50)
            server = srv
            running = true
            VpnRuntime.log("TG WS bridge слушает 127.0.0.1:$port · апстрим через DPI :$dpiProxyPort")
            try {
                while (isActive) {
                    val client = try {
                        srv.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch {
                        runCatching { handle(client) }
                            .onFailure { Log.w(TAG, "клиент 10808: $it") }
                    }
                }
            } finally {
                running = false
                runCatching { srv.close() }
            }
        }
    }

    fun stop() {
        scope?.cancel()
        scope = null
        runCatching { server?.close() }
        server = null
        acceptJob = null
        running = false
    }

    // ------------------------------------------------------------ обработка клиента

    private suspend fun handle(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = 15_000
        try {
            val input = client.getInputStream()
            val output = client.getOutputStream()

            // --- RFC 1928 приветствие: [0x05, N, M1..MN] → [0x05, 0x00] ---
            // Массив методов — любой длины (Telegram шлёт несколько вариантов).
            val version = input.read()
            if (version != 5) return // не SOCKS5 — закрываем сокет
            val nMethods = input.read()
            if (nMethods < 0) return
            if (nMethods > 0 && ProxyProto.readFully(input, nMethods) == null) return
            output.write(ProxyProto.socksGreetingReply()) // 05 00 — без аутентификации
            output.flush()

            // --- CONNECT: [0x05, 0x01, 0x00, ATYP, DST_ADDR, DST_PORT] ---
            // ATYP: 0x01 IPv4 (4 байта), 0x03 Domain (1 байт длины + имя), 0x04 IPv6 (16 байт);
            // порт — 2 байта Big-Endian.
            val reqVersion = input.read()
            val cmd = input.read()
            input.read() // RSV
            val atyp = input.read()
            if (reqVersion != 5 || cmd != 1 || atyp !in SUPPORTED_ATYP) {
                output.write(ProxyProto.socksFailureReply())
                output.flush()
                return
            }
            val host = ProxyProto.readAddress(input, atyp) ?: return replyFailure(output)
            val portTarget = ProxyProto.readPort(input) ?: return replyFailure(output)
            // СРАЗУ отвечаем успехом (05 00 00 01 + 0.0.0.0:4096): Telegram не должен ждать
            // открытия WebSocket — иначе его проверка прокси таймаутится («Прокси недоступен»).
            output.write(ProxyProto.socksConnectReply(0x1000))
            output.flush()

            val target = ProxyProto.Target(host, portTarget, isDomain = atyp == 0x03)

            // --- Первые 64 байта от клиента: заголовок MTProto Obfuscated2 ---
            // Читаем в границе таймаута приветствия (полуразрывные прокси-пробы не держат
            // поток вечно); после получения — бесконечный пайп с soTimeout=0.
            val first64 = ProxyProto.readFully(input, 64)
            if (first64 == null) return
            client.soTimeout = 0

            // Дата-центр: 1) из заголовка (AES-CTR), 2) по IP назначения, 3) хост Telegram → DC3
            val resolvedIp = runCatching { InetAddress.getByName(target.host).hostAddress }.getOrNull()
            val dc = TelegramDc.extractTelegramDc(first64)
                ?: resolvedIp?.let { TelegramDc.dcForIpv4(it) }
                ?: if (TrafficClass.isTelegramHost(target.host)) DEFAULT_DC else null

            // 1) Напрямую к DC с десинхронизацией заголовка Obfuscated2 (спека v0.8.3.5):
            //    ТСПУ прямые DC-адреса по IP не блокирует — режет по энтропии блока,
            //    разрыв «2 байта → 10 мс → остальное» её сбивает; латентность ~30 мс.
            val direct = openRemote(target)
            if (direct != null) {
                VpnRuntime.log("MTProto → напрямую ${target.host}:${target.port} · desync-сплит 2+10 мс")
                VpnRuntime.onTgBridge()
                writeDesync(direct, first64)
                pipe(client, input, output, direct, prelude = null)
                return
            }

            // 2) DC недоступен напрямую (чёрная дыра/блок по IP) — запасной WebSocket-мост через DPI
            val bridged = dc != null && bridgeViaWs(client, input, output, dc, first64)
            if (!bridged) {
                relayDirect(client, input, output, target, prelude = first64, replyAlreadySent = true)
            }
        } finally {
            runCatching { client.close() }
        }
    }

    private fun replyFailure(output: OutputStream) {
        runCatching {
            output.write(ProxyProto.socksFailureReply())
            output.flush()
        }
    }

    /**
     * Полный путь Telegram: 64 байта MTProto → WebSocket-шлюз `wss://kws{dc}` → двунаправленный
     * пайп (клиент → binary-фреймы, входящие фреймы → клиенту). Ответ SOCKS5 уже отправлен
     * вызывающим — здесь только мост. `false` — шлюз не поднялся (клиент уходит в прямой релей).
     */
    private suspend fun bridgeViaWs(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        dc: Int,
        first64: ByteArray,
    ): Boolean {
        val gateway = TelegramDc.gatewayForDc(dc)
        val ws = openWs(gateway, output) ?: return false
        val opened = runCatching { withTimeoutOrNull(WS_OPEN_TIMEOUT_MS) { ws.opened.await() } }.getOrNull()
        if (opened == null) {
            runCatching { ws.ws.close(1001, "ws open failed") }
            return false
        }
        if (!ws.ws.send(first64.toByteString())) {
            runCatching { ws.ws.close(1000, "send failed") }
            return false
        }
        VpnRuntime.onTgBridge()
        VpnRuntime.log("MTProto → $gateway")

        val engineScope = scope ?: return true
        val pump = engineScope.launch {
            val buf = ByteArray(16 * 1024)
            try {
                while (isActive) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    VpnRuntime.addBytes(read.toLong())
                    if (!ws.ws.send(buf.copyOf(read).toByteString())) break
                }
            } catch (_: Exception) {
                // клиент отвалился — закрываем мост ниже
            }
            runCatching { ws.ws.close(1000, "client eof") }
        }

        // WS закрылся/упал → выходим, клиент закроется в finally handle()
        ws.closed.await()
        pump.cancel()
        return true
    }

    private suspend fun relayDirect(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        target: ProxyProto.Target,
        prelude: ByteArray? = null,
        replyAlreadySent: Boolean = false,
    ) {
        val remote = openRemote(target)
        if (remote == null) {
            if (!replyAlreadySent) replyFailure(output)
            return
        }
        if (!replyAlreadySent) {
            output.write(ProxyProto.socksConnectReply(0x1000))
            output.flush()
        }
        client.soTimeout = 0
        pipe(client, input, output, remote, prelude)
    }

    /** Защищённый (`protect()`) прямой коннект к цели; `null` — не удалось (таймаут/блок). */
    private fun openRemote(target: ProxyProto.Target): Socket? {
        val remote = Socket()
        socketProtector?.invoke(remote)
        remote.tcpNoDelay = true
        val connected = runCatching {
            val address = InetAddress.getByName(target.host)
            remote.connect(InetSocketAddress(address, target.port), CONNECT_TIMEOUT_MS)
            true
        }.getOrDefault(false)
        if (connected) return remote
        runCatching { remote.close() }
        return null
    }

    /**
     * Десинхронизация первого блока MTProto: [splitHeader] → 2 байта → пауза 10 мс →
     * остальное. ТСПУ, считающее энтропию Obfuscated2 по цельному блоку, получает обрыв.
     */
    private suspend fun writeDesync(remote: Socket, header: ByteArray) {
        val (head, tail) = splitHeader(header)
        runCatching {
            val out = remote.getOutputStream()
            out.write(head)
            out.flush()
            delay(10)
            out.write(tail)
            out.flush()
        }
    }

    /** Двунаправленный пайп «клиент ↔ удалённый сокет»; закрытие любой стороны гасит обе. */
    private suspend fun pipe(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        remote: Socket,
        prelude: ByteArray? = null,
    ) = coroutineScope {
        val remoteInput = remote.getInputStream()
        val remoteOutput = remote.getOutputStream()
        if (prelude != null) {
            runCatching {
                remoteOutput.write(prelude)
                remoteOutput.flush()
            }
        }
        val done = CompletableDeferred<Unit>()
        val toRemote = launch(Dispatchers.IO) {
            runCatching { pump(input, remoteOutput) }
            done.complete(Unit)
        }
        val toClient = launch(Dispatchers.IO) {
            runCatching { pump(remoteInput, output) }
            done.complete(Unit)
        }
        done.await()
        // Закрываем оба сокета: read() зависших направлений проснётся и завершится
        runCatching { remote.close() }
        runCatching { client.close() }
        toRemote.join()
        toClient.join()
    }

    private fun pump(from: InputStream, to: OutputStream) {
        val buf = ByteArray(32 * 1024)
        while (true) {
            val read = from.read(buf)
            if (read <= 0) break
            VpnRuntime.addBytes(read.toLong())
            synchronized(to) {
                to.write(buf, 0, read)
                to.flush()
            }
        }
    }

    // ------------------------------------------------------------ WebSocket

    private class WsBridge(
        val ws: WebSocket,
        val opened: CompletableDeferred<WebSocket>,
        val closed: CompletableDeferred<Unit>,
    )

    private fun openWs(gateway: String, clientOutput: OutputStream): WsBridge? {
        val opened = CompletableDeferred<WebSocket>()
        val closed = CompletableDeferred<Unit>()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                synchronized(clientOutput) {
                    runCatching {
                        clientOutput.write(bytes.toByteArray())
                        clientOutput.flush()
                    }.onFailure { webSocket.close(1001, "client gone") }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                closed.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "WS $gateway: $t")
                opened.completeExceptionally(t)
                closed.complete(Unit)
            }
        }
        val request = Request.Builder()
            .url(gateway)
            .header("Sec-WebSocket-Protocol", "binary")
            .header("User-Agent", "Mozilla/5.0 (Android; Mobile; Duo/0.8.3.3)")
            .header("Origin", "https://web.telegram.org")
            .build()
        return try {
            val ws = wsClient.newWebSocket(request, listener)
            WsBridge(ws, opened, closed)
        } catch (e: Exception) {
            Log.w(TAG, "newWebSocket $gateway: $e")
            null
        }
    }

    /** Один клиент на весь движок: защита сокета, долгоживущий мост без read-timeout. */
    private val wsClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            // Апстрим WS через локальный DPI-движок: он применяет TLS_RECORD_SPLIT к
            // ClientHello kws*.web.telegram.org — прямое подключение режется ТСПУ провайдера
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", dpiProxyPort)))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // долгоживущий мост
            .pingInterval(25, TimeUnit.SECONDS) // keepalive WS-шлюза (по ТЗ)
            .retryOnConnectionFailure(true)
            .socketFactory(protectedSocketFactory())
            .build()
    }

    /** Сокеты WebSocket'а проходят через `VpnService.protect` — трафик Duo не попадает в tun0. */
    private fun protectedSocketFactory(): SocketFactory = object : SocketFactory() {
        private fun guarded(): Socket = Socket().also { socketProtector?.invoke(it) }

        override fun createSocket(): Socket = guarded()

        override fun createSocket(host: String, port: Int): Socket = guarded().apply {
            connect(InetSocketAddress(host, port))
        }

        override fun createSocket(host: String, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            guarded().apply {
                bind(InetSocketAddress(localHost, localPort))
                connect(InetSocketAddress(host, port))
            }

        override fun createSocket(host: InetAddress, port: Int): Socket = guarded().apply {
            connect(InetSocketAddress(host, port))
        }

        override fun createSocket(host: InetAddress, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            guarded().apply {
                bind(InetSocketAddress(localAddress, localPort))
                connect(InetSocketAddress(host, port))
            }
    }

    companion object {
        const val DEFAULT_PORT = 10808
        private const val DEFAULT_DC = 3
        private const val WS_OPEN_TIMEOUT_MS = 10_000L
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val TAG = "TgWsProxy"

        /** Поддерживаемые ATYP из RFC 1928: IPv4, Domain, IPv6. */
        private val SUPPORTED_ATYP = setOf(0x01, 0x03, 0x04)

        /**
         * Чистое деление заголовка для desync-сплита: первые 2 байта и остаток (оба куска
         * непустые; короткий заголовок не режется). Тестируется без сокетов.
         */
        internal fun splitHeader(header: ByteArray): Pair<ByteArray, ByteArray> {
            if (header.size < 2) return header to ByteArray(0)
            val at = 2.coerceAtMost(header.size - 1)
            return header.copyOfRange(0, at) to header.copyOfRange(at, header.size)
        }
    }
}
