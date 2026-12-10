package app.duo.home.vpn.engine

import java.io.ByteArrayOutputStream

/**
 * Минимальный разбор/сборка IPv4 + UDP пакетов для цикла `tun0` в [app.duo.home.vpn.DuoVpnService]:
 * дропаем QUIC (UDP 443), форвардим DNS (UDP 53) на 1.1.1.1, остальное молча отбрасываем.
 * Чистые функции над массивами — покрыты unit-тестами.
 */
object IpPackets {

    /** Номера протоколов IPv4. */
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    data class UdpDatagram(
        val srcIp: String,
        val dstIp: String,
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray,
    )

    /** Что делать с пакетом из tun. */
    enum class Decision { DROP_QUIC, FORWARD_DNS, DROP }

    /** Разобрать IPv4/UDP-пакет; `null` для всего остального (TCP, IPv6, мусор). */
    fun parseUdpIpv4(packet: ByteArray): UdpDatagram? {
        if (packet.size < 28) return null
        if ((packet[0].toInt() shr 4) != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || packet.size < ihl + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP
        val totalLen = u16(packet, 2)
        if (totalLen < ihl + 8 || totalLen > packet.size) return null

        val srcIp = ipToString(packet, 12)
        val dstIp = ipToString(packet, 16)
        val srcPort = u16(packet, ihl)
        val dstPort = u16(packet, ihl + 2)
        val udpLen = u16(packet, ihl + 4)
        if (udpLen < 8 || ihl + udpLen > totalLen) return null
        val payload = packet.copyOfRange(ihl + 8, ihl + udpLen)
        return UdpDatagram(srcIp, dstIp, srcPort, dstPort, payload)
    }

    /** Решение по пакету из tun (без аллокаций там, где возможно). */
    fun decide(packet: ByteArray): Decision {
        val d = parseUdpIpv4(packet) ?: return Decision.DROP
        return when (d.dstPort) {
            443 -> Decision.DROP_QUIC // QUIC — принудительно убиваем, клиент уйдёт на TCP/TLS
            53 -> Decision.FORWARD_DNS
            else -> Decision.DROP
        }
    }

    /** Собрать IPv4/UDP-пакет с корректными checksum (IP и UDP с псевдозаголовком). */
    fun buildUdpIpv4(
        srcIp: String,
        dstIp: String,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray? {
        val src = ipv4ToBytes(srcIp) ?: return null
        val dst = ipv4ToBytes(dstIp) ?: return null
        val udpLen = 8 + payload.size
        val totalLen = 20 + udpLen

        val udp = ByteArray(udpLen)
        udp[0] = ((srcPort shr 8) and 0xFF).toByte()
        udp[1] = (srcPort and 0xFF).toByte()
        udp[2] = ((dstPort shr 8) and 0xFF).toByte()
        udp[3] = (dstPort and 0xFF).toByte()
        udp[4] = ((udpLen shr 8) and 0xFF).toByte()
        udp[5] = (udpLen and 0xFF).toByte()
        // checksum = 0 пока не посчитан
        payload.copyInto(udp, 8)

        // Псевдозаголовок: src(4) + dst(4) + 0 + 17 + udpLen(2)
        val pseudo = ByteArrayOutputStream(12).apply {
            write(src); write(dst); write(0); write(17)
            write((udpLen shr 8) and 0xFF); write(udpLen and 0xFF)
        }.toByteArray()
        // Сумма псевдозаголовока + UDP (поле checksum в udp пока 0), затем инверсия;
        // в IPv4 нулевой результат заменяем на 0xFFFF (0 означает «не считался»).
        var udpSum = foldedSum(pseudo) + foldedSum(udp)
        while (udpSum shr 16 != 0) udpSum = (udpSum and 0xFFFF) + (udpSum shr 16)
        var udpCk = udpSum.inv() and 0xFFFF
        if (udpCk == 0) udpCk = 0xFFFF
        udp[6] = ((udpCk shr 8) and 0xFF).toByte()
        udp[7] = (udpCk and 0xFF).toByte()

        val ip = ByteArray(20)
        ip[0] = 0x45 // v4, IHL=5
        ip[1] = 0x00
        ip[2] = ((totalLen shr 8) and 0xFF).toByte()
        ip[3] = (totalLen and 0xFF).toByte()
        ip[4] = 0x00; ip[5] = 0x00 // id
        ip[6] = 0x40; ip[7] = 0x00 // DF
        ip[8] = 64 // TTL
        ip[9] = 17 // UDP
        // ip[10..11] — checksum, пока 0
        src.copyInto(ip, 12)
        dst.copyInto(ip, 16)
        val ipCk = foldedSum(ip).inv() and 0xFFFF
        ip[10] = ((ipCk shr 8) and 0xFF).toByte()
        ip[11] = (ipCk and 0xFF).toByte()

        return ip + udp
    }

    /** Internet checksum (RFC 1071): инвертированная сумма 16-битных слов (0 → 0xFFFF для UDP). */
    fun checksum(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int =
        foldedSum(data, offset, length).inv() and 0xFFFF

    /** Сумма 16-битных слов со схлопыванием переноса, БЕЗ инверсии (для составных checksum). */
    private fun foldedSum(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var sum = 0
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum
    }

    private fun u16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun ipToString(b: ByteArray, off: Int): String =
        "${b[off].toInt() and 0xFF}.${b[off + 1].toInt() and 0xFF}.${b[off + 2].toInt() and 0xFF}.${b[off + 3].toInt() and 0xFF}"

    private fun ipv4ToBytes(ip: String): ByteArray? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0..3) {
            val n = parts[i].toIntOrNull() ?: return null
            if (n !in 0..255) return null
            out[i] = n.toByte()
        }
        return out
    }
}
