package app.duo.home.core.ai

/**
 * Умный голосовой ввод (Фаза 10): диктовка → заголовок задачи + опциональная дата.
 * Сырой текст вставляется сразу (работает без ключа), Gemini при наличии ключа
 * приводит заголовок к форме и достаёт срок из «завтра/по пятницам/25 декабря».
 */
object VoiceTaskParser {

    /** Результат структурирования: [dueIso] = YYYY-MM-DD или null (даты нет/не распознана). */
    data class Structured(val title: String, val dueIso: String?)

    fun prompt(dictation: String): String = buildString {
        appendLine("Ты помогаешь оформить задачу в приложении для пары Duo (русский язык).")
        appendLine("Диктовка: «$dictation»")
        appendLine("Ответь строго двумя строками:")
        appendLine("TITLE: короткий заголовок задачи — одно предложение, с большой буквы, без вводных слов и смайликов")
        append("DUE: дата YYYY-MM-DD, если в диктовке явно назван день (сегодня, завтра, пятница, 25 декабря); иначе ровно DUE: -")
    }

    /** Разбор ответа модели; null — не разобрано (вызывающий оставляет сырой текст). */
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
