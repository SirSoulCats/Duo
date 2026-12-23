package app.duo.home.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetNavTest {

    @Test
    fun `widget uri builds unique deep link per route`() {
        assertEquals("duo://widget_nav/today", WidgetNav.uri("today"))
        assertEquals("duo://widget_nav/house/shopping", WidgetNav.uri("house/shopping"))
    }

    @Test
    fun `parse extracts route from full widget uri`() {
        assertEquals("today", WidgetNav.parse("duo://widget_nav/today"))
        assertEquals("house/shopping", WidgetNav.parse("duo://widget_nav/house/shopping"))
        assertEquals("house/recipes", WidgetNav.parse("duo://widget_nav/house/recipes"))
        assertEquals("house/parcels", WidgetNav.parse("duo://widget_nav/house/parcels"))
        assertEquals("tasks", WidgetNav.parse("duo://widget_nav/tasks"))
        assertEquals("house", WidgetNav.parse("duo://widget_nav/house"))
    }

    @Test
    fun `parse accepts plain notification routes`() {
        assertEquals("today", WidgetNav.parse("today"))
        assertEquals("kitchen", WidgetNav.parse("kitchen"))
        assertEquals("finance", WidgetNav.parse("finance"))
    }

    @Test
    fun `parse ignores query and fragment`() {
        assertEquals("today", WidgetNav.parse("duo://widget_nav/today?from=widget#x"))
    }

    @Test
    fun `parse rejects foreign links`() {
        assertNull(WidgetNav.parse("duo://join?family=x&code=1234"))
        assertNull(WidgetNav.parse("https://example.com/today"))
        assertNull(WidgetNav.parse("duo://widget_nav/../../settings"))
        assertNull(WidgetNav.parse(""))
        assertNull(WidgetNav.parse(null))
    }

    @Test
    fun `houseSection maps widget routes to house tabs`() {
        assertEquals("shopping", WidgetNav.houseSection("house/shopping"))
        assertEquals("shopping", WidgetNav.houseSection("kitchen"))
        assertEquals("recipes", WidgetNav.houseSection("house/recipes"))
        assertEquals("parcels", WidgetNav.houseSection("house/parcels"))
        assertNull(WidgetNav.houseSection("today"))
        assertNull(WidgetNav.houseSection("tasks"))
    }

    @Test
    fun `every widget tab route is known to the app`() {
        WidgetTab.entries.forEach { tab ->
            assert(tab.route in WidgetNav.ROUTES) { "Маршрут ${tab.route} неизвестен приложению" }
        }
    }
}
