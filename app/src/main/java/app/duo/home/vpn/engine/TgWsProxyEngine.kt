package app.duo.home.vpn.engine

import android.util.Log
import app.duo.home.vpn.VpnRuntime
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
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
 * Локальный SOCKS5-сервер на `127.0.0.1:10808`, который мостит MTProto-трафик Telegram
 * в официальный WebSocket-шлюз `wss://kws{dc}.web.telegram.org/apiws`.
 *
 * Путь клиента: SOCKS5-хендшейк → CONNECT к DC-адресу → определение DC (подсеть или заголовок
 * Obfuscated2) → TLS WebSocket (заголовки `Sec-WebSocket-Protocol: binary`, `Origin: https://web.telegram.org`)
 * → первым бинарным фреймом уходят 64 байта MTProto → двунаправленный пайп сокет ↔ WebSocket.
 *
 * Если DC определить не удалось — обычный прямой TCP-релей (прокси остаётся рабочим).
 * Сокеты WebSocket'а создаются через [socketProtector] (`VpnService.protect`), чтобы не уйти в петлю tun0.
 */
class TgWsProxyEngine(
    private val port: Int = DEFAULT_PORT,
    private val socketProtector: ((Socket) -> Unit)? = null,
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
            // SO_REUSEADDR ДО bind: рестарт движка не падает на «Address already in use»
            val srv = ServerSocket()
            srv.reuseAddress = true
            srv.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 50)
            server = srv
            running = true
            VpnRuntime.log("TG WS bridge слушает 127.0.0.1:$port")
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

            // --- SOCKS5 приветствие: 05 01 00 → 05 00 ---
            val version = input.read()
            if (version != 5) return
            val nMethods = input.read()
            if (nMethods <= 0) return
            if (ProxyProto.readFully(input, nMethods) == null) return
            output.write(ProxyProto.socksGreetingReply())
            output.flush()

            // --- CONNECT host:port ---
            val reqVersion = input.read()
            val cmd = input.read()
            input.read() // RSV
            val atyp = input.read()
            if (reqVersion != 5 || cmd != 1) {
                output.write(ProxyProto.socksFailureReply())
                output.flush()
                return
            }
            val host = ProxyProto.readAddress(input, atyp) ?: return replyFailure(output)
            val portTarget = ProxyProto.readPort(input) ?: return replyFailure(output)
            val target = ProxyProto.Target(host, portTarget, isDomain = atyp == 0x03)

            // --- Определение DC: подсеть (или хост) Telegram → WebSocket-мост ---
            val resolvedIp = runCatching { InetAddress.getByName(target.host).hostAddress }.getOrNull()
            val dc0 = when {
                TrafficClass.isTelegramHost(target.host) ->
                    resolvedIp?.let { TelegramDc.dcForIpv4(it) } ?: DEFAULT_DC
                else -> resolvedIp?.let { TelegramDc.dcForIpv4(it) }
            }

            if (dc0 != null && bridgeTelegram(client, input, output, target, dc0)) return

            // Не Telegram (или мост не поднялся) — прямой TCP-релей
            relayDirect(client, input, output, target)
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
     * Полный путь Telegram: WS → SOCKS-ответ → 64 байта MTProto → пайп.
     * `false`, если поднять мост не удалось (клиент уходит в прямой релей).
     */
    private suspend fun bridgeTelegram(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        target: ProxyProto.Target,
        dc0: Int,
    ): Boolean {
        val firstWs = openWs(TelegramDc.gatewayForDc(dc0), output)
        val firstOpened = firstWs?.let {
            runCatching { withTimeoutOrNull(WS_OPEN_TIMEOUT_MS) { it.opened.await() } }.getOrNull()
        }
        if (firstWs == null || firstOpened == null) {
            firstWs?.let { runCatching { it.ws.close(1001, "ws open failed") } }
            return false
        }

        // SOCKS-ответ — только когда шлюз готов принимать
        output.write(ProxyProto.socksConnectReply(0))
        output.flush()
        client.soTimeout = 0

        val first64 = ProxyProto.readFully(input, 64)
        if (first64 == null) {
            runCatching { firstWs.ws.close(1000, "no mtproto") }
            return true
        }

        // DC из заголовка Obfuscated2 уточняет шлюз (редко расходится с подсетью)
        var bridge: WsBridge = firstWs
        val dcHeader = TelegramDc.extractTelegramDc(first64)
        if (dcHeader != null && dcHeader != dc0) {
            runCatching { bridge.ws.close(1000, "re-dc") }
            val reWs = openWs(TelegramDc.gatewayForDc(dcHeader), output)
                ?: return fallbackWithFirst64(client, input, output, target, first64)
            val reOpened = runCatching { withTimeoutOrNull(WS_OPEN_TIMEOUT_MS) { reWs.opened.await() } }.getOrNull()
            if (reOpened == null) {
                runCatching { reWs.ws.close(1001, "ws open failed") }
                return fallbackWithFirst64(client, input, output, target, first64)
            }
            bridge = reWs
        }

        val currentBridge = bridge
        if (!currentBridge.ws.send(first64.toByteString())) {
            return fallbackWithFirst64(client, input, output, target, first64)
        }
        VpnRuntime.onTgBridge()
        VpnRuntime.log("MTProto → ${TelegramDc.gatewayForDc(dcHeader ?: dc0)}")

        val engineScope = scope ?: return true
        val pump = engineScope.launch {
            val buf = ByteArray(16 * 1024)
            try {
                while (isActive) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    VpnRuntime.addBytes(read.toLong())
                    if (!currentBridge.ws.send(buf.copyOf(read).toByteString())) break
                }
            } catch (_: Exception) {
                // клиент отвалился — закрываем мост ниже
            }
            runCatching { currentBridge.ws.close(1000, "client eof") }
        }

        // WS закрылся/упал → выходим, клиент закроется в finally handle()
        currentBridge.closed.await()
        pump.cancel()
        return true
    }

    /** Мост не удался, но 64 байта уже прочитаны — прямой релей с этим преамбулой. */
    private suspend fun fallbackWithFirst64(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        target: ProxyProto.Target,
        first64: ByteArray,
    ): Boolean {
        relayDirect(client, input, output, target, prelude = first64, replyAlreadySent = true)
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
        val remote = Socket()
        socketProtector?.invoke(remote)
        remote.tcpNoDelay = true
        val connected = runCatching {
            val address = InetAddress.getByName(target.host)
            remote.connect(InetSocketAddress(address, target.port), CONNECT_TIMEOUT_MS)
            true
        }.getOrDefault(false)
        if (!connected) {
            runCatching { remote.close() }
            if (!replyAlreadySent) replyFailure(output)
            return
        }
        if (!replyAlreadySent) {
            output.write(ProxyProto.socksConnectReply(0))
            output.flush()
        }
        client.soTimeout = 0
        pipe(client, input, output, remote, prelude)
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
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // долгоживущий мост
            .pingInterval(25, TimeUnit.SECONDS) // keepalive WS-шлюза (по ТЗ)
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
    }
}
