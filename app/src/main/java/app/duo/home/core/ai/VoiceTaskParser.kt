package app.duo.home.core.ai

import java.time.LocalDate
import java.util.Locale

/**
 * Голосовой ввод задачи: локальные правила превращают диктовку в заголовок и опциональную дату.
 * Разбор выполняется на устройстве, без сети и API-ключа.
 */
object VoiceTaskParser {

    /** Результат структурирования: [dueIso] = YYYY-MM-DD или null (даты нет/не распознана). */
    data class Structured(val title: String, val dueIso: String?)

    /**
     * Локальный разбор: вытаскивает срок через [DatePhraseParser] и чистит заголовок
     * от вводных глаголов («купить», «сделать», «не забыть»…).
     */
    fun plain(raw: String, now: LocalDate = LocalDate.now()): Structured {
        val dateMatch = DatePhraseParser.find(raw, now)
        val withoutDate = if (dateMatch != null) raw.removeRange(dateMatch.range) else raw
        var t = withoutDate.replace(
            Regex(
                """^(купить|купил[аи]?|куплю|сделать|сделай|сделаю|не забыть|запланировать|запланируй|надо|нужно|нужен|заказать|закажи|добавить|добавь|позвонить|написать|подготовить|приготовить|оплатить|оплати|проверить|взять|возьми|забрать|забери|сходить|съездить|покормить|убрать|помыть|постирать|прибрать|закрыть)(?![\p{L}\p{N}])[\s,:.!?\-–—]*""",
                RegexOption.IGNORE_CASE,
            ),
            " ",
        )
        t = t.replace(Regex("""\s{2,}"""), " ").trim()
        val title = (if (t.isBlank()) raw.trim() else t).replaceFirstChar { it.titlecase(Locale("ru", "RU")) }
        return Structured(title = title.take(140), dueIso = dateMatch?.iso)
    }

    /** Разбор локального текстового формата TITLE/DUE; null — формат не распознан. */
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
