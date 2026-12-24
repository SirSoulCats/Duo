package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** Б2 (фидбек 24.12.2026): в поле «Свой эмодзи» не должно появляться ничего, кроме эмодзи. */
class EmojiOnlyTest {

    @Test
    fun `keeps plain emoji`() {
        assertEquals("🍺", EmojiOnly.filter("🍺"))
        assertEquals("🧴", EmojiOnly.filter("🧴"))
    }

    @Test
    fun `strips text digits and punctuation`() {
        assertEquals("", EmojiOnly.filter("бред"))
        assertEquals("", EmojiOnly.filter("abc123!"))
        assertEquals("", EmojiOnly.filter("42"))
        assertEquals("", EmojiOnly.filter("  "))
    }

    @Test
    fun `keeps only emoji from mixed input`() {
        assertEquals("☕", EmojiOnly.filter("кофе☕!"))
        assertEquals("🍺", EmojiOnly.filter("пиво 🍺 навсегда"))
    }

    @Test
    fun `keeps variation selector and zwj sequences`() {
        assertEquals("❤️", EmojiOnly.filter("❤️")) // heart + VS16
        assertEquals("👨‍👩‍👧", EmojiOnly.filter("👨‍👩‍👧")) // семья через ZWJ
        assertEquals("👍🏽", EmojiOnly.filter("👍🏽")) // skin tone
        assertEquals("🇷🇺", EmojiOnly.filter("🇷🇺")) // флаг из двух regional indicators
    }

    @Test
    fun `keeps keycap sequence but not bare digit`() {
        assertEquals("1️⃣", EmojiOnly.filter("1️⃣"))
        assertEquals("9️⃣", EmojiOnly.filter("9️⃣"))
        assertEquals("", EmojiOnly.filter("1"))
    }

    @Test
    fun `truncation limit works on filtered result`() {
        val filtered = EmojiOnly.filter("a🍺b🧪c").take(8)
        assertEquals("🍺🧪", filtered)
    }
}
