package app.duo.home.vpn.tun

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Чистая логика tun0-форвардера: Internet Checksum (RFC 1071) для IP и TCP
 * с псевдозаголовком, разбор IPv4/TCP-заголовков. Только ByteArray в памяти —
 * без сокетов и блокирующих вызовов.
 */
class TunPacketsTest {

    // ------------------------------------------------------------ ipChecksum

    @Test
    fun `ip checksum matches the rfc example`() {
        val data = byteArrayOf(0x00, 0x01, 0xF2.toByte(), 0x03, 0xF4.toByte(), 0xF5.toByte(), 0xF6.toByte(), 0xF7.toByte())
        assertEquals(0x220D, TunPackets.ipChecksum(data))
    }

    @Test
    fun `ip header checksum verifies to zero`() {
        val packet = buildSample()!!
        // Сумма заголовка IP (включая подставленный checksum) даёт ровно 0 → инверсия = 0
        assertEquals(0, TunPackets.ipChecksum(packet, 0, TunPackets.IP_HEADER_LEN))
    }

    // ------------------------------------------------------------ tcpChecksum

    @Test
    fun `tcp checksum is reproducible and verifies to ffff`() {
        val packet = buildSample()!!
        val tcp = packet.copyOfRange(TunPackets.IP_HEADER_LEN, packet.size)
        val src = TunPackets.ipv4ToBytes("10.111.222.1")!!
        val dst = TunPackets.ipv4ToBytes("142.250.1.1")!!

        // Занулённое поле checksum → та же функция даёт то значение, что стоит в пакете
        val stored = ((tcp[16].toInt() and 0xFF) shl 8) or (tcp[17].toInt() and 0xFF)
        val zeroed = tcp.copyOf()
        zeroed[16] = 0
        zeroed[17] = 0
        assertEquals(stored, TunPackets.tcpChecksum(src, dst, zeroed))

        // Псевдозаголовок + сегмент с checksum → ровно 0xFFFF (свойство инверсии)
        val pseudo = ByteArray(12)
        src.copyInto(pseudo, 0)
        dst.copyInto(pseudo, 4)
        pseudo[9] = 6
        pseudo[10] = ((tcp.size shr 8) and 0xFF).toByte()
        pseudo[11] = (tcp.size and 0xFF).toByte()
        var total = folded(pseudo) + folded(tcp)
        while (total shr 16 != 0) total = (total and 0xFFFF) + (total shr 16)
        assertEquals(0xFFFF, total)
    }

    // ------------------------------------------------------------ parseIpv4

    @Test
    fun `ipv4 header parses from a built packet`() {
        val packet = buildSample()!!
        val header = TunPackets.parseIpv4(packet)
        assertNotNull(header)
        val h = header!!
        assertEquals(TunPackets.IP_HEADER_LEN, h.ihl)
        assertEquals(packet.size, h.totalLength)
        assertEquals(6, h.protocol)
        assertEquals("10.111.222.1", h.srcIp)
        assertEquals("142.250.1.1", h.dstIp)
    }

    @Test
    fun `ipv4 parser rejects garbage and truncation`() {
        // Не IPv4 (версия 6)
        val v6 = buildSample()!!.copyOf().also { it[0] = 0x60.toByte() }
        assertNull(TunPackets.parseIpv4(v6))

        // Слишком короткий пакет
        assertNull(TunPackets.parseIpv4(ByteArray(10)))

        // totalLength больше фактического размера — обрезанный пакет
        val truncated = buildSample()!!.copyOf(buildSample()!!.size - 4)
        assertNull(TunPackets.parseIpv4(truncated))

        // IHL < 5 (5 — минимум по RFC)
        val badIhl = buildSample()!!.copyOf().also { it[0] = 0x44.toByte() }
        assertNull(TunPackets.parseIpv4(badIhl))
    }

    // ------------------------------------------------------------ parseTcp

    @Test
    fun `tcp segment roundtrips through build and parse`() {
        val payload = "GET / HTTP/1.1".toByteArray()
        val packet = TunPackets.buildIpv4TcpPacket(
            srcIp = "10.111.222.1",
            dstIp = "93.184.216.34",
            srcPort = 51_000,
            dstPort = 443,
            seq = 0x0A0B0C0D,
            ack = 0x11223344,
            flags = TunPackets.PSH or TunPackets.ACK,
            payload = payload,
        )
        assertNotNull(packet)
        val header = TunPackets.parseIpv4(packet!!)!!
        val seg = TunPackets.parseTcp(packet, header)
        assertNotNull(seg)
        val t = seg!!
        assertEquals(51_000, t.srcPort)
        assertEquals(443, t.dstPort)
        assertEquals(0x0A0B0C0D, t.seq)
        assertEquals(0x11223344, t.ack)
        assertEquals(TunPackets.PSH or TunPackets.ACK, t.flags)
        assertEquals(65_535, t.window)
        assertArrayEquals(payload, t.payload)
        assertEquals(false, t.isSyn)
        assertEquals(true, t.isAck)
        assertEquals(true, t.isPsh)
        assertEquals(false, t.isFin)
    }

    @Test
    fun `syn flag parses with empty payload`() {
        val packet = TunPackets.buildIpv4TcpPacket(
            srcIp = "10.111.222.1",
            dstIp = "142.250.1.1",
            srcPort = 40_000,
            dstPort = 443,
            seq = 12_345,
            ack = 0,
            flags = TunPackets.SYN,
            payload = ByteArray(0),
        )!!
        val seg = TunPackets.parseTcp(packet, TunPackets.parseIpv4(packet)!!)!!
        assertEquals(true, seg.isSyn)
        assertEquals(false, seg.isAck)
        assertEquals(0, seg.payload.size)
        assertEquals(12_345, seg.seq)
        assertEquals(0, seg.ack)
    }

    @Test
    fun `tcp parser rejects non tcp and broken data offset`() {
        val packet = buildSample()!!

        // Не TCP (protocol = 17)
        val udpHeader = TunPackets.parseIpv4(packet)!!.copy(protocol = 17)
        assertNull(TunPackets.parseTcp(packet, udpHeader))

        // dataOffset = 4 (< 20 байт) — невалидный заголовок
        val badOffset = packet.copyOf()
        badOffset[TunPackets.IP_HEADER_LEN + 12] = (4 shl 4).toByte()
        assertNull(TunPackets.parseTcp(badOffset, TunPackets.parseIpv4(badOffset)!!))
    }

    // ------------------------------------------------------------ helpers

    private fun buildSample(): ByteArray? = TunPackets.buildIpv4TcpPacket(
        srcIp = "10.111.222.1",
        dstIp = "142.250.1.1",
        srcPort = 12_345,
        dstPort = 443,
        seq = 1,
        ack = 2,
        flags = TunPackets.ACK,
        payload = "hello".toByteArray(),
    )

    private fun folded(data: ByteArray): Int {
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
