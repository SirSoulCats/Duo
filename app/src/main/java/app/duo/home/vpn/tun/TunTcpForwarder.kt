package app.duo.home.vpn.tun

import app.duo.home.vpn.VpnRuntime
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.engine.DnsOverHttps
import app.duo.home.vpn.engine.DohResolver
import app.duo.home.vpn.engine.DpiBypassProxyEngine
import app.duo.home.vpn.engine.IpPackets
import java.io.FileOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Лёгкий форвардер трафика tun0 → TCP (tun2socks-класс):
 *
 *  - `UDP 443 (QUIC)` — дроп, чтобы YouTube/Instagram уходили на TCP/TLS;
 *  - `UDP 53` — форвард на `1.1.1.1:53` через protect()-сокет, ответ возвращается в tun;
 *  - `TCP` — полноценные сессии: SYN → SYN-ACK в tun + защищённый исходящий сокет
 *    (5 с таймаут), PSH/ACK → наружу (первый TLS ClientHello прогоняется через
 *    [DpiBypassProxyEngine.splitTlsClientHelloBySni]), обратно — сегменты с seq/ack/checksum,
 *    FIN/RST закрывают сессию.
 *
 * Всё состояние — [ConcurrentHashMap] сессий; чистые парсеры вынесены в [TunPackets].
 */
