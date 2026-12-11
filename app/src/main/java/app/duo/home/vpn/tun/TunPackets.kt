package app.duo.home.vpn.tun

/**
 * Чистый разбор и сборка IPv4/TCP-пакетов туннельного стека Duo — только байты в памяти,
 * никаких сокетов, поэтому всё покрыто unit-тестами.
 *
 *  - [parseIpv4] / [parseTcp] — заголовки из tun0 (версия, IHL, totalLength, протокол,
 *    порты, seq/ack, flags, dataOffset);
 *  - [ipChecksum] / [tcpChecksum] — Internet Checksum (RFC 1071), для TCP с псевдозаголовком;
 *  - [buildIpv4TcpPacket] — сегмент в tun0 с уже подставленными checksum.
 */
object TunPackets {

    // TCP flags (младшие 4 бита флага в байте offset 13)
    const val FIN = 0x01
    const val SYN = 0x02
    const val RST = 0x04
    const val PSH = 0x08
    const val ACK = 0x10

    const val TCP_HEADER_LEN = 20
    const val IP_HEADER_LEN = 20

    /** Разобранный IPv4-заголовок. [totalLength] — длина всего пакета из заголовка. */
    data class Ipv4Header(
        val ihl: Int,
        val totalLength: Int,
        val protocol: Int,
        val srcIp: String,
        val dstIp: String,
    )

    /** Разобранный TCP-сегмент вместе с payload. */
    data class TcpSegment(
        val srcPort: Int,
        val dstPort: Int,
        val seq: Int,
        val ack: Int,
        val flags: Int,
        val window: Int,
        val payload: ByteArray,
    ) {
        val isSyn: Boolean get() = flags and SYN != 0
        val isAck: Boolean get() = flags and ACK != 0
        val isFin: Boolean get() = flags and FIN != 0
        val isRst: Boolean get() = flags and RST != 0
        val isPsh: Boolean get() = flags and PSH != 0
    }

    /** IPv4-заголовок; `null` — не IPv4, IHL < 5 или пакет обрезан. */
    fun parseIpv4(packet: ByteArray): Ipv4Header? {
        if (packet.size < IP_HEADER_LEN) return null
        if (((packet[0].toInt() shr 4) and 0x0F) != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < IP_HEADER_LEN || packet.size < ihl) return null
        val totalLength = u16(packet, 2)
        if (totalLength < ihl || totalLength > packet.size) return null
        val protocol = packet[9].toInt() and 0xFF
        return Ipv4Header(
            ihl = ihl,
            totalLength = totalLength,
            protocol = protocol,
            srcIp = ipToString(packet, 12),
            dstIp = ipToString(packet, 16),
        )
    }

    /** TCP-сегмент из пакета (границы — [Ipv4Header.totalLength]); `null` — не TCP или обрезан. */
    fun parseTcp(packet: ByteArray, header: Ipv4Header): TcpSegment? {
        if (header.protocol != 6) return null
        val ihl = header.ihl
        val end = header.totalLength
        if (end < ihl + TCP_HEADER_LEN || packet.size < end) return null
        val dataOffset = ((packet[ihl + 12].toInt() shr 4) and 0x0F) * 4
        if (dataOffset < TCP_HEADER_LEN || ihl + dataOffset > end) return null
        val flags = packet[ihl + 13].toInt() and 0x3F
        val payloadStart = ihl + dataOffset
        return TcpSegment(
            srcPort = u16(packet, ihl),
            dstPort = u16(packet, ihl + 2),
            seq = u32(packet, ihl + 4),
            ack = u32(packet, ihl + 8),
            flags = flags,
            window = u16(packet, ihl + 14),
            payload = packet.copyOfRange(payloadStart, end),
        )
    }

