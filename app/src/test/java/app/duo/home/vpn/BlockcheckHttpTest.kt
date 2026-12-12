package app.duo.home.vpn

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * readBody: терминаторы заголовков (CRLF/LF/смешанный), Content-Length,
 * chunked, 204/304, обрывы. Только байты в памяти — без сети и сокетов.
 */
class BlockcheckHttpTest {

    private fun body(bytes: ByteArray): VpnBlockcheck.Outcome =
        VpnBlockcheck.readBody(ByteArrayInputStream(bytes))

    private fun head(text: String): ByteArray = text.toByteArray(Charsets.ISO_8859_1)

    @Test
    fun crlfWithContentLength_readsExactBody() {
        val payload = ByteArray(100) { it.toByte() }
        val o = body(head("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n") + payload)
        assertEquals(0, o.rank)
        assertEquals("OK 100 Б", o.verdict)
    }

    @Test
    fun lfOnlyHeaders_areAccepted() {
        // Раньше state-machine требовала только CRLF → «заголовки > 8 КБ» на LF
        val payload = ByteArray(50) { 1 }
        val o = body(head("HTTP/1.1 200 OK\nServer: x\nContent-Length: 50\n\n") + payload)
        assertEquals(0, o.rank)
        assertEquals("OK 50 Б", o.verdict)
    }

    @Test
    fun status204_noBody_isOk() {
        val o = body(head("HTTP/1.1 204 No Content\r\n\r\n"))
        assertEquals(0, o.rank)
        assertEquals("OK без тела", o.verdict)
    }

    @Test
    fun chunked_decodesChunkSizes() {
        val part1 = ByteArray(600) { 2 } // 0x258
        val part2 = ByteArray(400) { 3 } // 0x190
        val resp = head("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n") +
            head("258\r\n") + part1 + head("\r\n") +
            head("190\r\n") + part2 + head("\r\n") +
            head("0\r\n\r\n")
        val o = body(resp)
        assertEquals(0, o.rank)
        assertEquals("OK 1000 Б", o.verdict)
    }

    @Test
    fun earlyEof_withContentLength_isBreak() {
        val resp = head("HTTP/1.1 200 OK\r\nContent-Length: 500\r\n\r\n") + ByteArray(100)
        val o = body(resp)
        assertEquals(6, o.rank)
        assertTrue("detail: ${o.detail}", o.detail.contains("Content-Length"))
    }

    @Test
    fun headersWithoutTerminator_overLimit_hasHexPreview() {
        val junk = head("HTTP/1.1 200 OK\r\nX-Pad: ") + ByteArray(9000) { 'y'.code.toByte() }
        val o = body(junk)
        assertEquals(6, o.rank)
        assertEquals("заголовки > 8 КБ", o.verdict)
        assertTrue("preview: ${o.detail}", o.detail.startsWith("байты: "))
        assertTrue("preview: ${o.detail}", o.detail.contains("48 54 54 50")) // "HTTP" в hex
    }

    @Test
    fun eofBeforeTerminator_isBreak() {
        val o = body(head("HTTP/1.1 200 OK\r\nServer: x"))
        assertEquals(6, o.rank)
        assertEquals("обрыв до заголовков", o.verdict)
    }

    @Test
    fun httpErrorStatus_rank3() {
        val o = body(head("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n"))
        assertEquals(3, o.rank)
        assertEquals("HTTP 403", o.verdict)
    }

    @Test
    fun closeWithoutBody_isMolchit() {
        val o = body(head("HTTP/1.1 200 OK\r\n\r\n"))
        assertEquals(8, o.rank)
        assertEquals("молчит (0 байт тела)", o.verdict)
    }

    @Test
    fun mixedTerminators_crlfThenLf_areAccepted() {
        val payload = ByteArray(30) { 4 }
        val o = body(head("HTTP/1.1 200 OK\r\nContent-Length: 30\n\n") + payload)
        assertEquals(0, o.rank)
        assertEquals("OK 30 Б", o.verdict)
    }
}
