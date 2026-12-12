package app.duo.home.vpn

import app.duo.home.vpn.engine.DnsOverHttps
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Чистый DNS-over-HTTPS: сборка A-запроса и разбор ответа с 0xC0-указателями. Всё в памяти. */
class DnsOverHttpsTest {

    @Test
    fun `query has correct header and question for A IN`() {
        val query = DnsOverHttps.buildQuery("www.youtube.com", 0x1234)
        // ID big-endian
        assertEquals(0x12, query[0].toInt() and 0xFF)
        assertEquals(0x34, query[1].toInt() and 0xFF)
        // RD=1, QDCOUNT=1, остальные счётчики нулевые
        assertEquals(0x01, query[2].toInt() and 0xFF)
        assertEquals(0x00, query[3].toInt() and 0xFF)
        assertEquals(1, u16(query, 4))
        assertEquals(0, u16(query, 6))
        assertEquals(0, u16(query, 8))
        assertEquals(0, u16(query, 10))

        // QNAME: www / youtube / com / 0
        var pos = 12
        val labels = ArrayList<String>()
        while (query[pos].toInt() != 0) {
            val len = query[pos].toInt() and 0xFF
            labels.add(String(query, pos + 1, len, Charsets.US_ASCII))
            pos += 1 + len
        }
        pos++ // нуль-терминатор
        assertEquals(listOf("www", "youtube", "com"), labels)
        assertEquals(1, u16(query, pos)) // QTYPE = A
        assertEquals(1, u16(query, pos + 2)) // QCLASS = IN
        assertEquals(query.size, pos + 4)
    }

    @Test
    fun `parse a response with compressed answer name`() {
        val response = buildResponse(id = 0x4321, ip = "142.250.191.14")
        assertEquals(listOf("142.250.191.14"), DnsOverHttps.parseAResponse(response, expectId = 0x4321))
        // Другой id — мусор/подделка, не принимаем
        assertTrue(DnsOverHttps.parseAResponse(response, expectId = 1).isEmpty())
    }

    @Test
    fun `parse skips non a answers and honours rcode`() {
        val response = buildResponse(id = 7, ip = "1.2.3.4")
        // Ломаем RCODE (нибble младших4 байтов flags)
        response[3] = ((response[3].toInt() and 0xF0) or 0x03).toByte()
        assertTrue(DnsOverHttps.parseAResponse(response, expectId = 7).isEmpty())
    }

    @Test
    fun `query name parses and build a response roundtrips through the parser`() {
        val query = DnsOverHttps.buildQuery("www.youtube.com", 0x5555)
        val parsed = DnsOverHttps.parseQueryName(query)!!
        assertEquals("www.youtube.com", parsed.first)
        assertEquals(1, u16(query, parsed.second)) // QTYPE = A

        // Собираем ответ с двумя A-записями (указатель 0xC00C на QNAME) — ровно то,
        // что шлёт туннельный форвардер, когда UDP/53 режут
        val response = DnsOverHttps.buildAResponse(query, listOf("142.250.1.1", "142.250.1.2"))!!
        assertEquals(listOf("142.250.1.1", "142.250.1.2"), DnsOverHttps.parseAResponse(response, expectId = 0x5555))
        assertTrue(DnsOverHttps.parseAResponse(response, expectId = 0x1111).isEmpty())
    }

    @Test
    fun `build a response rejects garbage and non a queries`() {
        assertNull(DnsOverHttps.buildAResponse(ByteArray(4), listOf("1.2.3.4")))
        // QTYPE → AAAA (28): форвардер отвечает только на A
        val aaaa = DnsOverHttps.buildQuery("example.com", 1)
        aaaa[aaaa.size - 4] = 0
        aaaa[aaaa.size - 3] = 28
        assertNull(DnsOverHttps.buildAResponse(aaaa, listOf("1.2.3.4")))
        assertNull(DnsOverHttps.buildAResponse(DnsOverHttps.buildQuery("x.test", 2), emptyList()))
    }

    @Test
    fun `truncated and empty responses parse to empty list`() {
        assertTrue(DnsOverHttps.parseAResponse(ByteArray(4)).isEmpty())
        assertTrue(DnsOverHttps.parseAResponse(ByteArray(0)).isEmpty())
    }

    private fun u16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    /** Ответ: header + вопрос (как в buildQuery) + ответ с указателем 0xC00C на QNAME. */
    private fun buildResponse(id: Int, ip: String): ByteArray {
        val question = ByteArrayOutputStream().apply {
            for (label in listOf("www", "youtube", "com")) {
                write(label.length)
                write(label.toByteArray(Charsets.US_ASCII))
            }
            write(0)
            write(0); write(1) // A
            write(0); write(1) // IN
        }.toByteArray()

        val ipBytes = ip.split('.').map { part -> part.toInt().toByte() }.toByteArray()
        val answer = ByteArrayOutputStream().apply {
            write(0xC0); write(0x0C) // pointer → offset 12 (QNAME)
            write(0); write(1) // type A
            write(0); write(1) // class IN
            write(0); write(0); write(0); write(60) // TTL
            write(0); write(ipBytes.size)
            write(ipBytes)
        }.toByteArray()

        val header = ByteArray(12)
        header[0] = ((id shr 8) and 0xFF).toByte()
        header[1] = (id and 0xFF).toByte()
        header[2] = 0x81.toByte() // QR | RD
        header[3] = 0x80.toByte() // RA | RCODE=0
        header[5] = 1 // QDCOUNT
        header[7] = 1 // ANCOUNT
        return header + question + answer
    }
}
