package app.duo.home.core.promo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PromoCollectorTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 12)

    @Test
    fun `sms body with percent code and expiry becomes promocode`() {
        val p = PromoCollector.buildPromo(
            raw = "Магнит: скидка 13% по промокоду MAGNIT13 до 31.12.2026",
            fallbackShop = "Магнит",
            source = "sms:+79991234567",
            today = today,
        )
        assertNotNull(p)
        assertEquals("MAGNIT13", p!!.code)
        assertEquals("Магнит", p.shop)
        assertEquals("−13 %", p.discount)
        assertNotNull(p.expiresAt)
        assertEquals("sms:+79991234567", p.sourcePackage)
    }

    @Test
    fun `notification with promo link becomes promocode with shop from host`() {
        val p = PromoCollector.buildPromo(
            raw = "Ozon: промокод на 500 ₽ — ozon.ru/promo/SAVE500",
            fallbackShop = "Ozon",
            source = "notif:ru.ozon.app.android",
            today = today,
        )
        assertNotNull(p)
        assertEquals("SAVE500", p!!.code)
        assertEquals("Ozon", p.shop)
        assertEquals("notif:ru.ozon.app.android", p.sourcePackage)
    }

    @Test
    fun `ordinary delivery sms is ignored`() {
        assertNull(
            PromoCollector.buildPromo(
                raw = "Ваш заказ доставлен, курьер Иван",
                fallbackShop = "Магнит",
                source = "sms:+79991234567",
                today = today,
            ),
        )
    }

    @Test
    fun `fallback shop is used when parser finds no shop`() {
        val p = PromoCollector.buildPromo(
            raw = "Промокод: NEWYEAR26",
            fallbackShop = "Магнит",
            source = "sms:+79991234567",
            today = today,
        )
        assertNotNull(p)
        assertEquals("NEWYEAR26", p!!.code)
        assertEquals("Магнит", p.shop)
    }

    @Test
    fun `activation code without digits after bare keyword is not a promo`() {
        // «код подключения» — не промокод: нет разделителя и нет цифры в «коде».
        assertNull(
            PromoCollector.buildPromo(
                raw = "код подключения 123456",
                fallbackShop = "МегаФон",
                source = "sms:900",
                today = today,
            ),
        )
    }
}