    /**
     * Internet Checksum (RFC 1071): инвертированная сумма 16-битных слов с схлопыванием
     * переноса. Поле checksum в [data] должно быть нулевым (вызыватель зануляет).
     */
    fun ipChecksum(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int =
        foldedSum(data, offset, length).inv() and 0xFFFF

    /**
     * Checksum TCP-сегмента с псевдозаголовком RFC 793:
     * src(4) + dst(4) + zero(1) + protocol=6(1) + tcpLength(2) + сегмент (поле checksum занулено).
     */
    fun tcpChecksum(srcIp: ByteArray, dstIp: ByteArray, tcpSegment: ByteArray): Int {
        val pseudo = ByteArray(12)
        srcIp.copyInto(pseudo, 0)
        dstIp.copyInto(pseudo, 4)
        pseudo[9] = 6 // TCP
        pseudo[10] = ((tcpSegment.size shr 8) and 0xFF).toByte()
        pseudo[11] = (tcpSegment.size and 0xFF).toByte()
        var sum = foldedSum(pseudo) + foldedSum(tcpSegment)
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }

    /**
     * Собрать валидный IPv4/TCP-сегмент (для ответов в tun0): заголовок IP с checksum,
     * TCP с псевдозаголовком, флаги [flags], окно 65535. `null` — кривые IP.
     */
    fun buildIpv4TcpPacket(
        srcIp: String,
        dstIp: String,
        srcPort: Int,
        dstPort: Int,
        seq: Int,
        ack: Int,
        flags: Int,
        payload: ByteArray,
    ): ByteArray? {
        val src = ipv4ToBytes(srcIp) ?: return null
        val dst = ipv4ToBytes(dstIp) ?: return null
        val tcpLen = TCP_HEADER_LEN + payload.size
        val totalLength = IP_HEADER_LEN + tcpLen
        if (totalLength > 0xFFFF) return null

        val tcp = ByteArray(tcpLen)
        tcp[0] = ((srcPort shr 8) and 0xFF).toByte()
        tcp[1] = (srcPort and 0xFF).toByte()
        tcp[2] = ((dstPort shr 8) and 0xFF).toByte()
        tcp[3] = (dstPort and 0xFF).toByte()
        tcp[4] = ((seq shr 24) and 0xFF).toByte()
        tcp[5] = ((seq shr 16) and 0xFF).toByte()
        tcp[6] = ((seq shr 8) and 0xFF).toByte()
        tcp[7] = (seq and 0xFF).toByte()
        tcp[8] = ((ack shr 24) and 0xFF).toByte()
        tcp[9] = ((ack shr 16) and 0xFF).toByte()
        tcp[10] = ((ack shr 8) and 0xFF).toByte()
        tcp[11] = (ack and 0xFF).toByte()
        tcp[12] = (5 shl 4).toByte() // dataOffset = 5 (20 байт), без опций
        tcp[13] = (flags and 0x3F).toByte()
        tcp[14] = 0xFF.toByte() // window = 65535
        tcp[15] = 0xFF.toByte()
        // tcp[16..17] — checksum, tcp[18..19] — urgent pointer (0)
        payload.copyInto(tcp, TCP_HEADER_LEN)
        val tcpCk = tcpChecksum(src, dst, tcp)
        tcp[16] = ((tcpCk shr 8) and 0xFF).toByte()
        tcp[17] = (tcpCk and 0xFF).toByte()

        val ip = ByteArray(IP_HEADER_LEN)
        ip[0] = 0x45 // v4, IHL=5
        ip[2] = ((totalLength shr 8) and 0xFF).toByte()
        ip[3] = (totalLength and 0xFF).toByte()
        ip[6] = 0x40.toByte() // DF
        ip[8] = 64 // TTL
        ip[9] = 6 // TCP
        src.copyInto(ip, 12)
        dst.copyInto(ip, 16)
        val ipCk = ipChecksum(ip)
        ip[10] = ((ipCk shr 8) and 0xFF).toByte()
        ip[11] = (ipCk and 0xFF).toByte()
        return ip + tcp
    }

    /** IPv4-литерал → 4 байта; `null`, если это не адрес. */
    fun ipv4ToBytes(ip: String): ByteArray? {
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

    /** Сумма 16-битных слов со схлопыванием переноса (без инверсии). */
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

    fun u16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun u32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun ipToString(b: ByteArray, off: Int): String =
        "${b[off].toInt() and 0xFF}.${b[off + 1].toInt() and 0xFF}." +
            "${b[off + 2].toInt() and 0xFF}.${b[off + 3].toInt() and 0xFF}"
}
