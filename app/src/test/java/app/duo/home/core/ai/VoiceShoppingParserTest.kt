package app.duo.home.core.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ф11 (23.12): голосовой ввод покупок — plain-разбор без ключа и разбор ответа Gemini. */
class VoiceShoppingParserTest {

    // ------------------------------------------------------------------ plain

    @Test
    fun `plain splits single item with quantity and unit`() {
        val items = VoiceShoppingParser.plain("2 молока")
        assertEquals(1, items.size)
        assertEquals(2.0, items[0].quantity, 0.01)
        assertTrue(items[0].title.contains("молок", ignoreCase = true))
    }

    @Test
    fun `plain splits list by comma and and`() {
        val items = VoiceShoppingParser.plain("2 молока, 10 яиц и хлеб")
        assertEquals(3, items.size)
        assertEquals(2.0, items[0].quantity, 0.01)
        assertEquals(10.0, items[1].quantity, 0.01)
        assertTrue(items[1].title.contains("яиц", ignoreCase = true) || items[1].title.contains("яйц", ignoreCase = true))
        assertEquals(1.0, items[2].quantity, 0.01)
        assertTrue(items[2].title.contains("хлеб", ignoreCase = true))
    }

    @Test
    fun `plain does not split word containing and letter`() {
        val items = VoiceShoppingParser.plain("греческий йогурт")
        assertEquals(1, items.size)
        assertTrue(items[0].title.contains("йогурт", ignoreCase = true))
    }

    @Test
    fun `plain without quantity defaults to one`() {
        val items = VoiceShoppingParser.plain("хлеб")
        assertEquals(1, items.size)
        assertEquals(1.0, items[0].quantity, 0.01)
        assertNull(items[0].expiryDays)
    }

    @Test
    fun `plain blank returns empty list`() {
        assertTrue(VoiceShoppingParser.plain("   ").isEmpty())
    }

    // ------------------------------------------------------------------ parse

    @Test
    fun `parse reads item lines with expiry`() {
        val out = """
            ITEM: молоко | 2 | л | 5
            ITEM: яйца | 10 | шт | 14
            ITEM: хлеб | 1 | шт | -
        """.trimIndent()
        val items = VoiceShoppingParser.parse(out)!!
        assertEquals(3, items.size)
        assertEquals("молоко", items[0].title)
        assertEquals(2.0, items[0].quantity, 0.01)
        assertEquals("л", items[0].unit)
        assertEquals(5, items[0].expiryDays)
        assertEquals(14, items[1].expiryDays)
        assertNull(items[2].expiryDays)
    }

    @Test
    fun `parse falls back to safe defaults for bad fields`() {
        val out = "ITEM: сыр | ой | неединица | завтра"
        val items = VoiceShoppingParser.parse(out)!!
        assertEquals(1, items.size)
        assertEquals(1.0, items[0].quantity, 0.01)
        assertEquals("шт", items[0].unit)
        assertNull(items[0].expiryDays)
    }

    @Test
    fun `parse returns null without valid items`() {
        assertNull(VoiceShoppingParser.parse(null))
        assertNull(VoiceShoppingParser.parse(""))
        assertNull(VoiceShoppingParser.parse("никаких позиций"))
        assertNull(VoiceShoppingParser.parse("ITEM: - | 2 | шт | 7"))
    }

    @Test
    fun `parse ignores non item lines`() {
        val out = """
            Список готов:
            ITEM: бананы | 6 | шт | 4
            Готово.
        """.trimIndent()
        val items = VoiceShoppingParser.parse(out)!!
        assertEquals(1, items.size)
        assertEquals("бананы", items[0].title)
    }

    // ------------------------------------------------------------------ parseArgs (function calling)

    @Test
    fun `args parser reads items array with units and expiry`() {
        val args = JSONObject(
            """{"items":[
                {"title":"молоко","quantity":2,"unit":"л","expiryDays":5},
                {"title":"хлеб","quantity":1,"unit":"кулак","expiryDays":null}
            ]}""",
        )
        val items = VoiceShoppingParser.parseArgs(args)!!
        assertEquals(2, items.size)
        assertEquals("молоко", items[0].title)
        assertEquals(2.0, items[0].quantity, 0.01)
        assertEquals("л", items[0].unit)
        assertEquals(5, items[0].expiryDays)
        // единица вне каталога → «шт», JSON-null срок → null
        assertEquals("шт", items[1].unit)
        assertNull(items[1].expiryDays)
    }

    @Test
    fun `args parser rejects empty and drops broken items`() {
        assertNull(VoiceShoppingParser.parseArgs(null))
        assertNull(VoiceShoppingParser.parseArgs(JSONObject("{}")))
        assertNull(VoiceShoppingParser.parseArgs(JSONObject("""{"items":[]}""")))
        val items = VoiceShoppingParser.parseArgs(JSONObject("""{"items":[{"quantity":3},{"title":"сыр"}]}"""))!!
        assertEquals(1, items.size)
        assertEquals("сыр", items[0].title)
    }
}
