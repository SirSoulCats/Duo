package app.duo.home.vpn

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Blockcheck-страж (методика zapret/blockcheck): пинг НЕ диагностирует ТСПУ — соединение
 * может отвечать на хэндшейке и умирать после ~16–33 КБ. Поэтому проверяем скачивание
 * >40 КБ через реальный путь пользователя: 127.0.0.1:10808 → SOCKS5 → нативный движок
 * применяет активную стратегию desync → TLS → GET / → чтение тела.
 *
 * Две пробы на цель, засчитывается худший вердикт (rank: 0 = OK … 11 = движок не запущен).
 * Запускается сервисом-стражом каждые ~5 мин, кнопкой в UI и из [VpnDiagnostics].
 */
data class BlockcheckResult(
    val label: String,
    val emoji: String,
    val verdict: String,
    val rank: Int,
    val detail: String = "",
) {
    val ok: Boolean get() = rank == 0
}

object VpnBlockcheck {

    private const val ENGINE_HOST = "127.0.0.1"
    private const val ENGINE_PORT = 10808
    private const val NEED = 40 * 1024 // порог «прошло больше порога заморозки ТСПУ»
    private const val LOOPBACK_TIMEOUT = 1_000
    private const val SOCKS_TIMEOUT = 2_500
    private const val TLS_TIMEOUT = 4_000
    private const val BODY_TIMEOUT = 6_000
    private const val OVERALL_TIMEOUT_MS = 60_000L

    private class Target(val label: String, val emoji: String, val host: String)

    private val TARGETS = listOf(
        Target("YouTube", "🎬", "www.youtube.com"),
        Target("Discord", "🎮", "discord.com"),
        Target("Instagram", "📸", "www.instagram.com"),
        Target("Telegram", "✈️", "telegram.org"),
    )

    /** Результат одной пробы. internal — юнит-тесты гоняют readBody по байтам в памяти. */
    internal data class Outcome(val rank: Int, val verdict: String, val detail: String = "")

    /** Полный прогон: параллельно по целям, внутри — две пробы, худший вердикт. */
    suspend fun run(): List<BlockcheckResult> = withContext(Dispatchers.IO) {
        if (!DuoVpnService.isRunning) {
            return@withContext TARGETS.map {
                BlockcheckResult(it.label, it.emoji, "движок не запущен", 11)
            }
        }
        withTimeoutOrNull(OVERALL_TIMEOUT_MS) {
            coroutineScope {
                TARGETS.map { t ->
                    async {
                        val a = probeOnce(t.host)
                        val b = probeOnce(t.host)
                        val worst = if (a.rank >= b.rank) a else b
                        BlockcheckResult(t.label, t.emoji, worst.verdict, worst.rank, worst.detail)
                    }
                }.awaitAll()
            }
        } ?: TARGETS.map { BlockcheckResult(it.label, it.emoji, "таймаут проверки", 11) }
    }

    /** Прогон и вердикты в журнал сервиса (видны в логе на экране VPN). */
    suspend fun runAndLog() {
        run().forEach {
            val extra = if (it.detail.isNotEmpty()) " · ${it.detail}" else ""
            VpnRuntime.log("blockcheck: ${it.label} → ${it.verdict}$extra")
        }
    }

    // ------------------------------------------------------------ одна проба

    private fun probeOnce(host: String): Outcome = runCatching { doProbe(host) }
        .getOrElse { mapException(it) }

