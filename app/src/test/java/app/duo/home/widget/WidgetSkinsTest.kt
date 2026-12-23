package app.duo.home.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSkinsTest {

    @Test
    fun `opacity is clamped between 20 and 100`() {
        assertEquals(20, WidgetSkins.clampOpacity(0))
        assertEquals(20, WidgetSkins.clampOpacity(-5))
        assertEquals(100, WidgetSkins.clampOpacity(250))
        assertEquals(70, WidgetSkins.clampOpacity(70))
    }

    @Test
    fun `default skin is nothing only on nothing phones`() {
        assertEquals(WidgetSkin.NOTHING, WidgetSkins.defaultSkin(isNothingDevice = true))
        assertEquals(WidgetSkin.COZY, WidgetSkins.defaultSkin(isNothingDevice = false))
    }

    @Test
    fun `opacity applies to background alpha only`() {
        val colors = WidgetSkins.colors(WidgetSkin.COZY, dark = false, opacityPercent = 40)
        val alpha = (colors.bg ushr 24) and 0xFF
        // 40 % непрозрачности = байт альфы 40*255/100 = 102.
        assertEquals(102L, alpha)
        // Карточка и текст остаются непрозрачными — список читаем на любых обоях.
        val cardAlpha = (colors.card ushr 24) and 0xFF
        assertEquals(0xFFL, cardAlpha)
    }

    @Test
    fun `paper skin stays warm light even in dark theme`() {
        val dark = WidgetSkins.colors(WidgetSkin.PAPER, dark = true, opacityPercent = 100)
        // #FAF6F0
        assertEquals(0xFFFAF6F0L, dark.bg)
        assertFalse(dark.mono)
    }

    @Test
    fun `nothing skin uses graphite and nothing red with mono typography`() {
        val colors = WidgetSkins.colors(WidgetSkin.NOTHING, dark = true, opacityPercent = 100)
        assertEquals(0xFF141416L, colors.bg)
        assertEquals(0xFFD71921L, colors.accent)
        assertTrue(colors.mono)
    }

    @Test
    fun `glass skin has glowing border`() {
        assertTrue(WidgetSkins.colors(WidgetSkin.GLASS, dark = false, opacityPercent = 100).glowBorder)
        assertFalse(WidgetSkins.colors(WidgetSkin.COZY, dark = false, opacityPercent = 100).glowBorder)
    }

    @Test
    fun `all skins share radius within budget and opaque text`() {
        WidgetSkin.entries.forEach { skin ->
            val c = WidgetSkins.colors(skin, dark = true, opacityPercent = 100)
            assertTrue("радиус ${c.radiusDp} у $skin", c.radiusDp in 10..28)
            assertEquals("текст у $skin", 0xFFL, (c.text ushr 24) and 0xFF)
        }
    }
}
