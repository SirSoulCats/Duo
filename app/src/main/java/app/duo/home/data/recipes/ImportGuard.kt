package app.duo.home.data.recipes

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * Проверки ссылки перед импортом рецепта (решение владельца Q9 от 12.12.2026):
 *  1) только http/https;
 *  2) запрет приватных и служебных диапазонов адресов — импорт не должен ходить
 *     во внутреннюю сеть устройства (loopback, RFC1918, link-local, CGNAT 100.64/10,
 *     cloud-metadata 169.254.169.254, multicast, IPv6 ULA fc00::/7, reserved 240/4);
 *  3) анти-спам — см. [ImportThrottle].
 *
 * DNS-резолв выполняется в [rejectReason]; остаточный риск DNS-rebinding минимален,
 * так как страница читается сразу после проверки, одним соединением.
 * Чистая логика — покрыта unit-тестами без сети (только IP-литералы).
 */
object ImportGuard {

    /** @return `null`, если ссылка допустима; иначе — готовая причина для пользователя. */
    fun rejectReason(rawUrl: String): String? {
        val normalized = normalize(rawUrl)
        val uri = runCatching { URI(normalized) }.getOrNull()
            ?: return "Ссылка не похожа на адрес страницы."
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return "Открывать можно только ссылки http или https."
        }
        val host = uri.host ?: return "В ссылке не хватает адреса сайта."
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull()
            ?: return "Не удалось определить адрес сайта — проверьте ссылку."
        if (addresses.isEmpty()) return "Не удалось определить адрес сайта — проверьте ссылку."
        if (addresses.any { isBlocked(it) }) {
            return "Эта ссылка ведёт во внутреннюю или служебную сеть — импорт разрешён только на обычные сайты."
        }
        return null
    }

    /** Тот же нормализатор, что у импортёра: «site.ru» → «https://site.ru». */
    fun normalize(rawUrl: String): String =
        rawUrl.trim().let { if (it.startsWith("http")) it else "https://$it" }

    /** Заблокированный адрес (проверяется по ВСЕМ адресам хоста — хоть один приватный → отказ). */
    fun isBlocked(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress
        ) return true
        when (address) {
            is Inet4Address -> {
                val b = address.address
                val b0 = b[0].toInt() and 0xff
                val b1 = b[1].toInt() and 0xff
                if (b0 == 0) return true                          // 0.0.0.0/8
                if (b0 == 100 && b1 in 64..127) return true       // 100.64.0.0/10 — CGNAT
                if (b0 == 192 && b1 == 0) return true             // 192.0.0.0/24, 192.0.2.0/24
                if (b0 == 198 && (b1 == 18 || b1 == 19)) return true // 198.18.0.0/15 — benchmark
                if (b0 == 240) return true                        // 240.0.0.0/4 — reserved
            }
            is Inet6Address -> {
                val b = address.address
                val b0 = b[0].toInt() and 0xff
                if (b0 == 0xfc || b0 == 0xfd) return true         // fc00::/7 — ULA
                if (b0 == 0x01 && b[1].toInt() == 0) return true   // 100::/64 — discard-only
            }
        }
        return false
    }
}

/**
 * Анти-спам импорта: не чаще одного запроса в [minIntervalMs] и не больше
 * [maxPerWindow] запросов в окне [windowMs]. Часы передаются снаружи —
 * тесты работают на фиктивном времени, без сети и задержек.
 */
class ImportThrottle(
    private val clock: () -> Long = System::currentTimeMillis,
    private val minIntervalMs: Long = 5_000L,
    private val windowMs: Long = 10 * 60_000L,
    private val maxPerWindow: Int = 10,
) {
    // null = ещё не было успешных запросов: первый всегда разрешён
    // (sentinel 0L блокировал бы первый запрос при часах, равных 0).
    private var lastAt: Long? = null
    private val stamps = ArrayDeque<Long>()

    /** @return true — запрос разрешён и засчитан; false — слишком часто. */
    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clock()
        val prev = lastAt
        if (prev != null && now - prev < minIntervalMs) return false
        while (stamps.isNotEmpty() && now - stamps.first() >= windowMs) stamps.removeFirst()
        if (stamps.size >= maxPerWindow) return false
        lastAt = now
        stamps.addLast(now)
        return true
    }
}
