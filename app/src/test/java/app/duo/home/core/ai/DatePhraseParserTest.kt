package app.duo.home.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Локальный разбор даты из русской речи (без ключа). */
class DatePhraseParserTest {

    /** 24.12.2026 — четверг. */
    private val now = LocalDate.of(2026, 12, 24)

    @Test fun `сегодня`() = assertEquals("2026-12-24", DatePhraseParser.parseIso("нужно сегодня", now))
    @Test fun `завтра`() = assertEquals("2026-12-25", DatePhraseParser.parseIso("сделать завтра", now))
    @Test fun `послезавтра`() = assertEquals("2026-12-26", DatePhraseParser.parseIso("послезавтра встретиться", now))
    @Test fun `вчера`() = assertEquals("2026-12-23", DatePhraseParser.parseIso("было вчера", now))

    @Test fun `день недели — ближайшая пятница`() =
        assertEquals("2026-12-25", DatePhraseParser.parseIso("купить в пятницу", now))

    @Test fun `день недели — ближайшая среда через неделю`() =
        assertEquals("2026-12-30", DatePhraseParser.parseIso("позвонить среду", now))

    @Test fun `через N дней`() = assertEquals("2026-12-27", DatePhraseParser.parseIso("через 3 дня", now))
    @Test fun `через N недель`() = assertEquals("2027-01-07", DatePhraseParser.parseIso("через 2 недели", now))
    @Test fun `через N месяцев`() = assertEquals("2027-01-24", DatePhraseParser.parseIso("через 1 месяц", now))

    @Test fun `дата словами без года`() = assertEquals("2026-12-25", DatePhraseParser.parseIso("25 декабря встретиться", now))
    @Test fun `дата словами с прошлым годом уезжает на будущий`() =
        assertEquals("2026-12-25", DatePhraseParser.parseIso("25 декабря 2025", now))

    @Test fun `числовая дата день месяц однозначная`() = assertEquals("2026-12-25", DatePhraseParser.parseIso("оплатить 25.12", now))
    @Test fun `числовая дата 15 03 уезжает на будущий год`() =
        assertEquals("2027-03-15", DatePhraseParser.parseIso("сделать 15.03", now))

    @Test fun `числовая дата с годом`() = assertEquals("2026-03-05", DatePhraseParser.parseIso("встретиться 5.3.2026", now))

    @Test fun `неоднозначная 3 5 не считается датой`() = assertNull(DatePhraseParser.parseIso("кофе 3.5", now))
    @Test fun `без даты — null`() = assertNull(DatePhraseParser.parseIso("купить хлеб", now))
}