    private fun doProbe(host: String): Outcome {
        val plain = Socket()
        try {
            plain.tcpNoDelay = true
            try {
                plain.connect(InetSocketAddress(ENGINE_HOST, ENGINE_PORT), LOOPBACK_TIMEOUT)
            } catch (e: ConnectException) {
                return Outcome(9, "движок не отвечает", e.message ?: "refused")
            } catch (e: SocketTimeoutException) {
                return Outcome(9, "движок не отвечает", "timeout")
            }
            plain.soTimeout = SOCKS_TIMEOUT
            val out = plain.getOutputStream()
            val inp = plain.getInputStream()

            // RFC 1928: приветствие
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val greet = readFully(inp, 2)
                ?: return Outcome(9, "движок молчит", "нет ответа на приветствие")
            if (greet[0].toInt() != 5 || greet[1].toInt() != 0) {
                return Outcome(9, "движок молчит", "bad greeting")
            }

            // CONNECT domain:443
            val hb = host.toByteArray(Charsets.US_ASCII)
            val req = byteArrayOf(0x05, 0x01, 0x00, 0x03, hb.size.toByte()) +
                hb +
                byteArrayOf(((443 shr 8) and 0xFF).toByte(), (443 and 0xFF).toByte())
            out.write(req)
            out.flush()
            val hdr = readFully(inp, 4)
                ?: return Outcome(7, "connect завис", "нет ответа на CONNECT")
            if (hdr[0].toInt() != 5) return Outcome(9, "движок молчит", "bad rep version")
            when (val code = hdr[1].toInt() and 0xFF) {
                0 -> Unit
                4 -> return Outcome(1, "DNS/хост недоступен")
                5 -> return Outcome(2, "отказ соединения (RST)")
                3 -> return Outcome(3, "сеть недоступна")
                else -> return Outcome(2, "CONNECT refused ($code)")
            }
            // Дочитать addr+port ответа — иначе SSL увидит мусор в потоке
            val rest = when (hdr[3].toInt() and 0xFF) {
                1 -> 6
                4 -> 18
                3 -> {
                    val dl = readFully(inp, 1) ?: return Outcome(7, "connect завис", "обрыв ответа")
                    (dl[0].toInt() and 0xFF) + 2
                }
                else -> return Outcome(9, "движок молчит", "bad atyp")
            }
            readFully(inp, rest) ?: return Outcome(7, "connect завис", "обрыв ответа CONNECT")

            // TLS поверх установленного соединения: ClientHello — первый полёт, движок применит desync
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(plain, host, 443, true) as SSLSocket
            try {
                ssl.soTimeout = TLS_TIMEOUT
                val tlsStart = System.currentTimeMillis()
                try {
                    ssl.startHandshake()
                } catch (e: SSLException) {
                    return Outcome(4, "обрыв TLS (RST DPI)", e.javaClass.simpleName)
                } catch (e: SocketTimeoutException) {
                    // Время различает причину: ~4000 мс — записи ClientHello прошли,
                    // ждём ответ сервера; ~2500 мс — сама запись не прошла
                    // (soTimeout клиента), т.е. в mtcp не ушло ни байта.
                    return Outcome(5, "таймаут TLS ${System.currentTimeMillis() - tlsStart}мс")
                }
                val sout = ssl.getOutputStream()
                val sin = ssl.getInputStream()
                val get = (
                    "GET / HTTP/1.1\r\n" +
                        "Host: $host\r\n" +
                        "User-Agent: Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36\r\n" +
                        "Accept: */*\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
                sout.write(get)
                sout.flush()
                ssl.soTimeout = BODY_TIMEOUT
                return readBody(sin)
            } finally {
                runCatching { ssl.close() }
            }
        } finally {
            runCatching { plain.close() }
        }
    }

    /**
     * Чтение HTTP-ответа. Заголовки: терминатор принимается любой корректный
     * (\r\n\r\n, \n\n, смешанный) — раньше state-machine требовала только CRLF
     * и вешала «заголовки > 8 КБ» на LF-only ответах. Тело: chunked разбирается
     * по размерам чанков, Content-Length — ровно столько, без CL — до [NEED].
     * Полный ответ меньше [NEED] засчитывается (страница маленькая — не блокировка).
     */
    internal fun readBody(inp: InputStream): Outcome {
        // ------------------------------------------------------------ заголовки
        val head = ByteArrayOutputStream()
        var lineLen = 0
        var terminated = false
        while (!terminated) {
            val b = try {
                inp.read()
            } catch (e: SocketTimeoutException) {
                return Outcome(5, "таймаут ответа", "нет заголовков")
            }
            if (b < 0) return Outcome(6, "обрыв до заголовков", hexPreview(head.toByteArray()))
            if (head.size() >= 8192) {
                return Outcome(6, "заголовки > 8 КБ", "байты: " + hexPreview(head.toByteArray()))
            }
            head.write(b)
            when (b) {
                '\n'.code -> {
                    if (lineLen == 0) terminated = true // пустая строка = конец заголовков
                    lineLen = 0
                }
                '\r'.code -> Unit // \r не входит в длину строки
                else -> lineLen++
            }
        }
        val text = String(head.toByteArray(), Charsets.ISO_8859_1)
        val code = text.substringAfter(' ').take(3).toIntOrNull() ?: 0
        if (code == 204 || code == 304) return Outcome(0, "OK без тела")
        if (code !in 200..399) return Outcome(3, "HTTP $code")

        val buf = ByteArray(8192)

        // ------------------------------------------------------------ chunked
        if (CHUNKED_RE.containsMatchIn(text)) {
            var body = 0L
            while (true) {
                val sizeLine = readLineBytes(inp)
                    ?: return Outcome(6, "обрыв на чанк-строке", kb(body))
                val hex = String(sizeLine, Charsets.ISO_8859_1).substringBefore(';').trim()
                val size = hex.toLongOrNull(16)
                    ?: return Outcome(6, "битый размер чанка", hex.take(16))
                if (size == 0L) break
                var left = size
                while (left > 0) {
                    val want = minOf(buf.size.toLong(), left).toInt()
                    val n = try {
                        inp.read(buf, 0, want)
                    } catch (e: SocketTimeoutException) {
                        return Outcome(7, "зависание на ${kb(body)}", "чанк ${kb(size)}")
                    }
                    if (n < 0) return Outcome(6, "обрыв на ${kb(body)}", "чанк ${kb(size)}")
                    body += n
                    left -= n
                }
                if (readLineBytes(inp) == null) return Outcome(6, "обрыв после чанка", kb(body))
                if (body >= NEED) return Outcome(0, "OK ≥${kb(NEED.toLong())}")
            }
            return Outcome(0, "OK ${kb(body)}")
        }

        // ------------------------------------------------------- Content-Length
        val cl = CL_RE.find(text)?.groupValues?.get(1)?.toLongOrNull()
        if (cl != null) {
            // Сервер заявил длину — читаем ровно столько; ранний EOF = обрыв ТСПУ
            var body = 0L
            while (body < cl) {
                val want = minOf(buf.size.toLong(), cl - body).toInt()
                val n = try {
                    inp.read(buf, 0, want)
                } catch (e: SocketTimeoutException) {
                    return Outcome(7, "зависание на ${kb(body)}", "Content-Length ${kb(cl)}")
                }
                if (n < 0) return Outcome(6, "обрыв на ${kb(body)}", "Content-Length ${kb(cl)}")
                body += n
            }
            return Outcome(0, "OK ${kb(body)}")
        }

        // ------------------------------------------- без CL (close): до порога
        var body = 0L
        while (body < NEED) {
            val n = try {
                inp.read(buf)
            } catch (e: SocketTimeoutException) {
                return if (body == 0L) Outcome(8, "молчит (0 байт тела)")
                else Outcome(7, "зависание на ${kb(body)}")
            }
            if (n < 0) {
                return if (body == 0L) Outcome(8, "молчит (0 байт тела)")
                else Outcome(6, "обрыв на ${kb(body)}")
            }
            body += n
        }
        return Outcome(0, "OK ≥${kb(NEED.toLong())}")
    }

    /** Строка до '\n' байтами ('\r' отбрасывается); null — поток кончился/таймаут. */
    private fun readLineBytes(inp: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = try {
                inp.read()
            } catch (e: SocketTimeoutException) {
                return null
            }
            if (b < 0) return if (out.size() == 0) null else out.toByteArray()
            if (b == '\n'.code) return out.toByteArray()
            if (b != '\r'.code) out.write(b)
        }
    }

