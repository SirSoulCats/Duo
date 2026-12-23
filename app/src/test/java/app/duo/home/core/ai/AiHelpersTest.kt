package app.duo.home.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AiHelpersTest {

    // ---- Сортировщик ссылок ----

    @Test
    fun `link prompt carries url title and categories`() {
        val p = LinkSorter.prompt("https://ozon.ru/p/123", "Корм для кота")
        assert(p.contains("ozon.ru/p/123"))
        assert(p.contains("Корм для кота"))
        assert(p.contains("рецепт") && p.contains("покупка") && p.contains("другое"))
    }

    @Test
    fun `category parser accepts clean and prefixed answers`() {
        assertEquals("покупка", LinkSorter.parseCategory("покупка"))
        assertEquals("рецепт", LinkSorter.parseCategory("  Рецепт. "))
        assertEquals("мем", LinkSorter.parseCategory("категория: мем"))
        assertEquals("свидание", LinkSorter.parseCategory("\"свидание\""))
    }

    @Test
    fun `category parser rejects garbage and empty`() {
        assertNull(LinkSorter.parseCategory("Я не знаю, это точно не ссылка на магазин вообще"))
        assertNull(LinkSorter.parseCategory(""))
        assertNull(LinkSorter.parseCategory(null))
    }

    // ---- Обёртка ответа Gemini ----

    @Test
    fun `envelope parser extracts candidate text`() {
        val json = """{"candidates":[{"content":{"parts":[{"text":"покупка"}]}}]}"""
        assertEquals("покупка", GeminiClient.parseEnvelope(json))
    }

    @Test
    fun `envelope parser fails silently on errors`() {
        assertNull(GeminiClient.parseEnvelope("""{"error":{"code":429,"message":"quota"}}"""))
        assertNull(GeminiClient.parseEnvelope("""{"candidates":[]}"""))
        assertNull(GeminiClient.parseEnvelope("not json at all"))
    }

    // ---- Умный голосовой ввод ----

    @Test
    fun `voice prompt contains dictation`() {
        val p = VoiceTaskParser.prompt("купить корм завтра")
        assert(p.contains("купить корм завтра"))
        assert(p.contains("TITLE:") && p.contains("DUE:"))
    }

    @Test
    fun `voice parser reads title and due date`() {
        val out = "TITLE: Купить корм коту\nDUE: 2026-12-13"
        val s = VoiceTaskParser.parse(out)
        assertNotNull(s)
        assertEquals("Купить корм коту", s!!.title)
        assertEquals("2026-12-13", s.dueIso)
    }

    @Test
    fun `voice parser tolerates missing due and bad dates`() {
        assertEquals(null, VoiceTaskParser.parse("TITLE: Позвонить маме\nDUE: -")!!.dueIso)
        val badDate = VoiceTaskParser.parse("TITLE: Убраться\nDUE: завтра")
        assertEquals("Убраться", badDate!!.title)
        assertNull(badDate.dueIso)
        assertNull(VoiceTaskParser.parse("просто какой-то текст без структуры"))
        assertNull(VoiceTaskParser.parse(null))
    }
}
