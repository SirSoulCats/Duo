package app.duo.home.notifications

import android.content.Context
import android.util.Base64
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Прямая отправка FCM-сообщений с устройства партнёру (FCM HTTP v1) без сервера и Cloud Functions — 0 ₽.
 *
 * Ключ сервисного аккаунта Firebase кладётся в `assets/fcm_service_account.json` (в репозиторий не попадает,
 * подставляется только в локальной сборке — docs/SETUP.md, Шаг 6; ни один CI-workflow ключ в APK не кладёт,
 * S1 закрыт, релиз-хвост PR-8). Если файла нет, прямая отправка молча отключена и работает фоновая
 * проверка раз в 15 минут.
 *
 * Токен доступа получаем сами: JWT RS256 → oauth2.googleapis.com/token, кэш до истечения.
 */
@Singleton
class FcmDirectSender @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private data class ServiceAccount(val projectId: String, val clientEmail: String, val privateKey: PrivateKey)

    private val account: ServiceAccount? by lazy { loadAccount() }
    private val mutex = Mutex()
    private var cachedToken: String? = null
    private var tokenExpiresAt: Long = 0L

    /** Настроен ли прямой push (есть ли ключ сервисного аккаунта в сборке). */
    val isConfigured: Boolean get() = account != null

    /**
     * Отправить data-сообщение на устройства по токенам. Возвращает число успешно отправленных.
     * Никогда не бросает: любые сетевые/авторизационные ошибки — просто 0.
     */
    suspend fun send(tokens: List<String>, data: Map<String, String>, highPriority: Boolean = true): Int = withContext(Dispatchers.IO) {
        val acc = account ?: return@withContext 0
        val targets = tokens.filter { it.isNotBlank() }.distinct()
        if (targets.isEmpty()) return@withContext 0
        val access = runCatching { accessToken(acc) }.getOrElse { e -> Log.w(TAG, "Нет токена доступа FCM", e); return@withContext 0 }
        var ok = 0
        targets.forEach { token ->
            val body = JSONObject().put(
                "message",
                JSONObject()
                    .put("token", token)
                    .put("data", JSONObject(data))
                    .put("android", JSONObject().put("priority", if (highPriority) "high" else "normal").put("ttl", "3600s")),
            )
            val result = runCatching {
                post(
                    url = "https://fcm.googleapis.com/v1/projects/${acc.projectId}/messages:send",
                    body = body.toString(),
                    contentType = "application/json; charset=UTF-8",
                    bearer = access,
                )
            }
            result.onSuccess { ok++ }.onFailure { e -> Log.w(TAG, "FCM send failed", e) }
        }
        ok
    }

    private suspend fun accessToken(acc: ServiceAccount): String = mutex.withLock {
        val now = System.currentTimeMillis()
        cachedToken?.takeIf { now < tokenExpiresAt - 60_000L }?.let { return it }
        val iat = now / 1000
        val header = base64Url("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val claims = base64Url(
            JSONObject()
                .put("iss", acc.clientEmail)
                .put("scope", "https://www.googleapis.com/auth/firebase.messaging")
                .put("aud", TOKEN_URL)
                .put("iat", iat)
                .put("exp", iat + 3600)
                .toString().toByteArray(),
        )
        val unsigned = "$header.$claims"
        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(acc.privateKey)
            update(unsigned.toByteArray())
        }.sign()
        val jwt = "$unsigned.${base64Url(sig)}"
        val response = post(
            url = TOKEN_URL,
            body = "grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=$jwt",
            contentType = "application/x-www-form-urlencoded",
            bearer = null,
        )
        val json = JSONObject(response)
        val token = json.getString("access_token")
        cachedToken = token
        tokenExpiresAt = now + json.optLong("expires_in", 3600L) * 1000L
        token
    }

    private fun post(url: String, body: String, contentType: String, bearer: String?): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", contentType)
            bearer?.let { setRequestProperty("Authorization", "Bearer $it") }
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code: ${text.take(300)}")
            return text
        } finally {
            conn.disconnect()
        }
    }

    private fun loadAccount(): ServiceAccount? = runCatching {
        val text = context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val pem = json.getString("private_key")
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.decode(pem, Base64.DEFAULT)))
        ServiceAccount(projectId = json.getString("project_id"), clientEmail = json.getString("client_email"), privateKey = key)
    }.onFailure { e ->
        if (e !is java.io.FileNotFoundException) Log.w(TAG, "Ключ сервисного аккаунта не прочитан", e)
    }.getOrNull()

    private fun base64Url(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    companion object {
        private const val TAG = "FcmDirectSender"
        const val ASSET_NAME = "fcm_service_account.json"
        private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    }
}
