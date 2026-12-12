package app.duo.home.vpn.masque

import android.content.Context
import android.util.Base64
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import app.duo.home.data.vpn.DuoVpnNative
import app.duo.home.vpn.VpnRuntime

/**
 * WARP MASQUE (H2/TCP) — второй транспорт Duo для направлений, заблокированных
 * на уровне маршрута (SYN-чёрные дыры: Telegram DC, Meta). Пока туннель поднят,
 * нативный движок шлёт IP-пакеты этих целей через [masqueOutbound] (C→Kotlin),
 * а входящие пакеты возвращаются в движок через [DuoVpnNative.masquePacket].
 *
 * Жизненный цикл: регистрация устройства (бесплатно, анонимно) → TLS1.3+mTLS →
 * HTTP/2 CONNECT-IP → капсулы с сырыми IP. Реконнект с бэкоффом; обрыв туннеля
 * сбрасывает mtcp-сессии в движке (приложения видят закрытие и ретраят).
 */
internal object MasqueTunnel {

    enum class State { IDLE, REGISTERING, CONNECTING, UP, RECONNECTING }

    data class Status(
        val state: State = State.IDLE,
        val wanted: Boolean = false,
        val endpoint: String = "",
        val bytesUp: Long = 0,
        val bytesDown: Long = 0,
        val packetsOut: Long = 0,
        val packetsIn: Long = 0,
        val reconnects: Int = 0,
        val lastError: String = "",
        val tunnelV4: String = "",
        /** Фаза регистрации для UI («POST /reg» и т.п.). */
        val phase: String = "",
    )

    /**
     * SNI туннеля: основной — как у официального клиента; запасной — `cdnjs.cloudflare.com`
     * (патч из4PDA: часть операторов глушит TLS по SNI `consumer-masque…`, при этом
     * L3-эндпоинт SNI не валидирует — соединение проходит на любом).
     */
    private val SNIS = listOf(
        "consumer-masque.cloudflareclient.com",
        "cdnjs.cloudflare.com",
    )

    /** H2-эндпоинты consumer WARP: 162.159.198.0/24 (кроме .1), TCP. */
    private val ENDPOINTS = listOf(
        "162.159.198.2" to 443,
        "162.159.198.10" to 443,
        "162.159.198.2" to 8095,
        "162.159.198.10" to 8095,
    )

    private const val PREFS = "warp_masque"
    private const val KEY_WANTED = "wanted"

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status

    @Volatile private var running = false
    @Volatile private var appContext: Context? = null
    @Volatile private var protectFn: ((Socket) -> Boolean)? = null
    @Volatile private var currentSsl: SSLSocket? = null
    private var worker: Thread? = null
    private val outQueue = LinkedBlockingQueue<ByteArray>(4096)
    private val dropped = AtomicLong()

    // ---------------------------------------------------------- публичное API

