package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** C2: склейка заголовка и текста пуша (notifications-слой, оба коллектора). */
class NotificationTextTest {

    @Test
    fun `title and body join with dash separator`() {
        assertEquals("Заказ прибыл — ПВЗ на Ленина", NotificationText.joinTitleBody("Заказ прибыл", "ПВЗ на Ленина"))
    }

    @Test
    fun `parts are trimmed and blanks dropped`() {
        assertEquals("Заголовок", NotificationText.joinTitleBody("  Заголовок  ", "   "))
        assertEquals("Текст", NotificationText.joinTitleBody(null, " Текст "))
        assertEquals("Заголовок — Текст", NotificationText.joinTitleBody("Заголовок", "Текст"))
    }

    @Test
    fun `empty inputs give empty raw text`() {
        assertEquals("", NotificationText.joinTitleBody(null, null))
        assertEquals("", NotificationText.joinTitleBody("", ""))
        assertEquals("", NotificationText.joinTitleBody("  ", null))
    }
}
