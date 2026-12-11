package app.duo.home.vpn.masque

import android.content.Context
import android.os.Build
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.net.SocketFactory
import org.json.JSONObject
import app.duo.home.vpn.VpnRuntime

/**
 * Устройство WARP, энролленное для MASQUE (бесплатно, анонимно, без аккаунта).
 *
 * Регистрация по обратно-инжиниренному API Cloudflare (wgcf/usque, 2026):
 *  1. `POST /v0a4471/reg` — создаёт устройство (фиктивный curve25519-ключ),
 *     возвращает `id` + `token` (единственный раз);
 *  2. `PATCH /v0a4471/reg/{id}` — переключает ключ на P-256 (secp256r1/masque);
 *  3. `GET  /v0a4471/reg/{id}` — полный конфиг: туннельные адреса и
 *     `config.peers[0].public_key` — пин ключ MASQUE-эндпоинта (PEM SPKI).
 *
 * Заголовки копируются из официального Android-клиента; на Android OkHttp
 * ходит через Conscrypt — фингерпринт TLS родной для WARP API (wgcf на
 * десктопе ловил отказы именно из-за чужого фингерпринта).
 */
internal data class WarpDevice(
    val deviceId: String,
    val token: String,
    /** PKCS#8 DER приватного P-256 ключа (base64). */
    val privateKeyB64: String,
    /** SPKI-DER публичного ключа (base64) — то, что энроллено в API. */
    val spkiB64: String,
    /** Туннельный IPv4 устройства (например 172.16.0.2) — src для mtcp-пакетов. */
    val tunnelV4: String,
    val tunnelV6: String,
    /** PEM SPKI ключа MASQUE-эндпоинта — пиннинг серверного сертификата. */
    val edgePubKeyPem: String,
    val createdAt: Long,
)

internal object WarpRegistrar {

    /**
     * Хосты WARP API в порядке попытки. В РФ ТСПУ глушит TLS по SNI
     * `api.cloudflareclient.com` (TCP открывается, рукопожатие висит до таймаута —
     * usque#151, axiom#29, Hiddify#5742): `api.devices.cloudflare.com` — официальный
     * домен Cloudflare той же инфраструктуры, consumer-регистрацию обрабатывает.
     * Фоллбэк по паттерну usque: сетевая ошибка/таймаут/5xx/429 → запасной хост.
     */
    private val API_HOSTS = listOf(
        "api.devices.cloudflare.com",
        "api.cloudflareclient.com",
    )
    private const val API_VERSION = "v0a4471"
    private const val CLIENT_VERSION = "a-6.35-4471" // как у usque/официального клиента
    private const val USER_AGENT = "WARP for Android"
    private val JSON = "application/json; charset=UTF-8".toMediaType()

    /** HTTP-ошибка WARP API; [code] — для решения «фоллбэк или фатально». */
    internal class ApiException(val code: Int, message: String) : IllegalStateException(message)

    /**
     * Фоллбэк-хост нужен при сетевой ошибке/таймауте (DPI-глушение), HTTP5xx и429.
     * Прочие4xx — осознанный ответ сервера: смена хоста не поможет.
     */
    internal fun isRetryable(e: Throwable): Boolean = when (e) {
        is java.io.IOException -> true // connect/read/SSL timeout, обрыв
        is ApiException -> e.code == 429 || e.code in 500..599
        else -> false
    }

