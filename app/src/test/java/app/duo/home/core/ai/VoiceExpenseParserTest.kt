package app.duo.home.core.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PR-6: диктовка траты — plain-разбор без ключа и разбор ответа Gemini. */
class VoiceExpenseParserTest {

    // ------------------------------------------------------------------ plain

    @Test
    fun `plain extracts amount and leaves title`() {
        val p = VoiceExpenseParser.plain("потратил 350 рублей в пятёрочке")
        assertEquals(350.0, p.amount, 0.01)
        assertTrue(p.title.contains("пятёрочке"))
        assertTrue(!p.title.contains("350"))
    }

    @Test
    fun `plain handles comma decimal`() {
        val p = VoiceExpenseParser.plain("кофе 125,50")
        assertEquals(125.5, p.amount, 0.01)
    }

    @Test
    fun `plain guesses category from keywords offline`() {
        val p = VoiceExpenseParser.plain("купил молоко в магните за 89 рублей")
        assertEquals(89.0, p.amount, 0.01)
        assertEquals("Продукты", p.category)
        assertTrue(p.title.contains("молоко"))
        assertTrue(p.title.contains("магнит"))
    }

    @Test
    fun `plain extracts date without amount collision`() {
        val p = VoiceExpenseParser.plain("заплатил за интернет 500 рублей 25 декабря", LocalDate.of(2026, 12, 24))
        assertEquals(500.0, p.amount, 0.01)
        assertEquals("2026-12-25", p.dateIso)
        assertTrue(p.title.contains("интернет"))
        assertNull(p.category) // «интернет» не ключевое слово категории → Другое → null
    }

    @Test
    fun `plain without number keeps zero and raw title`() {
        val p = VoiceExpenseParser.plain("кофе в кафе")
        assertEquals(0.0, p.amount, 0.01)
        assertEquals("кофе в кафе", p.title)
    }

    // ------------------------------------------------------------------ parse

    @Test
    fun `parse reads four lines`() {
        val out = """
            TITLE: Пятёрочка
            AMOUNT: 1250.5
            CATEGORY: Продукты
            DATE: 2026-12-15
        """.trimIndent()
        val p = VoiceExpenseParser.parse(out)!!
        assertEquals("Пятёрочка", p.title)
        assertEquals(1250.5, p.amount, 0.01)
        assertEquals("Продукты", p.category)
        assertEquals("2026-12-15", p.dateIso)
    }

    @Test
    fun `parse without amount is null`() {
        val p = VoiceExpenseParser.parse("TITLE: Кофе\nAMOUNT: -\nCATEGORY: -\nDATE: -")
        assertNull(p)
    }

    @Test
    fun `parse without title is null`() {
        assertNull(VoiceExpenseParser.parse("AMOUNT: 100\nCATEGORY: -\nDATE: -"))
    }

    @Test
    fun `parse rejects malformed date and blank category`() {
        val p = VoiceExpenseParser.parse("TITLE: Такси\nAMOUNT: 700\nCATEGORY: -\nDATE: завтра")!!
        assertNull(p.dateIso)
        assertNull(p.category)
    }

    // ------------------------------------------------------------------ parseArgs (function calling)

    @Test
    fun `args parser reads full expense`() {
        val args = JSONObject("""{"title":"Пятёрочка","amount":1250.5,"category":"Продукты","date":"2026-12-15"}""")
        val p = VoiceExpenseParser.parseArgs(args)!!
        assertEquals("Пятёрочка", p.title)
        assertEquals(1250.5, p.amount, 0.01)
        assertEquals("Продукты", p.category)
        assertEquals("2026-12-15", p.dateIso)
    }

    @Test
    fun `args parser without amount is null and tolerates missing optionals`() {
        // суммы нет → null → вызывающий падает на plain (как и с AMOUNT: -)
        assertNull(VoiceExpenseParser.parseArgs(JSONObject("""{"title":"Кофе"}""")))
        assertNull(VoiceExpenseParser.parseArgs(null))
        val p = VoiceExpenseParser.parseArgs(JSONObject("""{"title":"Такси","amount":700,"category":"-","date":"завтра"}"""))!!
        assertEquals("Такси", p.title)
        assertEquals(700.0, p.amount, 0.01)
        assertNull(p.category)
        assertNull(p.dateIso)
    }
}
