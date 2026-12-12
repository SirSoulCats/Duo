package app.duo.home.vpn

import app.duo.home.vpn.engine.BypassPicker
import app.duo.home.vpn.engine.BypassStrategies
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.engine.ProbeResult
import app.duo.home.vpn.engine.TlsClientHello
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Чистая TLS-логика обхода: сборка/разбор ClientHello, разрез TLS-записи,
 * планы всех 5 стратегий и выбор лучшей по замерам. Ни одного сокета.
 */
class TlsBypassTest {

    private val flight = TlsClientHello.build("www.youtube.com")

    @Test
    fun `client hello is a single valid record with parseable sni`() {
        assertTrue(flight.size > 60)
        assertEquals(0x16, flight[0].toInt() and 0xFF)
        assertEquals(flight.size, 5 + TlsClientHello.u16(flight, 3))

        val info = TlsClientHello.parseSni(flight)
        assertNotNull(info)
        val sniInfo = info!!
        assertEquals("www.youtube.com", sniInfo.sni)
        assertEquals(flight.size, sniInfo.recordEnd)
        // SNI действительно лежит в байтах рекорда по заявленному смещению
        assertEquals("www.youtube.com", String(flight, sniInfo.sniOffset, sniInfo.sniLen, Charsets.US_ASCII))
        assertTrue(sniInfo.sniOffset > 5 && sniInfo.sniLen == "www.youtube.com".length)
    }

    @Test
    fun `record split produces two valid records without data loss`() {
        val info = TlsClientHello.parseSni(flight)!!
        val (first, second) = TlsClientHello.splitRecord(flight, info.sniOffset, info.sniLen)
        assertTrue(second.isNotEmpty())

        // Оба — валидные handshake record: тип и длина из заголовка совпадают с фактическими
        assertEquals(0x16, first[0].toInt() and 0xFF)
        assertEquals(first.size - 5, TlsClientHello.u16(first, 3))
        assertEquals(0x16, second[0].toInt() and 0xFF)
        assertEquals(second.size - 5, TlsClientHello.u16(second, 3))

        // Конкатенация payload'ов равна исходному payload
        val originalPayload = flight.copyOfRange(5, flight.size)
        val joined = first.copyOfRange(5, first.size) + second.copyOfRange(5, second.size)
        assertArrayEquals(originalPayload, joined)

        // Разрез проходит внутри SNI-домена (не в заголовке и не после имени)
        val splitAt = first.size
        assertTrue(splitAt > info.sniOffset)
        assertTrue(splitAt < info.sniOffset + info.sniLen)
    }

    @Test
    fun `every strategy plan is lossless`() {
        for (strategy in BypassStrategy.entries) {
            val plan = BypassStrategies.plan(strategy, flight)
            assertTrue("plan of $strategy is empty", plan.isNotEmpty())
            // Сплит-стратегии переписывают length-поле в заголовке первой части (это и есть цель
            // обхода), поэтому для них сравниваем payload'ы обеих записей с payload исходного;
            // для остальных стратегий байты должны совпадать целиком.
            val (expected, joined) = when (strategy) {
                BypassStrategy.TLS_RECORD_SPLIT,
                BypassStrategy.DOH_RECORD_SPLIT,
                -> {
                    val first = plan[0].bytes
                    val second = plan[1].bytes
                    val payload = first.copyOfRange(5, first.size) + second.copyOfRange(5, second.size)
                    flight.copyOfRange(5, flight.size) to payload
                }

                else -> flight to plan.filter { it.bytes.isNotEmpty() }.fold(ByteArray(0)) { acc, chunk -> acc + chunk.bytes }
            }
            assertArrayEquals("strategy=$strategy", expected, joined)
            plan.forEach { assertTrue("delay >= 0", it.delayMs >= 0) }
        }
    }

    @Test
    fun `split strategies emit exactly two valid records`() {
        for (strategy in listOf(BypassStrategy.TLS_RECORD_SPLIT, BypassStrategy.DOH_RECORD_SPLIT)) {
            val plan = BypassStrategies.plan(strategy, flight)
            assertEquals(2, plan.size)
            for (chunk in plan) {
                assertEquals(0x16, chunk.bytes[0].toInt() and 0xFF)
                assertEquals(chunk.bytes.size - 5, TlsClientHello.u16(chunk.bytes, 3))
            }
        }
    }

    @Test
    fun `oob strategy sends first byte as urgent`() {
        val plan = BypassStrategies.plan(BypassStrategy.OOB_URGENT_DESYNC, flight)
        assertEquals(2, plan.size)
        assertTrue(plan[0].bytes.isEmpty())
        assertEquals(flight[0].toInt() and 0xFF, plan[0].urgentByte)
        assertArrayEquals(flight, plan[1].bytes)
    }

    @Test
    fun `chunked 8b cuts the head into8-byte chunks`() {
        val plan = BypassStrategies.plan(BypassStrategy.CHUNKED_8B, flight)
        assertTrue(plan.size > 3)
        plan.dropLast(1).forEach { assertEquals(8, it.bytes.size) }
        // первая порция — сразу, остальные — с паузой
        assertEquals(0L, plan[0].delayMs)
        assertTrue(plan[1].delayMs > 0)
    }

    @Test
    fun `tcp multi split cuts into four segments`() {
        val plan = BypassStrategies.plan(BypassStrategy.TCP_MULTI_SPLIT, flight)
        assertEquals(4, plan.size)
        val total = plan.sumOf { it.bytes.size }
        assertEquals(flight.size, total)
    }

    @Test
    fun `picker chooses the fastest answered strategy`() {
        val results = listOf(
            ProbeResult(BypassStrategy.TLS_RECORD_SPLIT, 300L),
            ProbeResult(BypassStrategy.TCP_MULTI_SPLIT, 120L),
            ProbeResult(BypassStrategy.OOB_URGENT_DESYNC, null),
            ProbeResult(BypassStrategy.CHUNKED_8B, 450L),
        )
        assertEquals(BypassStrategy.TCP_MULTI_SPLIT, BypassPicker.pick(results))
        assertNull(BypassPicker.pick(listOf(ProbeResult(BypassStrategy.CHUNKED_8B, null))))
        assertNull(BypassPicker.pick(emptyList()))
        // Ничья — первая из равных
        val tie = listOf(
            ProbeResult(BypassStrategy.DOH_RECORD_SPLIT, 100L),
            ProbeResult(BypassStrategy.TLS_RECORD_SPLIT, 100L),
        )
        assertEquals(BypassStrategy.DOH_RECORD_SPLIT, BypassPicker.pick(tie))
    }
}
