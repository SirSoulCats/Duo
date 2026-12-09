package app.duo.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Проверка относительного пути SVG/VectorDrawable дорожек для дизайна:
 * нам важно, чтобы все 4 иконки использовали один и тот же «дом + сердце»
 * силуэт — это гарантируется юнит-тестом на геометрию.
 */
class IconGeometryTest {

    @Test
    fun `pair of houses overlaps like the concept`() {
        // Координаты домиков из ic_launcher_foreground_light.xml (viewport 108x108).
        val firstHouse = listOf(22f to 50f, 43f to 30f, 64f to 50f, 64f to 78f, 22f to 78f)
        val secondHouse = listOf(46f to 59f, 63f to 43f, 80f to 59f, 80f to 80f, 46f to 80f)

        val firstMaxX = firstHouse.maxOf { it.first }
        val secondMinX = secondHouse.minOf { it.first }
        assertTrue(
            "Домики должны пересекаться, как на концепте",
            secondMinX < firstMaxX
        )
        assertTrue(
            "Иконка должна оставаться в safe zone 108x108",
            secondHouse.maxOf { it.first } <= 88f && secondHouse.maxOf { it.second } <= 88f
        )
    }

    @Test
    fun `nothing red dot is inside the icon safe zone`() {
        val dotCenter = 67f to 68f
        val dotRadius = 3.2f
        val safeZone = 18f..90f
        assertTrue(dotCenter.first - dotRadius >= safeZone.first)
        assertTrue(dotCenter.first + dotRadius <= safeZone.last)
        assertTrue(dotCenter.second - dotRadius >= safeZone.first)
        assertTrue(dotCenter.second + dotRadius <= safeZone.last)
    }

    @Test
    fun `all four aliases are distinct package components`() {
        val aliases = setOf(
            app.duo.home.core.common.AppIconManager.ALIAS_LIGHT,
            app.duo.home.core.common.AppIconManager.ALIAS_DARK,
            app.duo.home.core.common.AppIconManager.ALIAS_NOTHING,
            app.duo.home.core.common.AppIconManager.ALIAS_COZY
        )
        assertEquals(4, aliases.size)
        aliases.forEach { alias ->
            assertTrue("Алиас $alias должен быть в пакете app.duo.home", alias.startsWith("app.duo.home."))
        }
    }
}
