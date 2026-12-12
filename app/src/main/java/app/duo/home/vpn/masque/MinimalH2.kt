package app.duo.home.vpn.masque

import app.duo.home.vpn.VpnRuntime
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Минимальный HTTP/2-клиент ровно под MASQUE CONNECT-IP Cloudflare (H2/TCP).
 *
 * Протокол (снято с рабочих референсов — usque, connect-ip-go client_h2.go,
 * WarpClient research notes, фикстейчер usque-app):
 *  - префикс `PRI * HTTP/2.0...` + SETTINGS; сервер НЕ рекламирует Extended
 *    CONNECT — используется классический RFC 9113 §8.5 CONNECT;
 *  - запрос: `:method CONNECT`, `:authority cloudflareaccess.com:443`,
 *    заголовки `user-agent: ""`, `cf-connect-proto: cf-connect-ip`,
 *    `pq-enabled: false`;
 *  - тело — RFC 9297 DATAGRAM-капсулы (тип 0x00) с сырыми IP-пакетами,
 *    БЕЗ context ID (в отличие от H3);
 *  - keepalive: PING каждые ~60 с (по таймауту чтения); двойной простой без
 *    кадров = соединение мертво → исключение → реконнект.
 *
 * HPACK: кодировщик — literal-without-indexing без Huffman (сервер обязан
 * принять); декодер — полный (static + dynamic таблицы + Huffman по RFC 7541).
 */
