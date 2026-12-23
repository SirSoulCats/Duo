package app.duo.home.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Клиент Gemini API (Google AI Studio) для ИИ-функций Duo: сортировка ссылок
 * и умный голосовой ввод.
 *
 * Ключ — бесплатный, из Google AI Studio (без карты): https://aistudio.google.com/apikey.
 * Модель закреплена ([MODEL], flash-lite — free tier для классификации/JSON по данным
 * обзоров от 22.10–06.11.2026), эндпоинт `v1beta …:generateContent`, авторизация
 * заголовком `x-goog-api-key`.
 *
 * **Structured output (исследование 23.12, §2.1–2.2):** основной путь —
 * [callFunction] с `tools/functionDeclarations` и `mode=ANY` (модель обязана вернуть
 * `functionCall` с JSON-аргументами — не построчный текст). Один повтор на пустой/битый
 * ответ; дальше вызывающий падает на свой `plain()`-парсер — функция без ИИ не теряется.
 * [generate] (свободный текст) оставлен как универсальная утилита.
 *
 * Честно про бесплатный тариф: содержимое запросов может использоваться Google для
 * улучшения продуктов (кроме EEA/Швейцарии/Великобритании). Ключ хранится только
 * на устройстве; без ключа вызовы не выполняются.
 */
object GeminiClient {

    /** Закреплённая модель: быстрый flash-lite, free tier, хорошо для разметки. */
    const val MODEL = "gemini-3.5-flash-lite"

    private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent"

    /** Объявление функции для function calling: имя, описание для модели и JSON-схема аргументов. */
    data class FunctionDecl(
        val name: String,
        val description: String,
        val parameters: JSONObject,
    )

    /**
     * Structured output: шлём prompt + одну функцию, ждём `functionCall`.
     * До двух попыток (повтор на пустой/битый ответ, §2.2); null — нет ключа/сети/квоты
     * или схема не пришла → вызывающий работает со своим plain()-парсером.
     */
    suspend fun callFunction(prompt: String, decl: FunctionDecl, apiKey: String): JSONObject? {
        if (apiKey.isBlank()) return null
        val body = functionBody(prompt, decl)
        return withContext(Dispatchers.IO) {
            var result: JSONObject? = null
            for (attempt in 1..2) {
                val payload = post(body, apiKey)
                result = payload?.let { parseFunctionCall(it, decl.name) }
                if (result != null) break
                if (attempt == 1) delay(400)
            }
            result
        }
    }

    /** Ответ модели или null (нет ключа/сети/квоты/ошибка) — вызывающий работает без ИИ. */
    suspend fun generate(prompt: String, apiKey: String): String? {
        if (apiKey.isBlank()) return null
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 1024))
            .toString()
        return withContext(Dispatchers.IO) {
            post(body, apiKey)?.let { parseEnvelope(it) }
        }
    }

    /** POST на generateContent: 2xx → тело, иначе/исключение → null. */
    private fun post(body: String, apiKey: String): String? = runCatching {
        val conn = (URL(ENDPOINT.format(MODEL)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val payload = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }
        conn.disconnect()
        if (code in 200..299) payload else null
    }.getOrNull()

    /** Тело запроса с единственной функцией: tools + mode ANY (модель обязана вызвать). */
    private fun functionBody(prompt: String, decl: FunctionDecl): String = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        .put(
            "tools",
            JSONArray().put(
                JSONObject().put(
                    "functionDeclarations",
                    JSONArray().put(
                        JSONObject()
                            .put("name", decl.name)
                            .put("description", decl.description)
                            .put("parameters", decl.parameters),
                    ),
                ),
            ),
        )
        .put("toolConfig", JSONObject().put("functionCallingConfig", JSONObject().put("mode", "ANY")))
        .put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 1024))
        .toString()

    /** Разбор `functionCall.args` для [functionName] по всем candidates/parts — чистый, тестируется без сети. */
    fun parseFunctionCall(json: String, functionName: String): JSONObject? = runCatching {
        val candidates = JSONObject(json).optJSONArray("candidates") ?: return@runCatching null
        for (c in 0 until candidates.length()) {
            val parts = candidates.optJSONObject(c)?.optJSONObject("content")?.optJSONArray("parts") ?: continue
            for (p in 0 until parts.length()) {
                val call = parts.optJSONObject(p)?.optJSONObject("functionCall") ?: continue
                if (call.optString("name") == functionName) return@runCatching call.optJSONObject("args")
            }
        }
        null
    }.getOrNull()

    /** Разбор `candidates[0].content.parts[0].text` — чистый, тестируется без сети. */
    fun parseEnvelope(json: String): String? = runCatching {
        JSONObject(json)
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
            .getString("text")
            .trim()
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
