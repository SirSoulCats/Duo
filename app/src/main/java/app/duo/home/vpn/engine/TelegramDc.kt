package app.duo.home.vpn.engine

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs

/**
 * Определение дата-центра Telegram (DC1..DC5) и выбор WebSocket-шлюза `wss://kws{dc}.web.telegram.org/apiws`.
 *
 * Два источника DC:
 *  1. IP-подсети Telegram (по адресу, куда стучится MTProto-клиент);
 *  2. сам заголовок MTProto Obfuscated2 (64 байта): байты 8..39 — AES-ключ, 40..55 — IV,
 *     расшифровка байтов 56..63 режимом `AES/CTR/NoPadding` выдаёт в смещении 60 `Short LE` со знаком DC.
 *
 * Всё чистое (без Android) и покрыто unit-тестами на байтовых массивах в памяти.
 */
object TelegramDc {

    /** Шлюз WebSocket для DC (dc приводится к диапазону 1..5). */
    fun gatewayForDc(dc: Int): String =
        "wss://kws${dc.coerceIn(1, 5)}.web.telegram.org/apiws"

    /**
     * Подсети Telegram в порядке приоритета — от более точных к широким:
     * `149.154.175.100` (DC3) лежит внутри `149.154.175.0/24` (DC1),
     * а `149.154.164.0/22` (DC4) — внутри `149.154.160.0/20` (DC2), поэтому порядок важен.
     */
    private val SUBNETS = listOf(
        "149.154.175.100/32" to 3,
        "149.154.175.0/24" to 1,
        "149.154.164.0/22" to 4,
        "149.154.160.0/20" to 2,
        "95.161.64.0/20" to 2,
        "91.108.4.0/22" to 4,
        "91.108.8.0/22" to 5,
        "91.108.12.0/22" to 5,
    ).map { (cidr, dc) -> Cidr(cidr) to dc }

    /** DC для IPv4-адреса Telegram; `null`, если адрес не из сетей Telegram. */
    fun dcForIpv4(ip: String): Int? {
        val value = ipv4ToLong(ip) ?: return null
        for ((cidr, dc) in SUBNETS) if (cidr.contains(value)) return dc
        return null
    }

    /**
     * DC из заголовка MTProto Obfuscated2 (первые 64 байта соединения):
     * расшифровываем байты 56..63 `AES/CTR/NoPadding` (ключ 8..39, IV 40..55) и читаем
     * `Short LE` по смещению 60; `abs(dc)` должен быть от 1 до 5, иначе — `null`.
     */
    fun extractTelegramDc(header64: ByteArray): Int? {
        if (header64.size < 64) return null
        return try {
            val key = SecretKeySpec(header64.copyOfRange(8, 40), "AES")
            val cipher = Cipher.getInstance("AES/CTR/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(header64, 40, 16))
            val plain = cipher.doFinal(header64)
            if (plain.size < 62) return null
            // Short LE по смещению 60 (байты 60..61 внутри расшифрованного блока)
            val raw = ((plain[61].toInt() shl 8) or (plain[60].toInt() and 0xFF)) and 0xFFFF
            val signed = if (raw >= 0x8000) raw - 0x10000 else raw
            abs(signed).takeIf { it in 1..5 }
        } catch (_: Exception) {
            null
        }
    }

    /** Хосты Telegram, по которым трафик уходит в [gatewayForDc]. */
    fun isTelegramHost(host: String): Boolean {
        val h = host.lowercase().trim().trimEnd('.')
        return h == "telegram.org" || h.endsWith(".telegram.org") ||
            h == "t.me" || h.endsWith(".t.me") ||
            h == "telegram.me" || h.endsWith(".telegram.me") ||
            h == "telegram.dog" || h.endsWith(".telegram.dog") ||
            h == "telesco.pe" || h.endsWith(".telesco.pe")
    }

    // ------------------------------------------------------------ разбор IPv4 / CIDR

    private fun ipv4ToLong(ip: String): Long? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            value = (value shl 8) or n.toLong()
        }
        return value
    }

    private class Cidr(spec: String) {
        private val base: Long
        private val mask: Long

        init {
            val (addr, prefixStr) = spec.split("/")
            val bits = prefixStr.toInt()
            base = ipv4ToLong(addr) ?: 0L
            mask = if (bits <= 0) 0L else (0xFFFFFFFFL shl (32 - bits)) and 0xFFFFFFFFL
        }

        fun contains(ip: Long): Boolean = (ip and mask) == (base and mask)
    }
}
