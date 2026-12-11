package app.duo.home.vpn

import app.duo.home.vpn.engine.ProxyProto
import app.duo.home.vpn.engine.TrafficClass
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Разбор SOCKS5 и HTTP CONNECT + классификация хостов. Чистые функции, без сокетов. */
class ProxyProtoTest {

    @Test
    fun `socks5 connect request for a domain`() {
        val request = ProxyProto.socksConnectRequest(ProxyProto.Target("www.youtube.com", 443, isDomain = true))
        assertEquals(5, request[0].toInt())
        assertEquals(1, request[1].toInt()) // CONNECT
        assertEquals(0, request[2].toInt()) // RSV
        assertEquals(3, request[3].toInt()) // ATYP = domain
        val len = request[4].toInt() and 0xFF
        assertEquals("www.youtube.com", String(request, 5, len, Charsets.US_ASCII))
        val portOffset = 5 + len
        assertEquals(443, ((request[portOffset].toInt() and 0xFF) shl 8) or (request[portOffset + 1].toInt() and 0xFF))
        assertEquals(request.size, portOffset + 2)
    }

    @Test
    fun `socks5 connect request for ipv4 uses atyp 1`() {
        val request = ProxyProto.socksConnectRequest(ProxyProto.Target("149.154.175.100", 8443, isDomain = false))
        assertEquals(1, request[3].toInt()) // ATYP = IPv4
        val ip = (4..7).map { request[it].toInt() and 0xFF }.joinToString(".")
        assertEquals("149.154.175.100", ip)
        val portOffset = 8
        assertEquals(8443, ((request[portOffset].toInt() and 0xFF) shl 8) or (request[portOffset + 1].toInt() and 0xFF))
    }

    @Test
    fun `read domain address and port from stream`() {
        val bytes = byteArrayOf(15) + "www.youtube.com".toByteArray() + byteArrayOf(0x01, 0xBB.toByte())
        val input = ByteArrayInputStream(bytes)
        assertEquals("www.youtube.com", ProxyProto.readAddress(input, 0x03))
        assertEquals(443, ProxyProto.readPort(input))
        assertEquals(-1, input.read()) // поток исчерпан
    }

    @Test
    fun `read ipv4 address from stream`() {
        val bytes = byteArrayOf(149.toByte(), 154.toByte(), 175.toByte(), 100.toByte(), 0x01, 0xBB.toByte())
        val input = ByteArrayInputStream(bytes)
        assertEquals("149.154.175.100", ProxyProto.readAddress(input, 0x01))
        assertEquals(443, ProxyProto.readPort(input))
    }

    @Test
    fun `unknown atyp and truncated stream return null`() {
        assertNull(ProxyProto.readAddress(ByteArrayInputStream(byteArrayOf(9, 9, 9)), 0x09))
        assertNull(ProxyProto.readAddress(ByteArrayInputStream(ByteArray(0)), 0x03))
        assertNull(ProxyProto.readPort(ByteArrayInputStream(byteArrayOf(1))))
    }

    @Test
    fun `socks replies have the expected shape`() {
        val greeting = ProxyProto.socksGreetingReply()
        assertArrayEqualsHelper(byteArrayOf(0x05, 0x00), greeting)
        val ok = ProxyProto.socksConnectReply(0)
        // RFC 1928 success reply: VER=5 REP=0 RSV=0 ATYP=1 + 0.0.0.0:0 — байт-в-байт
        assertArrayEqualsHelper(
            byteArrayOf(0x05, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00),
            ok,
        )
        // Движок 10808 отвечает с BND.PORT=4096 (0x1000) — формат диагностики v0.8.3.3
        assertArrayEqualsHelper(
            byteArrayOf(0x05, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x10, 0x00),
            ProxyProto.socksConnectReply(0x1000),
        )
        val fail = ProxyProto.socksFailureReply()
        assertEquals(5, fail[0].toInt())
        assertEquals(1, fail[1].toInt())
    }

    @Test
    fun `http connect parsing`() {
        assertNotNull(ProxyProto.parseHttpConnect("CONNECT www.youtube.com:443 HTTP/1.1"))
        val target = ProxyProto.parseHttpConnect("CONNECT www.youtube.com:443 HTTP/1.1")!!
        assertEquals("www.youtube.com", target.host)
        assertEquals(443, target.port)
        assertTrue(target.isDomain)

        val ipTarget = ProxyProto.parseHttpConnect("CONNECT 149.154.175.100:443 HTTP/1.1")!!
        assertFalse(ipTarget.isDomain)
        assertEquals("149.154.175.100", ipTarget.host)

        val ipv6 = ProxyProto.parseHttpConnect("CONNECT [2606:4700::1]:443 HTTP/1.1")!!
        assertEquals("2606:4700::1", ipv6.host)
        assertEquals(443, ipv6.port)

        assertNull(ProxyProto.parseHttpConnect("GET / HTTP/1.1"))
        assertNull(ProxyProto.parseHttpConnect("CONNECT no-port-host HTTP/1.1"))
        assertNull(ProxyProto.parseHttpConnect(""))
    }

    @Test
    fun `read line consumes crlf and stops at empty line`() {
        val input = ByteArrayInputStream("CONNECT a:1 HTTP/1.1\r\nHost: a\r\n\r\n".toByteArray())
        assertEquals("CONNECT a:1 HTTP/1.1", ProxyProto.readLine(input))
        assertEquals("Host: a", ProxyProto.readLine(input))
        assertEquals("", ProxyProto.readLine(input))
        assertNull(ProxyProto.readLine(input))
    }

    @Test
    fun `traffic classification telegram vs bypass`() {
        assertTrue(TrafficClass.isTelegramHost("web.telegram.org"))
        assertTrue(TrafficClass.isTelegramHost("t.me"))
        assertFalse(TrafficClass.isTelegramHost("www.youtube.com"))

        assertTrue(TrafficClass.isBypassHost("www.youtube.com"))
        assertTrue(TrafficClass.isBypassHost("googlevideo.com"))
        assertTrue(TrafficClass.isBypassHost("cdn.discordapp.com"))
        assertTrue(TrafficClass.isBypassHost("www.instagram.com"))
        assertFalse(TrafficClass.isBypassHost("web.telegram.org"))
        assertFalse(TrafficClass.isBypassHost("ru.sberbankmobile"))
    }

    private fun assertArrayEqualsHelper(expected: ByteArray, actual: ByteArray) {
        org.junit.Assert.assertArrayEquals(expected, actual)
    }
}
