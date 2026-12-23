package app.duo.home.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** П.3: чистые операции словаря тегов (TagOps) — без Android и Firestore. */
class TagsLogicTest {

    // ---------------------------------------------------------------- normalize

    @Test
    fun `normalize trims, lowercases and strips hash`() {
        assertEquals("дом", TagOps.normalize("  Дом "))
        assertEquals("сделать", TagOps.normalize("#Сделать"))
    }

    @Test
    fun `normalize collapses whitespace and caps length`() {
        assertEquals("купить хлеб", TagOps.normalize("  купить   хлеб  "))
        assertEquals(32, TagOps.normalize("я".repeat(64))!!.length)
    }

    @Test
    fun `normalize rejects blanks`() {
        assertNull(TagOps.normalize("   "))
        assertNull(TagOps.normalize("#"))
        assertNull(TagOps.normalize("   #   "))
    }

    // ------------------------------------------------------------------ rename

    @Test
    fun `rename replaces case-insensitively without duplicates`() {
        val tags = listOf("дом", "работа", "Дом")
        assertEquals(listOf("быт", "работа"), TagOps.rename(tags, "дом", "быт"))
    }

    @Test
    fun `rename keeps list when tag is absent`() {
        val tags = listOf("дом", "работа")
        assertEquals(tags, TagOps.rename(tags, "спорт", "быт"))
    }

    // -------------------------------------------------------------------- move

    @Test
    fun `move shifts tag down and up`() {
        val tags = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), TagOps.move(tags, 0, 1))
        assertEquals(listOf("a", "c", "b"), TagOps.move(tags, 2, -1))
    }

    @Test
    fun `move out of bounds returns list unchanged`() {
        val tags = listOf("a", "b")
        assertEquals(tags, TagOps.move(tags, 0, -1))
        assertEquals(tags, TagOps.move(tags, 1, 1))
        assertEquals(tags, TagOps.move(tags, 5, 1))
        assertEquals(tags, TagOps.move(tags, -1, 1))
    }
}
