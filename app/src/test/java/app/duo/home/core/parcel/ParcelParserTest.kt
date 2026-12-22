package app.duo.home.core.parcel

import app.duo.home.data.model.Parcel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ParcelParserTest {
    private val today: LocalDate = LocalDate.of(2026, 12, 12)

    @Test
    fun `cdek sms with code address and deadline`() {
        val p = ParcelParser.parse(
            "СДЭК: посылка 1234567890, код получения 4455, адрес: ул. Ленина 10. Хранить до 12.07.2026",
            fallbackShop = "Ozon",
            today = today,
        )
        assertNotNull(p)
        assertEquals("1234567890", p!!.track)
        assertEquals("4455", p.pickupCode)
        assertEquals("Ozon", p.shop)
        assertNotNull(p.storageDeadline)
        assertEquals(false, p.arrival)
        // адрес начинается с «ул.» — точка внутри аббревиатуры не должна его обрезать
        assertEquals(true, p.address.startsWith("ул."))
    }

    @Test
    fun `russian post index is recognized`() {
        val p = ParcelParser.parse("Отправление AB123456789RU ожидается в отделении", today = today)
        assertNotNull(p)
        assertEquals("AB123456789RU", p!!.track)
    }

    @Test
    fun `thirteen digit track is recognized without carrier hint`() {
        val p = ParcelParser.parse("Ваш заказ 7777123456789 в пути", today = today)
        assertNotNull(p)
        assertEquals("7777123456789", p!!.track)
    }

    @Test
    fun `ten digit number without carrier hint is not a track`() {
        // Телефон или номер заказа — не трек.
        assertNull(ParcelParser.parse("Заказ оплачен, номер 9001234567 ждём оплату", today = today))
    }

    @Test
    fun `bank sms with code does not become a parcel`() {
        assertNull(ParcelParser.parse("Ваш код: 123456 для подтверждения операции", today = today))
    }

    @Test
    fun `promo sms does not become a parcel`() {
        assertNull(ParcelParser.parse("Промокод: SALE26 до 31.12, скидка 20%", today = today))
    }

    @Test
    fun `arrival message sets arrival without track`() {
        val p = ParcelParser.parse("Посылка прибыла в пункт выдачи, ждёт вас", fallbackShop = "Магнит", today = today)
        assertNotNull(p)
        assertEquals(true, p!!.arrival)
        assertEquals("Магнит", p.shop)
    }

    @Test
    fun `deadline alone does not create a parcel`() {
        assertNull(ParcelParser.parse("Напоминаем: хранение до 12.07", today = today))
    }

    @Test
    fun `reverse target — qr fills newest active trackless parcel within 72h`() {
        val now = System.currentTimeMillis()
        val qrReady = Parcel(id = "a", status = "ожидается", barcodeValue = "", pickupCodeDigits = "4455", createdAt = now - 1000)
        val old = Parcel(id = "b", status = "ожидается", barcodeValue = "", createdAt = now - 73 * 3600_000L)
        val done = Parcel(id = "c", status = "забрано", barcodeValue = "", createdAt = now - 500)
        val withTrack = Parcel(id = "d", status = "ожидается", barcodeValue = "AB123", createdAt = now - 500)
        assertEquals("a", ParcelParser.findReverseTarget(listOf(old, done, withTrack, qrReady), now)?.id)
        assertNull(ParcelParser.findReverseTarget(listOf(old, done, withTrack), now))
    }

    @Test
    fun `forward target — sms fills qr parcel without address, same shop`() {
        val now = System.currentTimeMillis()
        val qrParcel = Parcel(id = "q", status = "ожидается", barcodeValue = "QRDATA", shop = "Ozon", createdAt = now - 1000)
        val parsed = ParsedParcel(shop = "Ozon", pickupCode = "4455", address = "ул. Ленина 10")
        assertEquals("q", ParcelParser.findForwardTarget(listOf(qrParcel), parsed, now)?.id)
        // чужой магазин — не трогаем
        val other = parsed.copy(shop = "Магнит")
        assertNull(ParcelParser.findForwardTarget(listOf(qrParcel), other, now))
        // адрес уже стоит — кандидат не подходит (это уже не «пустая» QR-запись)
        val filled = qrParcel.copy(pickupAddress = "другой адрес")
        assertNull(ParcelParser.findForwardTarget(listOf(filled), parsed, now))
    }

    @Test
    fun `storage reminders last day and overdue only`() {
        val dayAfter = LocalDate.of(2026, 12, 13).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val todayNoon = today.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val yesterday = LocalDate.of(2026, 12, 11).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val parcels = listOf(
            Parcel(id = "1", status = "ожидается", storageDeadline = dayAfter), // завтра — молчим
            Parcel(id = "2", status = "ожидается", storageDeadline = todayNoon), // сегодня — последний день
            Parcel(id = "3", status = "забрано", storageDeadline = yesterday), // забрано — молчим
            Parcel(id = "4", status = "забрать", storageDeadline = yesterday), // просрочено
            Parcel(id = "5", status = "ожидается", storageDeadline = null), // без срока
        )
        val r = ParcelParser.storageReminders(parcels, today)
        assertEquals(setOf("2", "4"), r.map { it.first.id }.toSet())
        assertEquals(0L, r.first { it.first.id == "2" }.second)
        assertEquals(-1L, r.first { it.first.id == "4" }.second)
    }
}
