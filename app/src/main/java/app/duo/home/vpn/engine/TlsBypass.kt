package app.duo.home.vpn.engine

import java.io.ByteArrayOutputStream

/**
 * Чистая TLS-логика обхода ТСПУ: сборка/разбор ClientHello и план отправки по 5 стратегиям.
 * Ни одного сокета — только байты в памяти, поэтому всё покрыто unit-тестами.
 */
object TlsClientHello {

    data class SniInfo(
        /** Значение SNI (домен), как его написал клиент. */
        val sni: String,
        /** Смещение имени внутри всего record (включая 5-байтовый заголовок). */
        val sniOffset: Int,
        /** Длина имени в байтах. */
        val sniLen: Int,
        /** Конец первого TLS Record (5 + длина из заголовка). */
        val recordEnd: Int,
    )

    /** Собрать валидный ClientHello с SNI: handshake 0x16 → ClientHello 0x01, расширения server_name + supported_versions. */
    fun build(sni: String): ByteArray {
        val name = sni.toByteArray(Charsets.US_ASCII)

        // --- extension: server_name (0x0000) ---
        val hostNameEntry = ByteArrayOutputStream().apply {
            write(0) // name_type = host_name
            write((name.size shr 8) and 0xFF)
            write(name.size and 0xFF)
            write(name)
        }.toByteArray()
        val sniPayload = ByteArrayOutputStream().apply {
            val listLen = hostNameEntry.size
            write((listLen shr 8) and 0xFF)
            write(listLen and 0xFF)
            write(hostNameEntry)
        }.toByteArray()
        val sniExt = extension(type = 0x0000, payload = sniPayload)

        // --- extension: supported_versions (0x002b): TLS 1.3 и TLS 1.2 ---
        val supportedVersions = byteArrayOf(0x04, 0x03, 0x04, 0x03, 0x03) // len=4 → 0x0304, 0x0303
        val svExt = extension(type = 0x002B, payload = supportedVersions)

        val extensions = sniExt + svExt
        val body = ByteArrayOutputStream().apply {
            write(0x03); write(0x03) // client_version = TLS 1.2
            write(ByteArray(32) { i -> (i * 7 + 11).toByte() }) // random
            write(0) // session_id = пусто
            write(0); write(4) // cipher_suites: 2 штуки
            write(0x13); write(0x01) // TLS_AES_128_GCM_SHA256
            write(0x13); write(0x02) // TLS_AES_256_GCM_SHA384
            write(1); write(0) // compression: null
            write((extensions.size shr 8) and 0xFF)
            write(extensions.size and 0xFF)
            write(extensions)
        }.toByteArray()

        val handshake = ByteArrayOutputStream().apply {
            write(0x01) // ClientHello
            write((body.size shr 16) and 0xFF)
            write((body.size shr 8) and 0xFF)
            write(body.size and 0xFF)
            write(body)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            write(0x16) // handshake record
            write(0x03); write(0x01)
            write((handshake.size shr 8) and 0xFF)
            write(handshake.size and 0xFF)
            write(handshake)
        }.toByteArray()
    }

    /** Найти SNI в первом TLS Record; `null`, если это не ClientHello или SNI нет. */
    fun parseSni(record: ByteArray): SniInfo? {
        if (record.size < 9) return null
        if ((record[0].toInt() and 0xFF) != 0x16) return null
        val recordEnd = 5 + u16(record, 3)
        if (recordEnd > record.size || recordEnd < 9) return null
        if ((record[5].toInt() and 0xFF) != 0x01) return null // handshake type = ClientHello

        var pos = 9 // после type(1) + length(3)
        pos += 2 // client_version
        pos += 32 // random
        if (pos >= recordEnd) return null
        val sessionIdLen = record[pos].toInt() and 0xFF
        pos += 1 + sessionIdLen
        if (pos + 2 > recordEnd) return null
        val cipherLen = u16(record, pos)
        pos += 2 + cipherLen
        if (pos >= recordEnd) return null
        val compLen = record[pos].toInt() and 0xFF
        pos += 1 + compLen
        if (pos + 2 > recordEnd) return null
        val extensionsLen = u16(record, pos)
        pos += 2
        val extensionsEnd = minOf(pos + extensionsLen, recordEnd)

        while (pos + 4 <= extensionsEnd) {
            val type = u16(record, pos)
            val len = u16(record, pos + 2)
            pos += 4
            if (pos + len > extensionsEnd) return null
            if (type == 0x0000) {
                if (len < 5) return null
                val nameType = record[pos + 2].toInt() and 0xFF
                if (nameType == 0) {
                    val nameLen = u16(record, pos + 3)
                    if (5 + nameLen > len || nameLen <= 0) return null
                    val sniOffset = pos + 5
                    val sni = String(record, sniOffset, nameLen, Charsets.US_ASCII)
                    return SniInfo(sni, sniOffset, nameLen, recordEnd)
                }
            }
            pos += len
        }
        return null
    }

