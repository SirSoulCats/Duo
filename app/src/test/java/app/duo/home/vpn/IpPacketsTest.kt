package app.duo.home.vpn

import app.duo.home.vpn.engine.IpPackets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Пакеты tun0: сборка/разбор IPv4+UDP с корректными checksum и правила цикла
 * (QUIC → дроп, DNS → форвард). Всё в памяти, без сокетов.
 */
class IpPacketsTest {

    @Test
    fun `checksum matches the rfc example`() {
        // Пример из RFC 1071 / Wikipedia: 00 01 f2 03 f4 f5 f6 f7 → 0x220d
        val data = byteArrayOf(0x00, 0x01, 0xF2.toByte(), 0x03, 0xF4.toByte(), 0xF5.toByte(), 0xF6.toByte(), 0xF7.toByte())
        assertEquals(0x220D, IpPackets.checksum(data))
    }

    @Test
    fun `built udp packet roundtrips through the parser`() {
        val payload = "hello-duo-dns".toByteArray()
        val packet = IpPackets.buildUdpIpv4("10.111.222.1", "1.1.1.1", 54321, 53, payload)
        assertEquals(20 + 8 + payload.size, packet!!.size)

        // IP-заголовок валиден: checksum всех20 байтов (включая сам checksum) даёт 0
        assertEquals(0, IpPackets.checksum(packet, 0, 20))

        val parsed = IpPackets.parseUdpIpv4(packet)
        assertEquals("10.111.222.1", parsed!!.srcIp)
        assertEquals("1.1.1.1", parsed.dstIp)
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertArrayEquals(payload, parsed.payload)
    }

    @Test
    fun `udp checksum is present and verifiable`() {
        val payload = ByteArray(40) { it.toByte() }
        val packet = IpPackets.buildUdpIpv4("192.168.0.1", "8.8.8.8", 12345, 443, payload)!!
        // Ненулевой checksum UDP (0 означал бы «не считался»)
        val udpCk = ((packet[26].toInt() and 0xFF) shl 8) or (packet[27].toInt() and 0xFF)
        assertNotEqualsHelper(0, udpCk)
        // Стандартная проверка UDP: псевдозаголовок + (заголовок UDP с checksum) → ровно 0xFFFF
        val ip = packet.copyOfRange(0, 20)
        val udp = packet.copyOfRange(20, packet.size)
        val pseudo = byteArrayOf(
            ip[12], ip[13], ip[14], ip[15],
            ip[16], ip[17], ip[18], ip[19],
            0x00, 0x11, // zero + protocol UDP
            udp[4], udp[5], // UDP length
        )
        var verify = checksumFolded(pseudo) + checksumFolded(udp)
        while (verify shr 16 != 0) verify = (verify and 0xFFFF) + (verify shr 16)
        assertEquals(0xFFFF, verify)
    }

    @Test
    fun `decide drops quic and forwards dns only`() {
        val dns = IpPackets.buildUdpIpv4("10.111.222.1", "8.8.8.8", 5555, 53, ByteArray(12))!!
        assertEquals(IpPackets.Decision.FORWARD_DNS, IpPackets.decide(dns))

        val quic = IpPackets.buildUdpIpv4("10.111.222.1", "142.250.1.1", 5555, 443, ByteArray(20))!!
        assertEquals(IpPackets.Decision.DROP_QUIC, IpPackets.decide(quic))

        val otherUdp = IpPackets.buildUdpIpv4("10.111.222.1", "1.2.3.4", 5555, 12345, ByteArray(8))!!
        assertEquals(IpPackets.Decision.DROP, IpPackets.decide(otherUdp))

        // Не UDP (например, TCP из приложения, игнорирующего прокси) — DROP
        val tcp = dns.copyOf()
        tcp[9] = 6
        assertEquals(IpPackets.Decision.DROP, IpPackets.decide(tcp))

        // Мусор короче заголовка — DROP
        assertEquals(IpPackets.Decision.DROP, IpPackets.decide(ByteArray(4)))
    }

    @Test
    fun `parser rejects truncated packets`() {
        val packet = IpPackets.buildUdpIpv4("10.0.0.1", "10.0.0.2", 1, 2, ByteArray(4))!!
        // Обрезанный totalLength — не парсим
        val truncated = packet.copyOf(packet.size - 2)
        org.junit.Assert.assertNull(IpPackets.parseUdpIpv4(truncated))
        // Не тот протокол
        val sctp = packet.copyOf()
        sctp[9] = 132.toByte()
        org.junit.Assert.assertNull(IpPackets.parseUdpIpv4(sctp))
    }

    private fun assertNotEqualsHelper(expected: Int, actual: Int) {
        org.junit.Assert.assertNotEquals(expected, actual)
    }

    private fun checksumFolded(data: ByteArray): Int {
        var sum = 0
        var i = 0
        while (i + 1 < data.size) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < data.size) sum += (data[i].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum
    }
}
