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

    @Test
    fun `animation specs match the shipped patterns`() {
        assertEquals(GlyphPatterns.GlyphAnim(400, 1, 0), GlyphPatterns.animFor(GlyphPattern.PULSE))
        assertEquals(GlyphPatterns.GlyphAnim(700, 3, 350), GlyphPatterns.animFor(GlyphPattern.HEARTBEAT))
        assertEquals(GlyphPatterns.GlyphAnim(300, 3, 150), GlyphPatterns.animFor(GlyphPattern.TRIPLE))
        assertEquals(GlyphPatterns.GlyphAnim(250, 5, 120), GlyphPatterns.animFor(GlyphPattern.FLASH_ALL))
        assertEquals(GlyphPatterns.GlyphAnim(500, 2, 300), GlyphPatterns.animFor(GlyphPattern.DOUBLE))
    }

    @Test
    fun `auto off delay covers the whole animation plus slack`() {
        // period*cycles + interval*(cycles-1) + 300
        assertEquals(700L, GlyphPatterns.autoOffDelayMs(GlyphPattern.PULSE))        // 400+0+300
        assertEquals(3100L, GlyphPatterns.autoOffDelayMs(GlyphPattern.HEARTBEAT))  // 2100+700+300
        assertEquals(1500L, GlyphPatterns.autoOffDelayMs(GlyphPattern.TRIPLE))     // 900+300+300
        assertEquals(2030L, GlyphPatterns.autoOffDelayMs(GlyphPattern.FLASH_ALL))  // 1250+480+300
        assertEquals(1600L, GlyphPatterns.autoOffDelayMs(GlyphPattern.DOUBLE))     // 1000+300+300
        // Задержка всегда больше «чистой» длительности анимации — не гасим рано.
        for (p in GlyphPattern.entries) {
            val a = GlyphPatterns.animFor(p)
            val pure = a.periodMs.toLong() * a.cycles + a.intervalMs.toLong() * (a.cycles - 1)
            assert(GlyphPatterns.autoOffDelayMs(p) > pure) { "auto-off for $p слишком ранний" }
        }
    }
}