    fun isWanted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_WANTED, false)

    fun setWanted(context: Context, wanted: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_WANTED, wanted).apply()
        _status.value = _status.value.copy(wanted = wanted)
        if (!wanted) stop() // выключение = гасим туннель сразу; включение ждёт старта VPN
    }

    /** Поднять туннель (идемпотентно). [protect] — VpnService.protect, чтобы не петлить в tun0. */
    fun start(context: Context, protect: (Socket) -> Boolean) {
        if (running) return
        running = true
        appContext = context.applicationContext
        protectFn = protect
        _status.value = _status.value.copy(wanted = true, state = State.CONNECTING, lastError = "")
        // worker ПЕРЕД start(): иначе новый поток не увидит себя в поле и сразу выйдет
        val t = Thread({ loop() }, "masque-tunnel").apply { isDaemon = true }
        worker = t
        t.start()
    }

    fun stop() {
        if (!running && worker == null) return
        running = false
        runCatching { currentSsl?.close() }
        worker = null
        _status.value = _status.value.copy(state = State.IDLE, endpoint = "")
        runCatching { DuoVpnNative.configureMasque(false, "") }
    }

    /** Вызывается из C (pthread движка): IP-пакет из туннеля → mtcp. */
    @JvmStatic
    fun masqueOutbound(pkt: ByteArray) {
        if (!running) return
        if (!outQueue.offer(pkt)) {
            dropped.incrementAndGet()
        }
    }

    // ---------------------------------------------------------- регистрация

    private fun ensureDevice(): WarpDevice {
        val ctx = appContext ?: throw IllegalStateException("нет контекста")
        WarpStore.load(ctx)?.let { return it }
        setState(State.REGISTERING)
        VpnRuntime.log("masque: регистрация устройства WARP…")
        // protect + фаза: контрольный запрос идёт мимо tun0 (иначе «Read timed out»
        // от движка на пути), а UI показывает, какой шаг висит
        val dev = WarpRegistrar.registerBlocking(protectFn) { phase ->
            _status.value = _status.value.copy(phase = phase)
        }
        WarpStore.save(ctx, dev)
        VpnRuntime.log("masque: устройство ${dev.deviceId.take(8)}… туннельный IP ${dev.tunnelV4}")
        return dev
    }

    // ---------------------------------------------------------- основной цикл

    private fun setState(s: State, endpoint: String = _status.value.endpoint) {
        _status.value = _status.value.copy(state = s, endpoint = endpoint)
    }

    private fun loop() {
        val self = Thread.currentThread()
        var backoffMs = 1_000L
        var first = true
        // worker === self: stop()+start() подхватил новый поток — этот выходит
        while (running && worker === self) {
            var configured = false
            try {
                setState(if (first) State.CONNECTING else State.RECONNECTING)
                first = false
                val dev = ensureDevice()
                if (!running || worker !== self) break

                // TLS + mTLS (сертификат на 24 ч — генерируем на каждое рукопожатие,
                // как официальный клиент) + пин ключа эндпоинта; перебор endpoint × SNI
                val (sslSock, endpoint) = connectTls(dev)
                if (!running || worker !== self) {
                    runCatching { sslSock.close() }
                    break
                }
                currentSsl = sslSock
                sslSock.soTimeout = 60_000
                sslSock.tcpNoDelay = true

                val h2 = MinimalH2(sslSock.getInputStream(), sslSock.getOutputStream()) { pkt ->
                    onInboundPacket(pkt.size)
                    runCatching { DuoVpnNative.masquePacket(pkt) }
                }
                h2.transportHandshake()
                h2.sendConnect()
                h2.awaitConnectResponse()
                if (!running || worker !== self) {
                    runCatching { sslSock.close() }
                    break
                }

                // Туннель поднят — разрешаем маршрутизацию чёрных дыр через него
                DuoVpnNative.configureMasque(true, dev.tunnelV4)
                configured = true
                setState(State.UP, endpoint)
                VpnRuntime.log("masque: туннель UP $endpoint → ${dev.tunnelV4}")
                _status.value = _status.value.copy(tunnelV4 = dev.tunnelV4)
                backoffMs = 1_000

                // Насос исходящих пакетов из движка + keepalive-PING каждые10с
                // (защита от серверного idle-таймаута; таймаут чтения 60 с слишком долго)
                val writer = Thread {
                    var lastPingAt = System.currentTimeMillis()
                    while (running && worker === self) {
                        val pkt = try {
                            outQueue.poll(1, TimeUnit.SECONDS)
                        } catch (ie: InterruptedException) {
                            break
                        }
                        if (pkt == null) {
                            val now = System.currentTimeMillis()
                            // 5 с: серверный idle-обрыв видим на ~8-9 с жизни —
                            // PING через 10 с опаздывал и не спасал соединение.
                            if (now - lastPingAt >= 5_000) {
                                runCatching { h2.sendPing() }
                                lastPingAt = now
                            }
                            continue
                        }
                        try {
                            h2.sendDataPacket(pkt)
                            _status.value = _status.value.copy(
                                packetsOut = _status.value.packetsOut + 1,
                                bytesUp = _status.value.bytesUp + pkt.size,
                            )
                        } catch (e: Throwable) {
                            // Первопричина обрыва («окно не растёт»/write) — раньше
                            // терялась: читатель логировал лишь «Socket closed».
                            VpnRuntime.log("masque: writer: ${e.message ?: e.javaClass.simpleName}")
                            runCatching { sslSock.close() } // будим читателя → реконнект
                            break
                        }
                    }
                }.apply { isDaemon = true; name = "masque-writer"; start() }

                try {
                    h2.runLoop {}
                } finally {
                    writer.interrupt()
                    runCatching { writer.join(500) }
                }
                throw IllegalStateException("туннель закрыт")
            } catch (e: Throwable) {
                runCatching { currentSsl?.close() }
                currentSsl = null
                if (configured || _status.value.state == State.UP) {
                    runCatching { DuoVpnNative.configureMasque(false, "") }
                }
                if (!running || worker !== self) break
                val msg = e.message ?: e.javaClass.simpleName
                val cause = generateSequence(e) { it.cause }.mapNotNull { it.message }
                    .distinct().joinToString(" ← ").ifEmpty { "-" }
                _status.value = _status.value.copy(
                    state = State.RECONNECTING,
                    endpoint = "",
                    lastError = msg,
                    reconnects = _status.value.reconnects + 1,
                )
                VpnRuntime.log("masque: $msg — реконнект через ${backoffMs / 1000} с (cause: $cause)")
                try {
                    Thread.sleep(backoffMs)
                } catch (ie: InterruptedException) {
                    break
                }
                backoffMs = (backoffMs * 2).coerceAtMost(30_000)
            }
        }
        if (worker === self) {
            setState(State.IDLE, "")
            VpnRuntime.log("masque: остановлен")
        }
    }

    /**
     * TCP до эндпоинта + TLS-хендшейк с перебором endpoint × SNI.
     * Если TCP жив, а TLS умирает/висит — почти наверняка DPI-глушение по SNI:
     * пробуем запасной SNI на том же endpoint; мёртвый endpoint пропускаем сразу.
     * Handshake-limited8 с: зависший рукопожатие не держит цикл минутами.
     */
    private fun connectTls(dev: WarpDevice): Pair<SSLSocket, String> {
        val protect = protectFn ?: throw IllegalStateException("нет protect()")
        var lastErr: Exception? = null
        for ((host, port) in ENDPOINTS) {
            for (sni in SNIS) {
                val s = Socket()
                try {
                    protect(s) // ДО connect — иначе петля через tun0
                    s.connect(InetSocketAddress(host, port), 4_000)
                } catch (e: Exception) {
                    runCatching { s.close() }
                    lastErr = e
                    break // endpoint недоступен — SNI бессмысленно пробовать
                }
                try {
                    s.soTimeout = 8_000 // TLS-handshake: ТСПУ-глушение → таймаут, не висит
                    val ssl = tlsHandshake(s, dev, sni)
                    return ssl to "$host:$port · $sni"
                } catch (e: Exception) {
                    runCatching { s.close() }
                    lastErr = e
                    // TCP жив, TLS умер/повис → следующий SNI на этом endpoint
                }
            }
        }
        throw lastErr ?: IllegalStateException("нет эндпоинтов")
    }

    private fun tlsHandshake(raw: Socket, dev: WarpDevice, sni: String): SSLSocket {
        val ctx = sslContext(dev)
        val ssl = ctx.socketFactory.createSocket(raw, sni, 443, true) as SSLSocket
        setAlpnH2(ssl)
        ssl.startHandshake()
        if (ssl.applicationProtocol != "h2") {
            throw IllegalStateException("ALPN=${ssl.applicationProtocol}, нужен h2")
        }
        return ssl
    }

    /**
     * Предложить ALPN `h2`. Прямой вызов `SSLSocket.setApplicationProtocols` в части
     * compileSdk не резолвится Kotlin'ом (okhttp#5710) — зовём рефлексией; рантайм
     * Android 24+ (Conscrypt) метод имеет. Запасной путь — через SSLParameters.
     */
    private fun setAlpnH2(ssl: SSLSocket) {
        val setter = runCatching {
            SSLSocket::class.java.getMethod("setApplicationProtocols", Array<String>::class.java)
        }.getOrNull()
        if (setter != null) {
            setter.invoke(ssl, arrayOf("h2"))
            return
        }
        val params = ssl.sslParameters
        val m = SSLParameters::class.java
            .getMethod("setApplicationProtocols", Array<String>::class.java)
        m.invoke(params, arrayOf("h2"))
        ssl.sslParameters = params
    }

    private fun sslContext(dev: WarpDevice): SSLContext {
        // Клиентский ключ + свежий самоподписанный сертификат (24 ч)
        val kf = KeyFactory.getInstance("EC")
        val priv = kf.generatePrivate(
            PKCS8EncodedKeySpec(Base64.decode(dev.privateKeyB64, Base64.NO_WRAP)),
        )
        val pub = kf.generatePublic(
            X509EncodedKeySpec(Base64.decode(dev.spkiB64, Base64.NO_WRAP)),
        )
        val cert = MasqueCert.buildSelfSigned(priv, pub)
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("m", priv, charArrayOf('d', 'u', 'o'), arrayOf(
                java.security.cert.CertificateFactory.getInstance("X.509")
                    .generateCertificate(java.io.ByteArrayInputStream(cert)),
            ))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, charArrayOf('d', 'u', 'o'))

        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, arrayOf(pinTrust(dev.edgePubKeyPem)), SecureRandom())
        return ctx
    }

    /** Пиннинг SPKI серверного сертификата (hostname не проверяется — SNI может быть любым). */
    private fun pinTrust(edgePem: String): X509TrustManager {
        val expected = pemToSpki(edgePem)
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull() ?: throw CertificateException("пустая цепочка")
                if (!leaf.publicKey.encoded.contentEquals(expected)) {
                    throw CertificateException("SPKI не совпал с пином WARP-эндпоинта")
                }
            }
        }
    }

    private fun pemToSpki(pem: String): ByteArray {
        val body = pem
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace(Regex("\\s"), "")
        return Base64.decode(body, Base64.NO_WRAP)
    }

    /** Счётчики для секции диагностики [8]. */
    fun onInboundPacket(size: Int) {
        _status.value = _status.value.copy(
            packetsIn = _status.value.packetsIn + 1,
            bytesDown = _status.value.bytesDown + size,
        )
    }
}
