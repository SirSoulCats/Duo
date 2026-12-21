package app.duo.home.core.nothing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlyphPatternsTest {

    @Test
    fun `channels map to their light patterns`() {
        assertEquals(GlyphPattern.FLASH_ALL, GlyphPatterns.patternForChannel("duo_nudge_urgent"))
        assertEquals(GlyphPattern.HEARTBEAT, GlyphPatterns.patternForChannel("duo_poke_love"))
        assertEquals(GlyphPattern.PULSE, GlyphPatterns.patternForChannel("duo_poke"))
        assertEquals(GlyphPattern.TRIPLE, GlyphPatterns.patternForChannel("duo_parcel_ready"))
        assertEquals(GlyphPattern.DOUBLE, GlyphPatterns.patternForChannel("duo_timers"))
        // Обычные каналы — одиночный импульс.
        assertEquals(GlyphPattern.PULSE, GlyphPatterns.patternForChannel("duo_general"))
        assertEquals(GlyphPattern.PULSE, GlyphPatterns.patternForChannel("duo_payments"))
        assertEquals(GlyphPattern.PULSE, GlyphPatterns.patternForChannel("duo_house"))
    }

    @Test
    fun `silent and live-progress channels do not light up`() {
        assertNull(GlyphPatterns.patternForChannel("duo_quiet"))
        assertNull(GlyphPatterns.patternForChannel("duo_shopping_live"))
        assertNull(GlyphPatterns.patternForChannel("duo_eta_home"))
    }

    @Test
    fun `progress converts to percent and led scale`() {
        assertEquals(50, GlyphPatterns.progressPercent(12, 24))
        assertEquals(0, GlyphPatterns.progressPercent(0, 24))
        assertEquals(100, GlyphPatterns.progressPercent(24, 24))
        assertEquals(0, GlyphPatterns.progressPercent(5, 0))       // max <= 0 → 0
        assertEquals(100, GlyphPatterns.progressPercent(99, 10))   // clamp
        assertEquals(12, GlyphPatterns.progressLeds(12, 24))
        assertEquals(24, GlyphPatterns.progressLeds(48, 24))       // clamp шкалы
        assertEquals(0, GlyphPatterns.progressLeds(3, 0))
    }
}