    /**
     * Регистрация + энролл MASQUE-ключа. Блокирующая (вызывать с IO-диспетчера).
     *
     * [protect] — VpnService.protect: контрольный запрос идёт мимо tun0, «как у
     * браузера» — иначе движок/desync на пути ломает его («Read timed out», v0.8.6).
     * [onPhase] — фаза для UI («Регистрация WARP: POST /reg…»).
     */
    fun registerBlocking(
        protect: ((Socket) -> Boolean)? = null,
        onPhase: (String) -> Unit = {},
    ): WarpDevice {
        val http = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            // одна попытка на хост: DPI-глушение → быстро таймаут и фоллбэк, а не45 с ожидания
            .callTimeout(12, TimeUnit.SECONDS)
            .socketFactory(object : SocketFactory() {
                // На Android ВСЕ перегрузки createSocket abstract (AOSP) — реализуем
                // все; каждая незащищённая попытка роняет запрос обратно в tun0.
                private fun fresh(): Socket {
                    val s = Socket()
                    protect?.invoke(s) // ДО connect — иначе петля через tun0
                    return s
                }

                override fun createSocket(): Socket = fresh()
                override fun createSocket(host: String, port: Int): Socket =
                    fresh().apply { connect(InetSocketAddress(host, port)) }
                override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
                    fresh().apply {
                        bind(InetSocketAddress(localHost, localPort))
                        connect(InetSocketAddress(host, port))
                    }
                override fun createSocket(host: InetAddress, port: Int): Socket =
                    fresh().apply { connect(InetSocketAddress(host, port)) }
                override fun createSocket(
                    address: InetAddress,
                    port: Int,
                    localAddress: InetAddress,
                    localPort: Int,
                ): Socket = fresh().apply {
                    bind(InetSocketAddress(localAddress, localPort))
                    connect(InetSocketAddress(address, port))
                }
            })
            .build()
        val keyPair = MasqueCert.generateKeyPair()
        val spkiB64 = android.util.Base64.encodeToString(
            MasqueCert.spkiOf(keyPair.public), android.util.Base64.NO_WRAP,
        )

        // 1. Создание устройства. Формат тела — как в usque (эталон, проверен против
        // реального API через fallback-хост в РФ): `tos` — RFC3339-строка с мс
        // (число API отвергает: 400 «Invalid registration request»), `serial_number` —
        // hex из 8 случайных байт, без лишних полей (manufacturer и т.п.).
        val fakeWgKey = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val tos = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .format(java.util.Date())
        val serial = ByteArray(8)
            .also { java.security.SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        val regBody = JSONObject()
            .put("key", android.util.Base64.encodeToString(fakeWgKey, android.util.Base64.NO_WRAP))
            .put("install_id", "")
            .put("fcm_token", "")
            .put("tos", tos)
            .put("model", (Build.MODEL ?: "Android").trim().take(128))
            .put("serial_number", serial)
            .put("os_version", "")
            .put("key_type", "curve25519")
            .put("tunnel_type", "wireguard")
            .put("locale", Locale.getDefault().toLanguageTag().take(32))
        // Один запрос с фоллбэком по хостам: успешный хост запоминается —
        // PATCH/GET идут на него же (паттерн usque: «последующие запросы — на ответивший»)
        var activeHost: String? = null
        fun callJson(phase: String, make: (host: String) -> Request): JSONObject {
            onPhase(phase)
            val order = buildList {
                activeHost?.let { add(it) }
                API_HOSTS.forEach { if (it != activeHost) add(it) }
            }
            var lastErr: Exception? = null
            for (host in order) {
                val t0 = System.currentTimeMillis()
                try {
                    val obj = readObject(http.newCall(make(host)).execute())
                    VpnRuntime.log("masque: reg $phase @$host — ok, ${System.currentTimeMillis() - t0} мс")
                    activeHost = host
                    return obj
                } catch (e: Exception) {
                    val ms = System.currentTimeMillis() - t0
                    //4xx от нештатного хоста devices — пробуем штатный: контракт мог
                    // не подойти (usque фоллбэчит только сеть/5xx/429, нам шире)
                    val mismatch = e is ApiException && e.code in 400..499 &&
                        host == API_HOSTS.first()
                    val retry = isRetryable(e) || mismatch
                    val next = retry && host != order.last()
                    VpnRuntime.log(
                        "masque: reg $phase @$host — ${e.javaClass.simpleName}: ${e.message} (${ms} мс)" +
                            if (next) " → запасной хост" else "",
                    )
                    if (!retry) throw IllegalStateException("регистрация[$phase]@$host: ${e.message}", e)
                    lastErr = e
                }
            }
            throw IllegalStateException(
                "регистрация[$phase]: все хосты API недоступны " +
                    "(${lastErr?.javaClass?.simpleName}: ${lastErr?.message})",
                lastErr,
            )
        }

        val regJson = callJson("POST /reg") { host ->
            request(host, "/reg").post(regBody.toString().toRequestBody(JSON)).build()
        }
        val deviceId = regJson.getString("id")
        val token = regJson.getString("token")

        // 2. Переключение на MASQUE-ключ (P-256)
        val enrollBody = JSONObject()
            .put("key", spkiB64)
            .put("key_type", "secp256r1")
            .put("tunnel_type", "masque")
        // 2xx; тело может быть устройством или пустым
        callJson("PATCH ключа") { host ->
            request(host, "/reg/$deviceId", token)
                .patch(enrollBody.toString().toRequestBody(JSON)).build()
        }

        // 3. Полный конфиг: адреса туннеля + пин ключ эндпоинта
        val cfg = callJson("GET конфига") { host ->
            request(host, "/reg/$deviceId", token).get().build()
        }
        val config = cfg.optJSONObject("config")
            ?: throw IllegalStateException("WARP: в ответе нет config")
        val addresses = config.optJSONObject("interface")?.optJSONObject("addresses")
        val tunnelV4 = addresses?.optString("v4")?.substringBefore('/')?.takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("WARP: нет туннельного IPv4")
        val tunnelV6 = addresses.optString("v6").substringBefore('/')
        val peers = config.optJSONArray("peers")
        val edgeKey = peers?.optJSONObject(0)?.optString("public_key")?.takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("WARP: нет ключа MASQUE-эндпоинта")
        // warp_enabled=false — состояние WireGuard-режима аккаунта (хост devices
        // создаёт аккаунт именно так); на MASQUE-энролл (PATCH уже прошёл), пин
        // ключа и туннельные адреса не влияет — регистрацию не роняем
        if (!cfg.optBoolean("warp_enabled", true)) {
            VpnRuntime.log("masque: warp_enabled=off (WireGuard-режим аккаунта) — на MASQUE не влияет")
        }

        return WarpDevice(
            deviceId = deviceId,
            token = token,
            privateKeyB64 = android.util.Base64.encodeToString(
                keyPair.private.encoded, android.util.Base64.NO_WRAP,
            ),
            spkiB64 = spkiB64,
            tunnelV4 = tunnelV4,
            tunnelV6 = tunnelV6,
            edgePubKeyPem = edgeKey,
            createdAt = System.currentTimeMillis(),
        )
    }

    suspend fun register(): WarpDevice = withContext(Dispatchers.IO) { registerBlocking() }

    private fun request(host: String, path: String, token: String? = null): Request.Builder =
        Request.Builder()
            .url("https://$host/$API_VERSION$path")
            .header("User-Agent", USER_AGENT)
            .header("CF-Client-Version", CLIENT_VERSION)
            .header("Content-Type", JSON.toString())
            .apply { if (token != null) header("Authorization", "Bearer $token") }

    private fun readObject(resp: okhttp3.Response): JSONObject {
        // Паттерн как в DohResolver: Response.use + body?.string() (okhttp4)
        val body = resp.use { r -> r.body?.string() } ?: ""
        if (!resp.isSuccessful) {
            var msg: String? = null
            try {
                val err = JSONObject(body)
                msg = err.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
            } catch (_: Exception) {
                // не JSON — покажем сырой обрезок
            }
            val detail = if (msg.isNullOrEmpty()) ": " + body.take(200) else ": $msg"
            throw ApiException(resp.code, "WARP API " + resp.code + detail)
        }
        if (body.isBlank()) return JSONObject()
        return JSONObject(body)
    }
}

/** Хранение устройства в SharedPreferences (один ключ — JSON). */
internal object WarpStore {
    private const val PREFS = "warp_masque"
    private const val KEY_DEVICE = "device"

    fun load(context: Context): WarpDevice? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DEVICE, null) ?: return null
        return runCatching {
            val j = JSONObject(raw)
            WarpDevice(
                deviceId = j.getString("id"),
                token = j.getString("token"),
                privateKeyB64 = j.getString("priv"),
                spkiB64 = j.getString("spki"),
                tunnelV4 = j.getString("v4"),
                tunnelV6 = j.optString("v6"),
                edgePubKeyPem = j.getString("edge"),
                createdAt = j.optLong("created"),
            )
        }.getOrNull()
    }

    fun save(context: Context, d: WarpDevice) {
        val j = JSONObject()
            .put("id", d.deviceId)
            .put("token", d.token)
            .put("priv", d.privateKeyB64)
            .put("spki", d.spkiB64)
            .put("v4", d.tunnelV4)
            .put("v6", d.tunnelV6)
            .put("edge", d.edgePubKeyPem)
            .put("created", d.createdAt)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_DEVICE, j.toString()).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_DEVICE).apply()
    }
}
