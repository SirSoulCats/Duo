package app.duo.home.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AiHelpersTest {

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
}
