package app.duo.home.core.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Умный голосовой ввод: диктовка → заголовок задачи + опциональная дата.
 * Сырой текст вставляется сразу (работает без ключа), Gemini при наличии ключа
 * приводит заголовок к форме и достаёт срок из «завтра/по пятницам/25 декабря».
 *
 * Structured output через function calling ([decl]/[parseArgs], исследование 23.12 §2.1):
 * схема обязывает модель вернуть JSON — построчный [parse] оставлен как legacy-путь.
 */
object VoiceTaskParser {

    /** Результат структурирования: [dueIso] = YYYY-MM-DD или null (даты нет/не распознана). */
    data class Structured(val title: String, val dueIso: String?)

    fun prompt(dictation: String): String = buildString {
        appendLine("Ты помогаешь оформить задачу в приложении для пары Duo (русский язык).")
        appendLine("Диктовка: «$dictation»")
        append("Вызови функцию set_task: title — короткий заголовок (одно предложение, с большой буквы, без вводных слов и смайликов); due — YYYY-MM-DD только если явно назван день (сегодня, завтра, пятница, 25 декабря), иначе поле не передавай.")
    }

    /** Схема function calling: title обязателен, due опционален. */
    fun decl(): GeminiClient.FunctionDecl = GeminiClient.FunctionDecl(
        name = "set_task",
        description = "Оформить задачу из диктовки: заголовок и опциональный срок",
        parameters = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("title", JSONObject().put("type", "string").put("description", "Короткий заголовок задачи, с большой буквы"))
                    .put("due", JSONObject().put("type", "string").put("description", "Срок YYYY-MM-DD, если назван конкретный день")),
            )
            .put("required", JSONArray().put("title")),
    )

    /** Разбор аргументов functionCall; null — нет title (вызывающий оставляет сырой текст). */
    fun parseArgs(args: JSONObject?): Structured? {
        if (args == null) return null
        val title = args.optString("title").trim().takeIf { it.isNotBlank() }?.take(140) ?: return null
        val due = args.optString("due").trim().takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }?.let { iso ->
            runCatching { java.time.LocalDate.parse(iso) }.getOrNull()?.let { iso }
        }
        return Structured(title, due)
    }

    /** Разбор построчного ответа модели (legacy); null — не разобрано (вызывающий оставляет сырой текст). */
    fun parse(output: String?): Structured? {
        if (output.isNullOrBlank()) return null
        var title: String? = null
        var dueRaw: String? = null
        output.lineSequence().forEach { line ->
            val t = line.trim()
            when {
                t.startsWith("TITLE:", ignoreCase = true) -> title = t.substringAfter(':').trim()
                t.startsWith("DUE:", ignoreCase = true) -> dueRaw = t.substringAfter(':').trim()
            }
        }
        val clean = title?.takeIf { it.isNotBlank() }?.take(140) ?: return null
        val due = dueRaw?.takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }?.let { iso ->
            runCatching { java.time.LocalDate.parse(iso) }.getOrNull()?.let { iso }
        }
        return Structured(clean, due)
    }
}