class TunTcpForwarder(
    private val tunInput: InputStream,
    private val tunOutput: FileOutputStream,
    private val protectSocket: (Socket) -> Unit,
    private val protectDatagram: (DatagramSocket) -> Unit,
    private val strategy: () -> BypassStrategy = { BypassStrategy.TLS_RECORD_SPLIT },
    private val dpiEngine: () -> DpiBypassProxyEngine? = { null },
    private val doh: DohResolver = DohResolver(),
) {

    /** Ключ сессии: адреса и порты ИМЕННО так, как они лежат в пакете приложения → назначение. */
    data class FlowKey(val srcIp: String, val srcPort: Int, val dstIp: String, val dstPort: Int)

    private class TcpSession(
        val key: FlowKey,
        var ourSeq: Int,
        var theirSeq: Int,
    ) {
        val lock = Any()
        var remote: Socket? = null
        var synAckSent = false
        var firstFlightDone = false
        var appFin = false
        var finSent = false
        var closed = false
        val pending = java.io.ByteArrayOutputStream()
    }

    private val sessions = ConcurrentHashMap<FlowKey, TcpSession>()
    private val writeLock = Any()
    private var scope: CoroutineScope? = null
    private var readJob: Job? = null

    @Volatile
    var running: Boolean = false
        private set

    fun start(parentScope: CoroutineScope) {
        if (readJob?.isActive == true) return
        scope = parentScope
        running = true
        readJob = parentScope.launch { readLoop() }
    }

    fun stop() {
        running = false
        readJob?.cancel()
        readJob = null
        sessions.values.forEach { s -> runCatching { s.remote?.close() } }
        sessions.clear()
        VpnRuntime.tcpSessions = 0
        scope = null
    }

    // ------------------------------------------------------------ чтение tun0

    private suspend fun readLoop() {
        val buffer = ByteArray(32_767)
        while (running) {
            val len = try {
                tunInput.read(buffer)
            } catch (_: Exception) {
                break
            }
            if (len <= 0) break
            val packet = buffer.copyOf(len)
            VpnRuntime.onPacketFromTun()
            val header = TunPackets.parseIpv4(packet) ?: continue
            when (header.protocol) {
                IpPackets.PROTO_UDP -> handleUdp(packet)
                IpPackets.PROTO_TCP -> handleTcp(packet, header)
                else -> Unit // ICMP и прочее молча игнорируем
            }
        }
        running = false
    }

    private fun handleUdp(packet: ByteArray) {
        val d = IpPackets.parseUdpIpv4(packet) ?: return
        when (d.dstPort) {
            443 -> VpnRuntime.onQuicDropped() // QUIC → мусор, клиент уйдёт на TCP/TLS
            53 -> scope?.launch { forwardDns(d) }
            else -> Unit
        }
    }

    /**
     * DNS из tun: сначала прямой форвард на `1.1.1.1:53` (protect() ДО отправки),
     * фолбэк `8.8.8.8`; если оператор режет UDP/53 совсем — отвечаем сами через чистый
     * DoH (`https://1.1.1.1/dns-query`) с тем же id запроса приложения.
     */
    private fun forwardDns(query: IpPackets.UdpDatagram) {
        val direct = tryForwardDns(query, DOH_DNS) ?: tryForwardDns(query, "8.8.8.8")
        if (direct != null) {
            VpnRuntime.onDnsForwarded()
            writeTun(direct)
            return
        }
        val viaDoh = dnsResponseViaDoh(query)
        if (viaDoh != null) {
            VpnRuntime.log("UDP/53 не отвечает — DNS через DoH")
            VpnRuntime.onDnsForwarded()
            writeTun(viaDoh)
        }
    }

    /** Один форвард DNS-запроса на [resolver]: protect() → send → ответ пакетом в tun. */
    private fun tryForwardDns(query: IpPackets.UdpDatagram, resolver: String): ByteArray? =
        runCatching {
            DatagramSocket().use { sock ->
                protectDatagram(sock)
                sock.soTimeout = DNS_TIMEOUT_MS
                val payload = query.payload
                sock.send(DatagramPacket(payload, payload.size, InetAddress.getByName(resolver), 53))
                val buffer = ByteArray(2048)
                val response = DatagramPacket(buffer, buffer.size)
                sock.receive(response)
                IpPackets.buildUdpIpv4(
                    srcIp = query.dstIp,
                    dstIp = query.srcIp,
                    srcPort = query.dstPort,
                    dstPort = query.srcPort,
                    payload = buffer.copyOf(response.length),
                )
            }
        }.getOrNull()

    /** DoH-фолбэк: A-запрос приложения → DoH → DNS-ответ с тем же id → UDP-пакет в tun. */
    private fun dnsResponseViaDoh(query: IpPackets.UdpDatagram): ByteArray? {
        return runCatching {
            val payload = query.payload
            if (payload.size < 12) return null
            val parsed = DnsOverHttps.parseQueryName(payload) ?: return null
            val id = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
            val ips = doh.queryA(parsed.first, id) ?: return null
            val dnsResponse = DnsOverHttps.buildAResponse(payload, ips) ?: return null
            IpPackets.buildUdpIpv4(
                srcIp = query.dstIp,
                dstIp = query.srcIp,
                srcPort = query.dstPort,
                dstPort = query.srcPort,
                payload = dnsResponse,
            )
        }.getOrNull()
    }

    // ------------------------------------------------------------ TCP-сессии

    private fun handleTcp(packet: ByteArray, header: TunPackets.Ipv4Header) {
        val seg = TunPackets.parseTcp(packet, header) ?: return
        val key = FlowKey(header.srcIp, seg.srcPort, header.dstIp, seg.dstPort)

        if (seg.isRst) {
            sessions.remove(key)?.let { finishSession(it, sendRst = false) }
            return
        }
        if (seg.isSyn && !seg.isAck) {
            onSyn(key, header, seg)
            return
        }
        val session = sessions[key] ?: return
        synchronized(session.lock) {
            if (session.closed) return
            if (seg.payload.isNotEmpty()) onPayload(session, seg)
            // FIN может ехать вместе с payload — учёт seq: сначала данные, затем FIN
            if (seg.isFin) onFin(session, finSeq = seg.seq + seg.payload.size)
            // чистый ACK — ничего не делаем
        }
    }

    private fun onSyn(key: FlowKey, header: TunPackets.Ipv4Header, seg: TunPackets.TcpSegment) {
        val existing = sessions[key]
        if (existing != null) {
            // Ретрансмит SYN — повторяем SYN-ACK с тем же seq
            synchronized(existing.lock) {
                if (existing.synAckSent && !existing.closed) sendSynAck(existing)
            }
            return
        }
        val session = TcpSession(
            key = key,
            ourSeq = Random.nextInt(),
            theirSeq = seg.seq + 1, // SYN занимает один номер
        )
        sessions[key] = session
        VpnRuntime.tcpSessions = sessions.size
        synchronized(session.lock) { sendSynAck(session) }

        val scoping = scope ?: return
        scoping.launch {
            val remote = connectRemote(header.dstIp, seg.dstPort)
            if (remote == null) {
                synchronized(session.lock) { finishSession(session, sendRst = true) }
                return@launch
            }
            synchronized(session.lock) {
                if (session.closed) {
                    runCatching { remote.close() }
                    return@launch
                }
                session.remote = remote
            }
            flushPending(session)
            launch { readRemote(session, remote) }
        }
    }

    private fun sendSynAck(session: TcpSession) {
        if (session.synAckSent) return
        sendSegment(session, TunPackets.SYN or TunPackets.ACK, ByteArray(0))
        session.ourSeq += 1 // SYN занимает один номер
        session.synAckSent = true
    }

    /** Payload, пришедший до готовности исходящего сокета, копится и уходит пачкой после connect. */
    private fun onPayload(session: TcpSession, seg: TunPackets.TcpSegment) {
        if (seg.seq != session.theirSeq) {
            // Дубль/пробел — не двигаем окно, просто подтверждаем текущее состояние
            sendAck(session)
            return
        }
        session.theirSeq += seg.payload.size
        val remote = session.remote
        if (remote == null) {
            session.pending.write(seg.payload)
            sendAck(session)
            return
        }
        writeFirstFlight(session, seg.payload)
        sendAck(session)
    }

    private fun onFin(session: TcpSession, finSeq: Int) {
        when (finSeq) {
            session.theirSeq -> session.theirSeq += 1 // FIN занимает один номер
            session.theirSeq - 1 -> Unit // ретрансмит уже учтённого FIN
            else -> {
                sendAck(session)
                return
            }
        }
        session.appFin = true
        sendAck(session)
        val remote = session.remote
        if (remote == null) {
            finishSession(session, sendRst = false)
            return
        }
        runCatching { remote.shutdownOutput() }
        if (session.finSent) finishSession(session, sendRst = false)
    }

    /** Первый payload сессии: TLS ClientHello → разрез по SNI, иначе — как есть. */
    private fun writeFirstFlight(session: TcpSession, bytes: ByteArray) {
        val fragments = if (!session.firstFlightDone && bytes.isNotEmpty() && bytes[0] == 0x16.toByte()) {
            session.firstFlightDone = true
            DpiBypassProxyEngine.splitTlsClientHelloBySni(bytes, strategy())
        } else {
            session.firstFlightDone = true
            listOf(bytes)
        }
        for (fragment in fragments) {
            if (fragment.isEmpty()) continue
            writeToRemote(session, fragment)
        }
    }

    private fun flushPending(session: TcpSession) {
        val pending: ByteArray
        synchronized(session.lock) {
            if (session.closed) return
            pending = session.pending.toByteArray()
            session.pending.reset()
        }
        if (pending.isNotEmpty()) writeFirstFlight(session, pending)
    }

    private fun writeToRemote(session: TcpSession, bytes: ByteArray) {
        val remote = session.remote ?: return
        val ok = runCatching {
            synchronized(remote) {
                val out = remote.getOutputStream()
                out.write(bytes)
                out.flush()
            }
        }.isSuccess
        if (!ok) {
            synchronized(session.lock) { finishSession(session, sendRst = true) }
            return
        }
        VpnRuntime.addBytes(bytes.size.toLong())
    }

    /** Обратное направление: внешний сокет → сегменты в tun (≤1200 байт payload под MTU 1280). */
    private fun readRemote(session: TcpSession, remote: Socket) {
        try {
            val input = remote.getInputStream()
            val buf = ByteArray(1600)
            while (running) {
                val n = try {
                    input.read(buf)
                } catch (_: Exception) {
                    break
                }
                if (n <= 0) break
                VpnRuntime.addBytes(n.toLong())
                var off = 0
                while (off < n) {
                    val chunk = minOf(MAX_TCP_PAYLOAD, n - off)
                    synchronized(session.lock) {
                        if (session.closed) return
                        sendSegment(session, TunPackets.PSH or TunPackets.ACK, buf.copyOfRange(off, off + chunk))
                        session.ourSeq += chunk
                    }
                    off += chunk
                }
            }
            // Удалённая сторона закрылась — отправляем свой FIN
            synchronized(session.lock) {
                if (!session.closed && !session.finSent) {
                    sendSegment(session, TunPackets.FIN or TunPackets.ACK, ByteArray(0))
                    session.ourSeq += 1
                    session.finSent = true
                    if (session.appFin) finishSession(session, sendRst = false)
                }
            }
        } catch (_: Exception) {
            synchronized(session.lock) { finishSession(session, sendRst = true) }
        }
    }

    // ------------------------------------------------------------ исходящие пакеты в tun

    private fun sendAck(session: TcpSession) {
        sendSegment(session, TunPackets.ACK, ByteArray(0))
    }

    private fun sendSegment(session: TcpSession, flags: Int, payload: ByteArray) {
        val key = session.key
        val packet = TunPackets.buildIpv4TcpPacket(
            srcIp = key.dstIp,
            dstIp = key.srcIp,
            srcPort = key.dstPort,
            dstPort = key.srcPort,
            seq = session.ourSeq,
            ack = session.theirSeq,
            flags = flags,
            payload = payload,
        ) ?: return
        writeTun(packet)
    }

    private fun writeTun(packet: ByteArray) {
        VpnRuntime.onPacketToTun()
        synchronized(writeLock) {
            runCatching {
                tunOutput.write(packet)
                tunOutput.flush()
            }
        }
    }

    private fun finishSession(session: TcpSession, sendRst: Boolean) {
        if (session.closed) return
        session.closed = true
        if (sendRst) sendSegment(session, TunPackets.RST or TunPackets.ACK, ByteArray(0))
        runCatching { session.remote?.close() }
        sessions.remove(session.key, session)
        VpnRuntime.tcpSessions = sessions.size
    }

    // ------------------------------------------------------------ исходящее соединение

    /**
     * Новое исходящее соединение из tun. Путь через [DpiBypassProxyEngine.handleTunSocketFlow]:
     * Telegram → WebSocket-мост, остальные → DoH + защищённый сокет. Если движок недоступен —
     * прямой connect (`protect()` до connect, `tcpNoDelay`, таймаут 5 с).
     */
    private suspend fun connectRemote(dstIp: String, dstPort: Int): Socket? {
        dpiEngine()?.let { dpi ->
            return dpi.handleTunSocketFlow(dstIp, dstPort, firstPayload = ByteArray(0))
        }
        return withContext(Dispatchers.IO) {
            val target = if (TunPackets.ipv4ToBytes(dstIp) != null) {
                dstIp
            } else {
                doh.resolve(dstIp)?.firstOrNull() ?: return@withContext null
            }
            runCatching {
                val socket = Socket()
                protectSocket(socket)
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(target, dstPort), CONNECT_TIMEOUT_MS)
                socket
            }.getOrNull()
        }
    }

    companion object {
        private const val MAX_TCP_PAYLOAD = 1200
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val DNS_TIMEOUT_MS = 3_000
        private const val DOH_DNS = "1.1.1.1"
    }
}
