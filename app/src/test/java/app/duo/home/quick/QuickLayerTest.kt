package app.duo.home.quick

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** C2: чистые части quick-слоя — шина QR-захвата и реестр быстрых действий. */
class QuickLayerTest {

    @After
    fun resetBus() = ParcelQrBus.consume()

    @Test
    fun `qr bus submit exposes pending scan and consume clears it`() {
        val scan = ParcelQrScan(value = "1234567890123", imageBase64Webp = "abc", ocrText = null)
        ParcelQrBus.submit(scan)
        assertEquals(scan, ParcelQrBus.pending.value)
        ParcelQrBus.consume()
        assertNull(ParcelQrBus.pending.value)
    }

    @Test
    fun `qr bus latest submit overwrites previous`() {
        ParcelQrBus.submit(ParcelQrScan(value = "first"))
        ParcelQrBus.submit(ParcelQrScan(ocrText = "4821"))
        assertEquals("4821", ParcelQrBus.pending.value?.ocrText)
        assertNull(ParcelQrBus.pending.value?.value)
    }

    @Test
    fun `quick action byId resolves known ids and falls back to status`() {
        assertEquals(QuickAction.STATUS, QuickAction.byId("status"))
        assertEquals(QuickAction.QUICK_ADD, QuickAction.byId("add"))
        assertEquals(QuickAction.CAPTURE, QuickAction.byId("capture"))
        assertEquals(QuickAction.STATUS, QuickAction.byId(null))
        assertEquals(QuickAction.STATUS, QuickAction.byId(""))
        assertEquals(QuickAction.STATUS, QuickAction.byId("unknown-action"))
    }

    @Test
    fun `quick action ids are the stable contract with tiles and widget`() {
        // Id пишутся в плитки/виджет/интенты; переименование ломает сохранённые ярлыки.
        assertEquals(setOf("status", "add", "capture"), QuickAction.entries.map { it.id }.toSet())
        assertEquals(3, QuickAction.entries.distinctBy { it.id }.size)
    }
}
