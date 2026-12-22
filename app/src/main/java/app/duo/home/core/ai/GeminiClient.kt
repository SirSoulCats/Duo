package app.duo.home.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Клиент Gemini API (Google AI Studio) для ИИ-функций Duo: сортировка ссылок
 * и умный голосовой ввод (Фаза 10).
 *
 * Ключ — бесплатный, из Google AI Studio (без карты): https://aistudio.google.com/apikey.
 * Модель закреплена ([MODEL], flash-lite — free tier для классификации/JSON по данным
 * обзоров от 22.10–06.11.2026), эндпоинт `v1beta …:generateContent`, авторизация
 * заголовком `x-goog-api-key`.
 *
 * Честно про бесплатный тариф: содержимое запросов может использоваться Google для
 * улучшения продуктов (кроме EEA/Швейцарии/Великобритании). Ключ хранится только
 * на устройстве; без ключа вызовы не выполняются.
 */
object GeminiClient {

    /** Закреплённая модель: быстрый flash-lite, free tier, хорошо для разметки. */
    const val MODEL = "gemini-3.5-flash-lite"

    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"

    /** Ответ модели или null (нет ключа/сети/квоты/ошибка) — вызывающий работает без ИИ. */
    suspend fun generate(prompt: String, apiKey: String): String? {
        if (apiKey.isBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(ENDPOINT.format(MODEL)).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    doOutput = true
                    setRequestProperty("x-goog-api-key", apiKey)
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    .put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 1024))
                    .toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val payload = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }
                conn.disconnect()
                if (code in 200..299 && payload != null) parseEnvelope(payload) else null
            }.getOrNull()
        }
    }

    /** Разбор `candidates[0].content.parts[0].text` — чистый, тестируется без сети. */
    fun parseEnvelope(json: String): String? = runCatching {
        JSONObject(json)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text")
            .trim()
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
