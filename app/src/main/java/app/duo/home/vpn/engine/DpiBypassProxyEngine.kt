package app.duo.home.vpn.engine

import android.util.Log
import app.duo.home.vpn.VpnRuntime
import app.duo.home.vpn.tun.TunPackets
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Диспетчер обхода ТСПУ на `127.0.0.1:10809`: принимает `HTTP CONNECT` и `SOCKS5 CONNECT`,
 * резолвит домены чистым DNS-over-HTTPS, Telegram отправляет в [TgWsProxyEngine],
 * а для YouTube / Instagram / Discord читает первый TLS ClientHello, находит SNI
 * и применяет одну из 5 стратегий ([BypassStrategy]) — например `TLS_RECORD_SPLIT`
 * (перепаковка одного TLS Record в два валидных с разрезом посередине SNI-домена).
 */
class DpiBypassProxyEngine(
    private val port: Int = DEFAULT_PORT,
    private val tgBridgePort: Int = TgWsProxyEngine.DEFAULT_PORT,
    private val strategy: BypassStrategy = BypassStrategy.TLS_RECORD_SPLIT,
    private val socketProtector: ((Socket) -> Unit)? = null,
    private val doh: DohResolver = DohResolver(),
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
            // SO_REUSEADDR ДО bind: рестарт не падает на «Address already in use»
            val srv = ServerSocket()
            srv.reuseAddress = true
            srv.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 50)
            server = srv
            running = true
            VpnRuntime.log("DPI bypass слушает 127.0.0.1:$port · ${strategy.title}")
            try {
                while (isActive) {
                    val client = try {
                        srv.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch {
                        runCatching { handle(client) }
                            .onFailure { Log.w(TAG, "клиент 10809: $it") }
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

    // ------------------------------------------------------------ обработка соединения

    private suspend fun handle(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = 20_000
        try {
            val input = client.getInputStream()
            val output = client.getOutputStream()

            val first = input.read()
            if (first < 0) return

            val isHttp = first != 0x05
            val target: ProxyProto.Target?
            if (isHttp) {
                target = readHttpConnectTarget(input, first)
            } else {
                // SOCKS5: приветствие → 05 00 → CONNECT
                val nMethods = input.read()
                if (nMethods <= 0) return
                if (ProxyProto.readFully(input, nMethods) == null) return
                output.write(ProxyProto.socksGreetingReply())
                output.flush()
                val reqVersion = input.read()
                val cmd = input.read()
                input.read() // RSV
                val atyp = input.read()
                target = if (reqVersion == 5 && cmd == 1) {
                    val host = ProxyProto.readAddress(input, atyp)
                    val portTarget = ProxyProto.readPort(input)
                    if (host != null && portTarget != null) {
                        ProxyProto.Target(host, portTarget, isDomain = atyp == 0x03)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
            if (target == null) {
                replyFail(output, isHttp)
                return
            }
            fun okReply() = replyOk(output, isHttp)
            fun failReply() = replyFail(output, isHttp)

            // --- Резолвинг: только чистый DoH (1.1.1.1), фолбэк — системный DNS ---
            val remoteIp: String? = if (!target.isDomain) {
                target.host
            } else {
                doh.resolve(target.host)?.firstOrNull()
                    ?: runCatching { InetAddress.getByName(target.host).hostAddress }.getOrNull()
            }
            if (remoteIp == null) {
                failReply()
                return
            }

            // --- Прямое соединение (+ разрез TLS для «целевых» доменов) ---
            // Telegram-мост (10808) сюда НЕ применяется: апстрим WS самого Telegram-моста
            // приходит через этот же локальный прокси, и возврат в мост замкнул бы петлю
            // (WS → CONNECT → мост → WS → …). MTProto из tun по-прежнему заворачивается
            // в мост в handleTunSocketFlow(); здесь — прямой коннект + разрез TLS по SNI.
            val remote = Socket()
            socketProtector?.invoke(remote)
            remote.tcpNoDelay = true // по требованию: обходные фреймы уходят без буферизации
            val connected = runCatching {
                remote.connect(InetSocketAddress(InetAddress.getByName(remoteIp), target.port), CONNECT_TIMEOUT_MS)
                true
            }.getOrDefault(false)
            if (!connected) {
                runCatching { remote.close() }
                failReply()
                return
            }
            okReply()
            VpnRuntime.onDpiConnection()

            // Разрез TLS по SNI: «целевые» домены (YouTube/Discord/…) и Telegram-шлюзы —
            // именно их ClientHello срезает провайдерский ТСПУ
            if (TrafficClass.isBypassHost(target.host) || TrafficClass.isTelegramHost(target.host)) {
                writeFirstFlightWithBypass(client, input, remote)
            }
            relay(client, input, output, remote)
        } finally {
            runCatching { client.close() }
        }
    }

    /** `CONNECT host:port HTTP/1.1` + заголовки до пустой строки; первый байт уже прочитан. */
    private fun readHttpConnectTarget(input: InputStream, firstByte: Int): ProxyProto.Target? {
        val line = java.io.ByteArrayOutputStream()
        line.write(firstByte)
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) line.write(b)
        }
        val target = ProxyProto.parseHttpConnect(String(line.toByteArray(), Charsets.US_ASCII)) ?: return null
        // Заголовки запроса до пустой строки — их нужно потребить до ответа 200
        while (true) {
            val header = ProxyProto.readLine(input, 8192) ?: break
            if (header.isEmpty()) break
        }
        return target
    }

    private fun replyOk(output: OutputStream, isHttp: Boolean) {
        runCatching {
            if (isHttp) {
                output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII))
            } else {
                output.write(ProxyProto.socksConnectReply(0))
            }
            output.flush()
        }
    }

    private fun replyFail(output: OutputStream, isHttp: Boolean) {
        runCatching {
            if (isHttp) {
                output.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray(Charsets.US_ASCII))
            } else {
                output.write(ProxyProto.socksFailureReply())
            }
            output.flush()
        }
    }

    /**
     * Исходящее соединение из [app.duo.home.vpn.tun.TunTcpForwarder] (Block 2/3 интеграция):
     *
     *  - `dstIp` из подсетей Telegram (`149.154.*`, `91.108.*`, `95.161.*`) → поток заворачивается
     *    внутрь [TgWsProxyEngine] (локальный SOCKS5 10808 → WebSocket-шлюз);
     *  - иначе → чистый DoH-резолв (для доменов) + прямой защищённый сокет; если передан
     *    непустой [firstPayload] с TLS ClientHello — он уходит сразу с разрезом по SNI.
     *
     * Возвращает готовый сокет или `null`, если соединение не поднялось.
     */
    suspend fun handleTunSocketFlow(dstIp: String, dstPort: Int, firstPayload: ByteArray): Socket? =
        withContext(Dispatchers.IO) {
            val isTelegram = TelegramDc.dcForIpv4(dstIp) != null
            if (isTelegram) {
                val viaBridge = connectViaTgBridge(ProxyProto.Target(dstIp, dstPort, isDomain = false))
                if (viaBridge != null) {
                    if (firstPayload.isNotEmpty()) writeFirstFlightWithBypassBytes(viaBridge, firstPayload)
                    return@withContext viaBridge
                }
                // Мост упал — идём напрямую, чтобы соединение не сдохло впустую
            }

            val remoteIp = if (TunPackets.ipv4ToBytes(dstIp) != null) {
                dstIp
            } else {
                doh.resolve(dstIp)?.firstOrNull() ?: return@withContext null
            }
            val socket = runCatching {
                val s = Socket()
                socketProtector?.invoke(s)
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(InetAddress.getByName(remoteIp), dstPort), CONNECT_TIMEOUT_MS)
                s
            }.getOrNull() ?: return@withContext null
            if (firstPayload.isNotEmpty()) writeFirstFlightWithBypassBytes(socket, firstPayload)
            socket
        }

    /** Отправка готового первого flight (стратегия + фрагменты) в уже подключённый сокет. */
    private fun writeFirstFlightWithBypassBytes(remote: Socket, flight: ByteArray) {
        val fragments = if (flight.isNotEmpty() && flight[0] == 0x16.toByte()) {
            splitTlsClientHelloBySni(flight, strategy)
        } else {
            listOf(flight)
        }
        runCatching {
            val out = remote.getOutputStream()
            for (fragment in fragments) {
                if (fragment.isEmpty()) continue
                out.write(fragment)
                out.flush()
            }
        }.onFailure { Log.w(TAG, "first flight: $it") }
    }

    private suspend fun connectViaTgBridge(target: ProxyProto.Target): Socket? =
        withContext(Dispatchers.IO) {
            runCatching {
                val s = Socket()
                socketProtector?.invoke(s)
                s.tcpNoDelay = true
                s.connect(InetSocketAddress("127.0.0.1", tgBridgePort), 2_000)
                s.soTimeout = 5_000
                val remoteInput = s.getInputStream()
                val remoteOutput = s.getOutputStream()
                remoteOutput.write(byteArrayOf(0x05, 0x01, 0x00))
                remoteOutput.flush()
                val greet = ProxyProto.readFully(remoteInput, 2)
                if (greet == null || greet[0].toInt() != 5) {
                    s.close()
                    return@runCatching null
                }
                remoteOutput.write(ProxyProto.socksConnectRequest(target))
                remoteOutput.flush()
                val reply = ProxyProto.readFully(remoteInput, 10)
                val ok = reply != null && reply[0].toInt() == 5 && reply[1].toInt() == 0
                if (!ok) {
                    s.close()
                    return@runCatching null
                }
                s.soTimeout = 0
                VpnRuntime.log("Telegram → WS-мост 10808 (${target.host})")
                s
            }.getOrNull()
        }

    /**
     * Прочитать первый TLS Record клиента, применить стратегию обхода и отправить
     * план [BypassStrategies.plan] в защищённый сокет (`tcpNoDelay = true`).
     */
    private fun writeFirstFlightWithBypass(client: Socket, input: InputStream, remote: Socket) {
        try {
            client.soTimeout = 10_000
            val header = ProxyProto.readFully(input, 5) ?: return
            val isTls = (header[0].toInt() and 0xFF) == 0x16 &&
                (header[1].toInt() and 0xFF) == 0x03 &&
                (header[2].toInt() and 0xFF) in 1..3
            if (!isTls) {
                val out = remote.getOutputStream()
                out.write(header)
                out.flush()
                return
            }
            val recordLen = TlsClientHello.u16(header, 3)
            val payload = ProxyProto.readFully(input, recordLen) ?: run {
                val out = remote.getOutputStream()
                out.write(header)
                out.flush()
                return
            }
            val flight = header + payload
            val plan = BypassStrategies.plan(strategy, flight)
            val out = remote.getOutputStream()
            for (chunk in plan) {
                chunk.urgentByte?.let { urgent -> runCatching { remote.sendUrgentData(urgent) } }
                if (chunk.bytes.isNotEmpty()) {
                    out.write(chunk.bytes)
                    out.flush()
                }
                if (chunk.delayMs > 0) Thread.sleep(chunk.delayMs)
            }
            val sni = TlsClientHello.parseSni(flight)?.sni ?: "?"
            VpnRuntime.log("Обход «${strategy.title}» → $sni")
        } catch (e: Exception) {
            Log.w(TAG, "первый flight: $e")
        } finally {
            client.soTimeout = 0
        }
    }

    private suspend fun relay(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        remote: Socket,
    ) = coroutineScope {
        val remoteInput = remote.getInputStream()
        val remoteOutput = remote.getOutputStream()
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

    companion object {
        const val DEFAULT_PORT = 10809
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val TAG = "DpiBypass"

        /**
         * Первый TLS Record клиента → фрагменты по [strategy] (для [app.duo.home.vpn.tun.TunTcpForwarder]):
         * один валидный Record разрезается на два с разрезом посередине SNI; не-TLS и не-ClientHello
         * payload возвращается как есть. Список байтов пишется во внешний сокет последовательно.
         */
        fun splitTlsClientHelloBySni(payload: ByteArray, strategy: BypassStrategy): List<ByteArray> {
            if (payload.size < 5) return listOf(payload)
            // Заголовок TLS Handshake: тип 0x16, версия записи 0x03xx
            if (payload[0] != 0x16.toByte() || payload[1] != 0x03.toByte()) return listOf(payload)
            val recordLen = 5 + TlsClientHello.u16(payload, 3)
            if (recordLen < 5 || recordLen > payload.size) return listOf(payload)
            val record = payload.copyOfRange(0, recordLen)
            val rest = payload.copyOfRange(recordLen, payload.size)
            val fragments = BypassStrategies.plan(strategy, record)
                .map { it.bytes }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf(record) }
            return if (rest.isEmpty()) fragments else fragments + rest
        }
    }
}
