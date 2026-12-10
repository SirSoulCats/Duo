package app.duo.home.vpn.engine

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress

/** Разбор SOCKS5 и HTTP CONNECT — чистые функции над потоками/байтами, без сокетов. */
object ProxyProto {

    data class Target(val host: String, val port: Int, val isDomain: Boolean)

    /** Ответ на SOCKS5-приветствие: `05 00` (без аутентификации). */
    fun socksGreetingReply(): ByteArray = byteArrayOf(0x05, 0x00)

    /** Ответ на CONNECT: `05 00 00 01` + 0.0.0.0 + порт (BND.ADDR не используется). */
    fun socksConnectReply(boundPort: Int = 0): ByteArray = byteArrayOf(
        0x05, 0x00, 0x00, 0x01,
        0x00, 0x00, 0x00, 0x00,
        ((boundPort shr 8) and 0xFF).toByte(), (boundPort and 0xFF).toByte(),
    )

    /** Ответ об ошибке (`05 01` — общая ошибка). */
    fun socksFailureReply(): ByteArray = byteArrayOf(0x05, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    /** Прочитать адрес назначения после ATYP (0x01 IPv4, 0x03 домен, 0x04 IPv6). */
    fun readAddress(input: InputStream, atyp: Int): String? = when (atyp) {
        0x01 -> readFully(input, 4)?.joinToString(".") { (it.toInt() and 0xFF).toString() }
        0x03 -> {
            val len = input.read()
            if (len <= 0) null else readFully(input, len)?.toString(Charsets.US_ASCII)
        }
        0x04 -> readFully(input, 16)?.let { bytes ->
            runCatching { InetAddress.getByAddress(bytes).hostAddress }.getOrNull()
        }
        else -> null
    }

    /** Порт назначения: 2 байта big-endian. */
    fun readPort(input: InputStream): Int? {
        val b = readFully(input, 2) ?: return null
        return ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
    }

    /** SOCKS5-запрос CONNECT для [target] (байты после приветствия). */
    fun socksConnectRequest(target: Target): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x05); out.write(0x01); out.write(0x00)
        val ip = ipv4Bytes(target.host)
        if (!target.isDomain && ip != null) {
            out.write(0x01)
            out.write(ip)
        } else {
            val host = target.host.toByteArray(Charsets.US_ASCII)
            out.write(0x03)
            out.write(host.size)
            out.write(host)
        }
        out.write((target.port shr 8) and 0xFF)
        out.write(target.port and 0xFF)
        return out.toByteArray()
    }

    /**
     * Разобрать строку `CONNECT host:port HTTP/1.1`; `null` для всего остального.
     * Поддерживает и IPv6 в скобках (`CONNECT [::1]:443 HTTP/1.1`).
     */
    fun parseHttpConnect(line: String): Target? {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 2 || !parts[0].equals("CONNECT", ignoreCase = true)) return null
        val authority = parts[1]
        val host: String
        val portStr: String
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return null
            host = authority.substring(1, close)
            val rest = authority.substring(close + 1)
            if (!rest.startsWith(":")) return null
            portStr = rest.substring(1)
        } else {
            val colon = authority.lastIndexOf(':')
            if (colon <= 0) return null
            host = authority.substring(0, colon)
            portStr = authority.substring(colon + 1)
        }
        val port = portStr.toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        return Target(host, port, isDomain = ipv4Bytes(host) == null)
    }

    /** Прочитать строку до `\n` (без `\r\n`); `null` при конце потока. */
    fun readLine(input: InputStream, max: Int = 8192): String? {
        val out = ByteArrayOutputStream()
        while (out.size() < max) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else String(out.toByteArray(), Charsets.US_ASCII)
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return String(out.toByteArray(), Charsets.US_ASCII)
    }

    /** Прочитать ровно [n] байт; `null`, если поток оборвался раньше. */
    fun readFully(input: InputStream, n: Int): ByteArray? {
        if (n <= 0) return ByteArray(0)
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) return null
            off += r
        }
        return buf
    }

    private fun ipv4Bytes(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for (i in 0..3) {
            val n = parts[i].toIntOrNull() ?: return null
            if (n !in 0..255) return null
            bytes[i] = n.toByte()
        }
        return bytes
    }
}

/** Классификация назначения: Telegram → WebSocket-мост, «целевые» сервисы → DPI-обход. */
object TrafficClass {

    /** Сервисы, для которых включается TLS-обход (разрез записи и другие стратегии). */
    private val BYPASS_SUFFIXES = listOf(
        "youtube.com", "youtu.be", "googlevideo.com",
        "instagram.com", "cdninstagram.com",
        "discord.com", "discord.gg", "discordapp.com", "discordapp.net",
    )

    fun isTelegramHost(host: String): Boolean = TelegramDc.isTelegramHost(host)

    fun isBypassHost(host: String): Boolean {
        val h = host.lowercase().trim().trimEnd('.')
        return BYPASS_SUFFIXES.any { h == it || h.endsWith(".$it") }
    }
}