    /** Первые байты ответа в hex — чтобы следующий лог сразу показывал причину. */
    private fun hexPreview(bytes: ByteArray, max: Int = 64): String {
        val n = minOf(bytes.size, max)
        val sb = StringBuilder(n * 3)
        for (i in 0 until n) {
            val v = bytes[i].toInt() and 0xFF
            val h = Integer.toHexString(v)
            if (h.length == 1) sb.append('0')
            sb.append(h)
            if (i + 1 < n) sb.append(' ')
        }
        if (bytes.size > n) sb.append(" …(+${bytes.size - n})")
        return sb.toString()
    }

    private fun readFully(inp: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val n = try {
                inp.read(out, off, count - off)
            } catch (e: SocketTimeoutException) {
                return null
            }
            if (n < 0) return null
            off += n
        }
        return out
    }

    private fun mapException(e: Throwable): Outcome = when (e) {
        is SocketTimeoutException -> Outcome(7, "таймаут соединения")
        is SSLException -> Outcome(4, "обрыв TLS (RST DPI)", e.javaClass.simpleName)
        is java.io.EOFException -> Outcome(6, "обрыв потока")
        is java.io.IOException -> Outcome(6, "I/O: ${e.javaClass.simpleName}")
        else -> Outcome(6, "ошибка: ${e.javaClass.simpleName}")
    }

    private fun kb(bytes: Long): String = when {
        bytes < 1024 -> "$bytes Б"
        else -> "%.1f КБ".format(bytes / 1024.0)
    }

    private val CL_RE = Regex("(?i)content-length:\\s*(\\d+)")
    private val CHUNKED_RE = Regex("(?i)transfer-encoding:\\s*chunked")
}
