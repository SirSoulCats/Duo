package app.duo.home.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Локальный разбор задач из диктовки (без ключа): дата + чистка заголовка. */
class VoiceTaskParserTest {

    /** 24.12.2026 — четверг (завтра = пятница 25.12). */
    private val now = LocalDate.of(2026, 12, 24)

    @Test fun `убирает глагол и достаёт завтра`() {
        val s = VoiceTaskParser.plain("Купить хлеб завтра", now)
        assertEquals("Хлеб", s.title)
        assertEquals("2026-12-25", s.dueIso)
    }

    @Test fun `без даты оставляет заголовок`() {
        val s = VoiceTaskParser.plain("Поздравить маму", now)
        assertEquals("Поздравить маму", s.title)
        assertNull(s.dueIso)
    }

    @Test fun `вырезает дату из середины и чистит`() {
        val s = VoiceTaskParser.plain("не забыть позвонить маме в пятницу", now)
        assertEquals("Позвонить маме", s.title)
        assertEquals("2026-12-25", s.dueIso)
    }

    @Test fun `если после очистки пусто — возвращает сырой текст`() {
        val s = VoiceTaskParser.plain("купить завтра", now)
        assertEquals("Купить завтра", s.title)
        assertEquals("2026-12-25", s.dueIso)
    }
}
