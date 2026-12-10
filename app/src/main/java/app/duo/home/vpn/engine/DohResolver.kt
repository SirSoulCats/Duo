package app.duo.home.vpn.engine

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Чистый DNS-over-HTTPS (RFC 8484): сборка A-запроса и разбор ответа — без сокетов и Android,
 * покрыто unit-тестами. Сеть — в [DohResolver].
 */
object DnsOverHttps {
    const val DOH_URL = "https://1.1.1.1/dns-query"

    /** DNS-запрос A/IN для [host] с заголовком [id] (big-endian). */
    fun buildQuery(host: String, id: Int): ByteArray {
        val labels = host.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }
        val qname = ByteArrayOutputStream()
        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            qname.write(bytes.size)
            qname.write(bytes)
        }
        qname.write(0)
        val name = qname.toByteArray()

        val out = ByteArray(12 + name.size + 4)
        out[0] = ((id shr 8) and 0xFF).toByte()
        out[1] = (id and 0xFF).toByte()
        out[2] = 0x01 // RD
        out[3] = 0x00
        out[4] = 0x00; out[5] = 0x01 // QDCOUNT = 1
        // ANCOUNT/NSCOUNT/ARCOUNT = 0
        name.copyInto(out, 12)
        val off = 12 + name.size
        out[off] = 0x00; out[off + 1] = 0x01 // QTYPE = A
        out[off + 2] = 0x00; out[off + 3] = 0x01 // QCLASS = IN
        return out
    }

    /** IPv4-адреса из ответа (только A-записи); `null`-идентификатор или ошибка — пусто. */
    fun parseAResponse(response: ByteArray, expectId: Int? = null): List<String> {
        if (response.size < 12) return emptyList()
        val id = u16(response, 0)
        if (expectId != null && id != expectId) return emptyList()
        val flags = u16(response, 2)
        if ((flags and 0x000F) != 0) return emptyList() // RCODE != NoError
        val questions = u16(response, 4)
        val answers = u16(response, 6)

        var pos = 12
        repeat(questions) {
            pos = skipName(response, pos) ?: return emptyList()
            if (pos + 4 > response.size) return emptyList()
            pos += 4 // QTYPE + QCLASS
        }

        val ips = ArrayList<String>()
        repeat(answers) {
            pos = skipName(response, pos) ?: return ips
            if (pos + 10 > response.size) return ips
            val type = u16(response, pos)
            val cls = u16(response, pos + 2)
            val rdLength = u16(response, pos + 8)
            pos += 10
            if (pos + rdLength > response.size) return ips
            if (type == 1 && cls == 1 && rdLength == 4) {
                ips += "${response[pos].toInt() and 0xFF}.${response[pos + 1].toInt() and 0xFF}." +
                    "${response[pos + 2].toInt() and 0xFF}.${response[pos + 3].toInt() and 0xFF}"
            }
            pos += rdLength
        }
        return ips
    }

    /** Позиция после DNS-имени (понимает 0xC0-указатели сжатия). */
    private fun skipName(b: ByteArray, start: Int): Int? {
        var pos = start
        var jumps = 0
        while (pos < b.size) {
            val len = b[pos].toInt() and 0xFF
            if (len == 0) return pos + 1
            if ((len and 0xC0) == 0xC0) return if (pos + 2 <= b.size) pos + 2 else null
            if ((len and 0xC0) != 0) return null
            pos += 1 + len
            if (++jumps > 64) return null
        }
        return null
    }

    private fun u16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)
}

/**
 * Резолвинг доменов через чистый DoH (`https://1.1.1.1/dns-query`) с кэшем на 10 минут.
 * При недоступности DoH — `null`, вызывающий падает на системный DNS.
 */
class DohResolver(
    private val url: String = DnsOverHttps.DOH_URL,
    private val ttlMs: Long = 10 * 60_000L,
) {
    private data class Entry(val ips: List<String>, val at: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    /** IPv4-адреса домена; `null`, если разрешить не удалось. */
    suspend fun resolve(host: String): List<String>? = withContext(Dispatchers.IO) {
        if (host.isBlank()) return@withContext null
        if (host.count { it == '.' } == 3 && host.all { it.isDigit() || it == '.' }) return@withContext listOf(host)
        val now = System.currentTimeMillis()
        cache[host]?.let { entry -> if (now - entry.at < ttlMs) return@withContext entry.ips }

        val id = (System.nanoTime() and 0x7FFF).toInt()
        val query = DnsOverHttps.buildQuery(host, id)
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/dns-message")
            .post(query.toRequestBody("application/dns-message".toMediaType()))
            .build()
        val body = runCatching {
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.bytes() else null
            }
        }.getOrNull() ?: return@withContext null

        val ips = DnsOverHttps.parseAResponse(body, id)
        if (ips.isEmpty()) return@withContext null
        cache[host] = Entry(ips, System.currentTimeMillis())
        ips
    }
}