    /**
     * `TLS_RECORD_SPLIT`: разрезать один TLS Record на два валидных — заголовки пересчитываются,
     * payload режется посередине SNI. Конкатенация payload’ов обоих частей равна исходному payload.
     */
    fun splitRecord(record: ByteArray, sniOffset: Int, sniLen: Int): Pair<ByteArray, ByteArray> {
        val recordEnd = 5 + u16(record, 3)
        if (recordEnd > record.size || recordEnd < 7) return record to ByteArray(0)
        var mid = sniOffset + sniLen / 2
        if (mid < 6) mid = 6
        if (mid > recordEnd - 1) mid = recordEnd - 1
        if (mid <= 5 || mid >= recordEnd) return record to ByteArray(0)

        // Обе части оборачиваются в валидные TLS Record-заголовки [0x16, 0x03, 0x03, len BE]
        val first = record.copyOfRange(0, mid)
        val firstLen = mid - 5
        first[0] = 0x16
        first[1] = 0x03
        first[2] = 0x03
        first[3] = ((firstLen shr 8) and 0xFF).toByte()
        first[4] = (firstLen and 0xFF).toByte()

        val secondLen = recordEnd - mid
        val second = ByteArray(5 + secondLen)
        second[0] = 0x16
        second[1] = 0x03
        second[2] = 0x03
        second[3] = ((secondLen shr 8) and 0xFF).toByte()
        second[4] = (secondLen and 0xFF).toByte()
        record.copyInto(second, 5, mid, recordEnd)
        return first to second
    }

    private fun extension(type: Int, payload: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write((type shr 8) and 0xFF)
        write(type and 0xFF)
        write((payload.size shr 8) and 0xFF)
        write(payload.size and 0xFF)
        write(payload)
    }.toByteArray()

    fun u16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)
}

/** Один кусок, который нужно отправить в сокет: [bytes] (может быть пустым) и/или срочный байт [urgentByte]. */
data class WireChunk(
    val bytes: ByteArray,
    val urgentByte: Int? = null,
    val delayMs: Long = 0,
)

/** План отправки ClientHello по одной из [BypassStrategy] — чистые байты, без сокетов. */
object BypassStrategies {

    fun plan(strategy: BypassStrategy, flight: ByteArray): List<WireChunk> {
        if (flight.isEmpty()) return emptyList()
        return when (strategy) {
            BypassStrategy.TLS_RECORD_SPLIT,
            BypassStrategy.DOH_RECORD_SPLIT,
            -> {
                val info = TlsClientHello.parseSni(flight)
                if (info == null) {
                    listOf(WireChunk(flight))
                } else {
                    val (first, second) = TlsClientHello.splitRecord(flight, info.sniOffset, info.sniLen)
                    if (second.isEmpty()) listOf(WireChunk(first))
                    else listOf(WireChunk(first), WireChunk(second, delayMs = 25))
                }
            }

            BypassStrategy.TCP_MULTI_SPLIT -> {
                val n = flight.size
                if (n < 8) {
                    listOf(WireChunk(flight))
                } else {
                    val b1 = n / 4
                    val b2 = n / 2
                    val b3 = (n * 3) / 4
                    listOf(
                        WireChunk(flight.copyOfRange(0, b1)),
                        WireChunk(flight.copyOfRange(b1, b2), delayMs = 15),
                        WireChunk(flight.copyOfRange(b2, b3), delayMs = 15),
                        WireChunk(flight.copyOfRange(b3, n), delayMs = 15),
                    )
                }
            }

            BypassStrategy.OOB_URGENT_DESYNC -> listOf(
                WireChunk(ByteArray(0), urgentByte = flight[0].toInt() and 0xFF),
                WireChunk(flight),
            )

            BypassStrategy.CHUNKED_8B -> {
                val chunks = ArrayList<WireChunk>()
                var pos = 0
                var index = 0
                while (pos < flight.size) {
                    val end = minOf(pos + 8, flight.size)
                    chunks += WireChunk(flight.copyOfRange(pos, end), delayMs = if (index == 0) 0 else 8)
                    pos = end
                    index++
                }
                chunks
            }
        }
    }
}
