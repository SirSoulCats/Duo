package app.duo.home.vpn.masque

import android.content.Context
import android.os.Build
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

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

    private const val API_BASE = "https://api.cloudflareclient.com/v0a4471"
    private const val CLIENT_VERSION = "a-6.35-4471" // как у usque/официального клиента
    private const val USER_AGENT = "WARP for Android"
    private val JSON = "application/json; charset=UTF-8".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Регистрация + энролл MASQUE-ключа. Блокирующая (вызывать с IO-диспетчера). */
    fun registerBlocking(): WarpDevice {
        val keyPair = MasqueCert.generateKeyPair()
        val spkiB64 = android.util.Base64.encodeToString(
            MasqueCert.spkiOf(keyPair.public), android.util.Base64.NO_WRAP,
        )

        // 1. Создание устройства (минимальное тело, как у warp-reg.sh: {key,tos})
        val fakeWgKey = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val regBody = JSONObject()
            .put("key", android.util.Base64.encodeToString(fakeWgKey, android.util.Base64.NO_WRAP))
            .put("key_type", "curve25519")
            .put("tunnel_type", "wireguard")
            .put("tos", System.currentTimeMillis() / 1000)
            .put("install_id", "")
            .put("fcm_token", "")
            .put("serial_number", "")
            .put("model", Build.MODEL ?: "")
            .put("manufacturer", Build.MANUFACTURER ?: "")
            .put("os_version", Build.VERSION.RELEASE ?: "")
            .put("locale", Locale.getDefault().toLanguageTag())
        val reg = client.newCall(
            request("/reg").post(regBody.toString().toRequestBody(JSON)).build(),
        ).execute()
        val regJson = readObject(reg)
        val deviceId = regJson.getString("id")
        val token = regJson.getString("token")

        // 2. Переключение на MASQUE-ключ (P-256)
        val enrollBody = JSONObject()
            .put("key", spkiB64)
            .put("key_type", "secp256r1")
            .put("tunnel_type", "masque")
        val enroll = client.newCall(
            request("/reg/$deviceId", token)
                .patch(enrollBody.toString().toRequestBody(JSON)).build(),
        ).execute()
        readObject(enroll) // 2xx; тело может быть устройством или пустым

        // 3. Полный конфиг: адреса туннеля + пин ключ эндпоинта
        val cfgResp = client.newCall(
            request("/reg/$deviceId", token).get().build(),
        ).execute()
        val cfg = readObject(cfgResp)
        val config = cfg.optJSONObject("config")
            ?: throw IllegalStateException("WARP: в ответе нет config")
        val addresses = config.optJSONObject("interface")?.optJSONObject("addresses")
        val tunnelV4 = addresses?.optString("v4")?.substringBefore('/')?.takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("WARP: нет туннельного IPv4")
        val tunnelV6 = addresses.optString("v6").substringBefore('/')
        val peers = config.optJSONArray("peers")
        val edgeKey = peers?.optJSONObject(0)?.optString("public_key")?.takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("WARP: нет ключа MASQUE-эндпоинта")
        val warpEnabled = cfg.optBoolean("warp_enabled", true)
        if (!warpEnabled) throw IllegalStateException("WARP: warp_enabled=off")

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

    private fun request(path: String, token: String? = null): Request.Builder =
        Request.Builder()
            .url(API_BASE + path)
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
            throw IllegalStateException("WARP API " + resp.code + detail)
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