internal class MinimalH2(
    private val inp: InputStream,
    private val out: OutputStream,
    private val onPacket: (ByteArray) -> Unit,
) {
    companion object {
        private val PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(Charsets.US_ASCII)

        const val FRAME_DATA = 0x0
        const val FRAME_HEADERS = 0x1
        const val FRAME_RST_STREAM = 0x3
        const val FRAME_SETTINGS = 0x4
        const val FRAME_PING = 0x6
        const val FRAME_GOAWAY = 0x7
        const val FRAME_WINDOW_UPDATE = 0x8
        const val FRAME_CONTINUATION = 0x9

        const val FLAG_END_STREAM = 0x1
        const val FLAG_ACK = 0x1
        const val FLAG_END_HEADERS = 0x4
        const val FLAG_PADDED = 0x8
        const val FLAG_PRIORITY = 0x20

        private const val MAX_FRAME_PAYLOAD = 1 shl 16
        private const val DYN_TABLE_MAX = 4096
        private val SECURE_RANDOM = SecureRandom()
    }

    /** Мьютекс записи + условие роста окон (Any.wait/notify в Kotlin недоступны). */
    private val writeLock = ReentrantLock()
    private val writeCond = writeLock.newCondition()

    /** Окна отправки: соединение и поток CONNECT (стартовые 65535 по умолчанию). */
    private var connSendWindow = 65535L
    private var streamSendWindow = 65535L

    /** Последний SETTINGS_INITIAL_WINDOW_SIZE сервера (для Δ-коррекции потока). */
    private var localInitialWindowSize = 65535L

    /** SETTINGS_MAX_FRAME_SIZE сервера (принимаем только валидный диапазон RFC). */
    private var maxFrameSize = 16384

    /** Снимок окон — для логов и диагностики обрывов. */
    internal fun windowState(): String =
        "conn=$connSendWindow, stream=$streamSendWindow, init=$localInitialWindowSize, maxFrame=$maxFrameSize"

    private var lastActivityMs = System.currentTimeMillis()
    private var idleTimeouts = 0

    // ------------------------------------------------------------- кадры

    private class Frame(val type: Int, val flags: Int, val stream: Int, val payload: ByteArray)

    private fun readExact(buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = inp.read(buf, off, buf.size - off)
            if (n < 0) throw IOException("H2: EOF")
            off += n
        }
    }

    private fun readFrame(): Frame {
        val h = ByteArray(9)
        readExact(h)
        val len = ((h[0].toInt() and 0xFF) shl 16) or
            ((h[1].toInt() and 0xFF) shl 8) or (h[2].toInt() and 0xFF)
        if (len > MAX_FRAME_PAYLOAD) throw IOException("H2: кадр слишком большой: $len")
        val payload = if (len > 0) ByteArray(len).also { readExact(it) } else ByteArray(0)
        val type = h[3].toInt() and 0xFF
        val flags = h[4].toInt() and 0xFF
        val stream = ((h[5].toInt() and 0x7F) shl 24) or
            ((h[6].toInt() and 0xFF) shl 16) or
            ((h[7].toInt() and 0xFF) shl 8) or (h[8].toInt() and 0xFF)
        // Диагностика обрывов: все кадры, кроме DATA (шумный). Входящий
        // WINDOW_UPDATE — редкий (раз в ~64 КБ), показывает, растит ли окно сервер.
        if (type != FRAME_DATA) {
            VpnRuntime.log("H2 ← ${frameName(type)} stream=$stream len=${payload.size}")
        }
        lastActivityMs = System.currentTimeMillis()
        idleTimeouts = 0
        return Frame(type, flags, stream, payload)
    }

    private fun frameName(type: Int): String = when (type) {
        FRAME_HEADERS -> "HEADERS"
        0x2 -> "PRIORITY"
        FRAME_RST_STREAM -> "RST_STREAM"
        FRAME_SETTINGS -> "SETTINGS"
        0x5 -> "PUSH_PROMISE"
        FRAME_PING -> "PING"
        FRAME_GOAWAY -> "GOAWAY"
        FRAME_WINDOW_UPDATE -> "WINDOW_UPDATE"
        FRAME_CONTINUATION -> "CONTINUATION"
        else -> "TYPE_$type"
    }

    private fun writeFrame(type: Int, flags: Int, stream: Int, payload: ByteArray) {
        writeLock.lock()
        try {
            val h = ByteArray(9)
            h[0] = ((payload.size shr 16) and 0xFF).toByte()
            h[1] = ((payload.size shr 8) and 0xFF).toByte()
            h[2] = (payload.size and 0xFF).toByte()
            h[3] = type.toByte()
            h[4] = flags.toByte()
            h[5] = ((stream shr 24) and 0x7F).toByte()
            h[6] = ((stream shr 16) and 0xFF).toByte()
            h[7] = ((stream shr 8) and 0xFF).toByte()
            h[8] = (stream and 0xFF).toByte()
            out.write(h)
            if (payload.isNotEmpty()) out.write(payload)
            out.flush()
            // Исходящие control-кадры (кроме DATA и WINDOW_UPDATE — он шумный
            // в ответ на каждый входящий DATA): видно, что мы шлём серверу.
            if (type != FRAME_DATA && type != FRAME_WINDOW_UPDATE) {
                VpnRuntime.log("H2 → ${frameName(type)} stream=$stream len=${payload.size}")
            }
        } finally {
            writeLock.unlock()
        }
    }

    // ------------------------------------------------------------- HPACK

    /** Индекс 0 не используется; 1..61 — статическая таблица RFC 7541. */
    private val staticTable: Array<Pair<String, String>> = arrayOf(
        "" to "",
        ":authority" to "",
        ":method" to "GET",
        ":method" to "POST",
        ":path" to "/",
        ":path" to "/index.html",
        ":scheme" to "http",
        ":scheme" to "https",
        ":status" to "200",
        ":status" to "204",
        ":status" to "206",
        ":status" to "304",
        ":status" to "400",
        ":status" to "404",
        ":status" to "500",
        "accept-charset" to "",
        "accept-encoding" to "gzip, deflate",
        "accept-language" to "",
        "accept-ranges" to "",
        "accept" to "",
        "access-control-allow-origin" to "",
        "age" to "",
        "allow" to "",
        "authorization" to "",
        "cache-control" to "",
        "content-disposition" to "",
        "content-encoding" to "",
        "content-language" to "",
        "content-length" to "",
        "content-location" to "",
        "content-range" to "",
        "content-type" to "",
        "cookie" to "",
        "date" to "",
        "etag" to "",
        "expect" to "",
        "expires" to "",
        "from" to "",
        "host" to "",
        "if-match" to "",
        "if-modified-since" to "",
        "if-none-match" to "",
        "if-range" to "",
        "if-unmodified-since" to "",
        "last-modified" to "",
        "link" to "",
        "location" to "",
        "max-forwards" to "",
        "proxy-authenticate" to "",
        "proxy-authorization" to "",
        "range" to "",
        "referer" to "",
        "refresh" to "",
        "retry-after" to "",
        "server" to "",
        "set-cookie" to "",
        "strict-transport-security" to "",
        "transfer-encoding" to "",
        "user-agent" to "",
        "vary" to "",
        "via" to "",
        "www-authenticate" to "",
    )

    /** Динамическая таблица: [0] — самая свежая запись (индекс 62). */
    private val dynTable = ArrayList<Pair<String, String>>()
    private var dynSize = 0
    private var dynMax = DYN_TABLE_MAX

    /** Кодирование заголовков: literal-without-indexing, без Huffman. */
    fun encodeHeaders(headers: List<Pair<String, String>>): ByteArray {
        val o = ByteArrayOutputStream()
        for ((name, value) in headers) {
            o.write(0x00) // Literal Without Indexing — новое имя
            writeHpackString(o, name)
            writeHpackString(o, value)
        }
        return o.toByteArray()
    }

    private fun writeHpackString(o: ByteArrayOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        writeHpackInt(o, b.size, 7) // старший бит 0 — без Huffman
        o.write(b)
    }

    private fun writeHpackInt(o: ByteArrayOutputStream, value: Int, prefixBits: Int) {
        val max = (1 shl prefixBits) - 1
        var v = value
        if (v < max) {
            o.write(v)
            return
        }
        o.write(max)
        v -= max
        while (v >= 128) {
            o.write((v and 0x7F) or 0x80)
            v = v shr 7
        }
        o.write(v)
    }

    /** Декодер HPACK: static + dynamic таблицы, Huffman, table size update. */
    fun decodeHeaders(b: ByteArray, from: Int, to: Int): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        var i = from
        while (i < to) {
            val f = b[i].toInt() and 0xFF
            when {
                f and 0x80 != 0 -> { // Indexed Header Field
                    val idx = f and 0x7F
                    if (idx == 0) throw IOException("HPACK: индекс 0")
                    result += entryAt(idx)
                    i++
                }
                f and 0x40 != 0 -> { // Literal with Incremental Indexing
                    var pos = i + 1
                    val (name, p1) = nameAt(b, pos, f and 0x3F)
                    pos = p1
                    val (value, p2) = readHpackString(b, pos)
                    pos = p2
                    dynAdd(name, value)
                    result += name to value
                    i = pos
                }
                f and 0x20 != 0 -> { // Dynamic Table Size Update
                    val (size, p) = readHpackInt(b, i + 1, 5)
                    if (size > DYN_TABLE_MAX) throw IOException("HPACK: table size $size")
                    dynMax = size
                    dynEvict()
                    i = p
                }
                else -> { // Literal Without / Never Indexed
                    var pos = i + 1
                    val (name, p1) = nameAt(b, pos, f and 0x0F)
                    pos = p1
                    val (value, p2) = readHpackString(b, pos)
                    pos = p2
                    result += name to value
                    i = pos
                }
            }
        }
        return result
    }

    private fun entryAt(idx: Int): Pair<String, String> {
        if (idx in 1 until staticTable.size) return staticTable[idx]
        val d = idx - staticTable.size
        if (d < 1 || d > dynTable.size) throw IOException("HPACK: bad index $idx")
        return dynTable[d - 1]
    }

    private fun nameAt(b: ByteArray, pos: Int, idx: Int): Pair<String, Int> {
        if (idx == 0) return readHpackString(b, pos)
        return entryAt(idx).first to pos
    }

    private fun dynAdd(name: String, value: String) {
        dynTable.add(0, name to value)
        dynSize += name.length + value.length + 32
        dynEvict()
    }

    private fun dynEvict() {
        while (dynSize > dynMax && dynTable.isNotEmpty()) {
            val last = dynTable.removeAt(dynTable.size - 1)
            dynSize -= last.first.length + last.second.length + 32
        }
    }

    private fun readHpackInt(b: ByteArray, pos: Int, prefixBits: Int): Pair<Int, Int> {
        val max = (1 shl prefixBits) - 1
        var i = pos
        var value = (b[i].toInt() and 0xFF) and max
        i++
        if (value < max) return value to i
        var shift = 0
        while (true) {
            if (i >= b.size) throw IOException("HPACK: обрыв integer")
            val x = b[i].toInt() and 0xFF
            i++
            value += (x and 0x7F) shl shift
            if (x and 0x80 == 0) break
            shift += 7
            if (shift > 28) throw IOException("HPACK: integer too big")
        }
        return value to i
    }

    private fun readHpackString(b: ByteArray, pos: Int): Pair<String, Int> {
        val first = b[pos].toInt() and 0xFF
        val (len, p) = readHpackInt(b, pos, 7)
        if (p + len > b.size) throw IOException("HPACK: обрыв string")
        val raw = b.copyOfRange(p, p + len)
        val text = if (first and 0x80 != 0) Huffman.decode(raw) else String(raw, Charsets.UTF_8)
        return text to p + len
    }

    // ------------------------------------------------------------- Huffman

    private object Huffman {
        private class Node {
            var zero: Node? = null
            var one: Node? = null
            var sym = -1
        }

        private val root: Node = run {
            val r = Node()
            for (s in 0..255) {
                val code = HuffmanTable.codes[s]
                val len = HuffmanTable.lens[s]
                var node = r
                for (bit in len - 1 downTo 1) {
                    val b = (code shr bit) and 1
                    node = if (b == 1) {
                        node.one ?: Node().also { node.one = it }
                    } else {
                        node.zero ?: Node().also { node.zero = it }
                    }
                }
                val last = (code and 1)
                val leaf = Node().also { it.sym = s }
                if (last == 1) node.one = leaf else node.zero = leaf
            }
            r
        }

        /** Декодер RFC 7541 §5.2: префиксный код; хвост — паддинг из единиц, ≤7 бит. */
        fun decode(data: ByteArray): String {
            val out = ByteArrayOutputStream(data.size * 2 + 8)
            var node = root
            var depth = 0 // бит с последнего полного символа
            var bi = 0
            while (bi < data.size) {
                val cur = data[bi].toInt() and 0xFF
                var bit = 7
                while (bit >= 0) {
                    val b = (cur shr bit) and 1
                    val next = if (b == 1) node.one else node.zero
                    if (next == null) {
                        // Ни один символ не имеет такого префикса — зона EOS-паддинга
                        validatePadding(data, bi, bit, depth)
                        return out.toByteArray().toString(Charsets.UTF_8)
                    }
                    node = next
                    depth++
                    if (node.sym >= 0) {
                        out.write(node.sym)
                        node = root
                        depth = 0
                    }
                    bit--
                }
                bi++
            }
            if (node !== root && depth > 7) throw IOException("HPACK: паддинг >7 бит")
            return out.toByteArray().toString(Charsets.UTF_8)
        }

        /**
         * Хвост с (bi, bit) — паддинг: все биты единицы, суммарно (с [depth]) не больше 7.
         * Любая ноль-бит или лишний байт = битый HPACK.
         */
        private fun validatePadding(data: ByteArray, bi: Int, bit: Int, depth: Int) {
            val cur = data[bi].toInt() and 0xFF
            if (((cur shr bit) and 1) != 1) throw IOException("HPACK: паддинг не единицы")
            for (i in bit - 1 downTo 0) {
                if (((cur shr i) and 1) == 0) throw IOException("HPACK: паддинг не единицы")
            }
            var pad = depth + bit + 1
            for (j in bi + 1 until data.size) {
                if (data[j].toInt() != 0xFF) throw IOException("HPACK: паддинг не единицы")
                pad += 8
            }
            if (pad > 7) throw IOException("HPACK: паддинг >7 бит")
        }
    }

    // ------------------------------------------------------------- капсулы

    /** Разбор RFC 9297 DATAGRAM-капсул (тип 0x00 = сырой IP-пакет). */
    internal class CapsuleParser {
        private var buf = ByteArray(8192)
        private var len = 0

        /** Скормить кусок DATA-кадра; вернуть собранные IP-пакеты. */
        fun feed(data: ByteArray, off: Int, n: Int): List<ByteArray> {
            ensure(len + n)
            System.arraycopy(data, off, buf, len, n)
            len += n
            val packets = ArrayList<ByteArray>()
            var pos = 0
            while (true) {
                val t = readVarint(pos) ?: break
                val ln = readVarint(t.second) ?: break
                if (ln.second + ln.first > len) break
                if (t.first == 0L) {
                    packets.add(buf.copyOfRange(ln.second, (ln.second + ln.first).toInt()))
                }
                pos = (ln.second + ln.first).toInt()
            }
            if (pos > 0) {
                System.arraycopy(buf, pos, buf, 0, len - pos)
                len -= pos
            }
            return packets
        }

        /** QUIC-varint: старшие 2 бита — длина. null = данных не хватает. */
        private fun readVarint(pos: Int): Pair<Long, Int>? {
            if (pos >= len) return null
            val first = buf[pos].toInt() and 0xFF
            val size = 1 shl (first shr 6)
            if (pos + size > len) return null
            var v = (first and 0x3F).toLong()
            for (i in 1 until size) {
                v = (v shl 8) or (buf[pos + i].toLong() and 0xFF)
            }
            return v to (pos + size)
        }

        private fun ensure(extra: Int) {
            if (len + extra <= buf.size) return
            var cap = buf.size
            while (cap < len + extra) cap *= 2
            if (cap > 1 shl 20) throw IOException("H2: капсула слишком большая")
            buf = buf.copyOf(cap)
        }
    }

    /** Кодирование исходящей DATAGRAM-капсулы: тип 0x00 + varint длины + пакет. */
    fun encodeCapsule(packet: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(packet.size + 8)
        o.write(0x00)
        writeVarint(o, packet.size.toLong())
        o.write(packet)
        return o.toByteArray()
    }

    private fun writeVarint(o: ByteArrayOutputStream, v: Long) {
        when {
            v < 1L shl 6 -> o.write(v.toInt())
            v < 1L shl 14 -> {
                o.write(((v shr 8) or 0x40L).toInt())
                o.write((v and 0xFFL).toInt())
            }
            v < 1L shl 30 -> {
                o.write(((v shr 24) or 0x80L).toInt())
                o.write(((v shr 16) and 0xFFL).toInt())
                o.write(((v shr 8) and 0xFFL).toInt())
                o.write((v and 0xFFL).toInt())
            }
            else -> throw IOException("H2: varint too big")
        }
    }

    // ------------------------------------------------------------- жизненный цикл

    private val capsuleParser = CapsuleParser()

    /** Префикс + SETTINGS, дождаться SETTINGS сервера (и ACKнуть его). */
    fun transportHandshake() {
        out.write(PREFACE)
        out.flush()
        writeFrame(FRAME_SETTINGS, 0, 0, ByteArray(0))
        while (true) {
            val f = readFrame()
            when (f.type) {
                FRAME_SETTINGS -> {
                    if (f.flags and FLAG_ACK == 0) {
                        handleSettings(f.payload)
                        writeFrame(FRAME_SETTINGS, FLAG_ACK, 0, ByteArray(0))
                        return
                    }
                }
                FRAME_PING -> replyPing(f)
                FRAME_WINDOW_UPDATE -> applyWindowUpdate(f)
                FRAME_GOAWAY -> throw IOException("H2: GOAWAY при рукопожатии")
                else -> Unit
            }
        }
    }

    /** Extended-less CONNECT: HEADERS на потоке 1, ждать 200. */
    fun sendConnect() {
        val block = encodeHeaders(
            listOf(
                ":method" to "CONNECT",
                ":authority" to "cloudflareaccess.com:443",
                "user-agent" to "",
                "cf-connect-proto" to "cf-connect-ip",
                "pq-enabled" to "false",
            ),
        )
        writeFrame(FRAME_HEADERS, FLAG_END_HEADERS, 1, block)
    }

    /** Чтение до ответных HEADERS потока 1 (с CONTINUATION), проверка :status. */
    fun awaitConnectResponse() {
        var hpackBuf = ByteArray(0)
        var expectContinuation = false
        while (true) {
            val f = readFrame()
            when {
                f.type == FRAME_SETTINGS && f.flags and FLAG_ACK == 0 ->
                    writeFrame(FRAME_SETTINGS, FLAG_ACK, 0, ByteArray(0))
                f.type == FRAME_PING -> replyPing(f)
                f.type == FRAME_WINDOW_UPDATE -> applyWindowUpdate(f)
                f.type == FRAME_RST_STREAM ->
                    throw IOException("H2: RST_STREAM ${f.payload.take(4).joinToString()}")
                f.type == FRAME_GOAWAY -> throw IOException("H2: GOAWAY")
                f.type == FRAME_HEADERS && f.stream == 1 -> {
                    hpackBuf = parseHeaderBlock(f) + hpackBuf
                    if (f.flags and FLAG_END_HEADERS != 0) {
                        val headers = decodeHeaders(hpackBuf, 0, hpackBuf.size)
                        val status = headers.firstOrNull { it.first == ":status" }?.second
                            ?: throw IOException("H2: нет :status")
                        if (status != "200") throw IOException("H2: CONNECT → $status")
                        return
                    }
                    expectContinuation = true
                }
                f.type == FRAME_CONTINUATION && expectContinuation -> {
                    hpackBuf += f.payload
                    if (f.flags and FLAG_END_HEADERS != 0) {
                        val headers = decodeHeaders(hpackBuf, 0, hpackBuf.size)
                        val status = headers.firstOrNull { it.first == ":status" }?.second
                            ?: throw IOException("H2: нет :status")
                        if (status != "200") throw IOException("H2: CONNECT → $status")
                        return
                    }
                }
                else -> Unit
            }
        }
    }

    /** Убрать PRIORITY/PADDED из блока заголовков, оставить HPACK-байты. */
    private fun parseHeaderBlock(f: Frame): ByteArray {
        var off = 0
        var pad = 0
        if (f.flags and FLAG_PADDED != 0) {
            pad = f.payload[0].toInt() and 0xFF
            off = 1
        }
        if (f.flags and FLAG_PRIORITY != 0) off += 5
        val end = f.payload.size - pad
        if (off > end) throw IOException("H2: битый блок заголовков")
        return f.payload.copyOfRange(off, end)
    }

    /**
     * Основной цикл чтения до обрыва. [onTick] вызывается по таймауту чтения
     * (keepalive-PING); два таймаута подряд без кадров = мёртвое соединение.
     */
    fun runLoop(onTick: () -> Unit) {
        while (true) {
            try {
                val f = readFrame()
                when (f.type) {
                    FRAME_DATA -> if (f.stream == 1) handleData(f)
                    FRAME_HEADERS -> {
                        // возможные трейлеры — игнорируем (после 200 контента нет)
                    }
                    FRAME_SETTINGS -> if (f.flags and FLAG_ACK == 0) {
                        handleSettings(f.payload)
                        writeFrame(FRAME_SETTINGS, FLAG_ACK, 0, ByteArray(0))
                    }
                    FRAME_PING -> replyPing(f)
                    FRAME_WINDOW_UPDATE -> applyWindowUpdate(f)
                    FRAME_RST_STREAM -> throw IOException("H2: RST_STREAM")
                    FRAME_GOAWAY -> throw IOException("H2: GOAWAY")
                    else -> Unit // неизвестные кадры игнорируем (RFC 9113)
                }
            } catch (e: java.net.SocketTimeoutException) {
                idleTimeouts++
                if (idleTimeouts >= 2) throw IOException("H2: простой >${idleTimeouts * 60} с")
                onTick()
                sendPing()
            }
        }
    }

    private fun handleData(f: Frame) {
        var off = 0
        var pad = 0
        if (f.flags and FLAG_PADDED != 0) {
            pad = f.payload[0].toInt() and 0xFF
            off = 1
        }
        val end = f.payload.size - pad
        if (off > end) throw IOException("H2: битый DATA")
        val consumed = end - off
        if (consumed > 0) {
            for (pkt in capsuleParser.feed(f.payload, off, consumed)) {
                onPacket(pkt)
            }
            // возвращаем окно соединения и потока
            writeFrame(
                FRAME_WINDOW_UPDATE, 0, 1,
                byteArrayOf(((consumed shr 24) and 0x7F).toByte(), ((consumed shr 16) and 0xFF).toByte(),
                    ((consumed shr 8) and 0xFF).toByte(), (consumed and 0xFF).toByte()),
            )
            writeFrame(
                FRAME_WINDOW_UPDATE, 0, 0,
                byteArrayOf(((consumed shr 24) and 0x7F).toByte(), ((consumed shr 16) and 0xFF).toByte(),
                    ((consumed shr 8) and 0xFF).toByte(), (consumed and 0xFF).toByte()),
            )
        }
    }

    /** Разбор SETTINGS сервера (RFC 9113 §6.5): INITIAL_WINDOW_SIZE корректирует
     *  потоковое окно отправки на Δ (§6.5.2), MAX_FRAME_SIZE — предел кадра. */
    private fun handleSettings(payload: ByteArray) {
        var i = 0
        writeLock.lock()
        try {
            while (i + 4 <= payload.size) {
                val id = ((payload[i].toInt() and 0xFF) shl 8) or (payload[i + 1].toInt() and 0xFF)
                val len = ((payload[i + 2].toInt() and 0xFF) shl 8) or (payload[i + 3].toInt() and 0xFF)
                i += 4
                if (i + len > payload.size) break
                var value = 0L
                for (j in 0 until len) value = (value shl 8) or (payload[i + j].toLong() and 0xFF)
                when (id) {
                    0x4 -> { // SETTINGS_INITIAL_WINDOW_SIZE
                        val newInitial = value.coerceIn(0L, Int.MAX_VALUE.toLong())
                        streamSendWindow += newInitial - localInitialWindowSize
                        localInitialWindowSize = newInitial
                        writeCond.signalAll()
                    }
                    0x5 -> { // SETTINGS_MAX_FRAME_SIZE — не валидируем: Cloudflare шлёт
                        // нестандартные значения, а наш кадр (капсула ≈1.3 КБ) и так
                        // меньше любого допустимого лимита (≥16 КБ по RFC)
                        if (value in 16384..16777215) maxFrameSize = value.toInt()
                    }
                    else -> Unit // остальные — не влияют на нашу отправку
                }
                i += len
            }
        } finally {
            writeLock.unlock()
        }
    }

    /** Отправка IP-пакета в туннель (DATA-кадр с капсулой) с учётом окон. */
    fun sendDataPacket(packet: ByteArray) {
        val capsule = encodeCapsule(packet)
        val deadline = System.currentTimeMillis() + 5_000
        writeLock.lock()
        try {
            while (connSendWindow < capsule.size || streamSendWindow < capsule.size) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) {
                    throw IOException("H2: окно не растёт (${windowState()}, cap=${capsule.size})")
                }
                writeCond.await(left, TimeUnit.MILLISECONDS)
            }
            connSendWindow -= capsule.size
            streamSendWindow -= capsule.size
        } finally {
            writeLock.unlock()
        }
        writeFrame(FRAME_DATA, 0, 1, capsule)
    }

    fun sendPing() {
        val payload = ByteArray(8).also { SECURE_RANDOM.nextBytes(it) }
        writeFrame(FRAME_PING, 0, 0, payload)
    }

    private fun replyPing(f: Frame) {
        if (f.flags and FLAG_ACK == 0) {
            writeFrame(FRAME_PING, FLAG_ACK, 0, f.payload)
        }
    }

    private fun applyWindowUpdate(f: Frame) {
        if (f.payload.size != 4) return
        val inc = (((f.payload[0].toInt() and 0x7F) shl 24) or
            ((f.payload[1].toInt() and 0xFF) shl 16) or
            ((f.payload[2].toInt() and 0xFF) shl 8) or
            (f.payload[3].toInt() and 0xFF)).toLong()
        if (inc <= 0) throw IOException("H2: window update <= 0")
        writeLock.lock()
        try {
            if (f.stream == 0) connSendWindow += inc else if (f.stream == 1) streamSendWindow += inc
            writeCond.signalAll()
        } finally {
            writeLock.unlock()
        }
    }

    /** Хвостовая очистка: закрыть поток (RST) и соединение (GOAWAY) — best effort. */
    fun close() {
        runCatching { writeFrame(FRAME_GOAWAY, 0, 0, ByteArray(8)) }
        runCatching { writeFrame(FRAME_RST_STREAM, 0, 1, byteArrayOf(0, 0, 0, 0)) }
    }
}
