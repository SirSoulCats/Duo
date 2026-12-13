package app.duo.home.data.recipes

import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Импорт-защита (Q9): только http/https, запрет приватных диапазонов, анти-спам.
 * Все проверки — на IP-литералах и фиктивных часах: без DNS-запросов и сети.
 */
class ImportGuardTest {

    // ------------------------------------------------------------ rejectReason

    @Test
    fun `приватные и служебные адреса отклоняются`() {
        val blocked = listOf(
            "http://127.0.0.1/recipe",          // loopback
            "http://10.0.0.5/recipe",           // RFC1918
            "http://172.16.0.1/recipe",         // RFC1918
            "http://192.168.1.10/recipe",       // RFC1918
            "http://169.254.169.254/latest/meta-data", // link-local / cloud metadata
            "http://100.64.0.1/recipe",         // CGNAT
            "http://[::1]/recipe",              // IPv6 loopback
            "http://[fd00::1]/recipe",          // IPv6 ULA
            "http://[fe80::1]/recipe",          // IPv6 link-local
            "http://0.0.0.0/recipe",            // unspecified
        )
        blocked.forEach { url -> assertNotNull("должен отклонять: $url", ImportGuard.rejectReason(url)) }
    }

    @Test
    fun `обычные публичные адреса проходят`() {
        val allowed = listOf(
            "https://93.184.216.34/recipe",     // пример публичного IP
            "http://1.1.1.1/",
            "https://8.8.8.8/",
        )
        allowed.forEach { url -> assertNull("должен пропускать: $url", ImportGuard.rejectReason(url)) }
    }

    @Test
    fun `не-http схемы отклоняются`() {
        listOf(
            "file:///etc/passwd",
            "ftp://example.com/x",
            "javascript:alert(1)",
        ).forEach { url -> assertNotNull("должен отклонять: $url", ImportGuard.rejectReason(url)) }
    }

    @Test
    fun `мусор и пустая строка отклоняются`() {
        assertNotNull(ImportGuard.rejectReason(""))
        assertNotNull(ImportGuard.rejectReason("   "))
        assertNotNull(ImportGuard.rejectReason("not a url at all"))
    }

    // ------------------------------------------------------------ isBlocked

    @Test
    fun `isBlocked ловит приватные диапазоны IPv4`() {
        fun v4(a: Int, b: Int, c: Int, d: Int): InetAddress =
            Inet4Address.getByAddress(byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte()))

        assertTrue(ImportGuard.isBlocked(v4(127, 0, 0, 1)))
        assertTrue(ImportGuard.isBlocked(v4(10, 1, 2, 3)))
        assertTrue(ImportGuard.isBlocked(v4(192, 168, 0, 1)))
        assertTrue(ImportGuard.isBlocked(v4(172, 31, 255, 1)))
        assertTrue(ImportGuard.isBlocked(v4(169, 254, 169, 254)))
        assertTrue(ImportGuard.isBlocked(v4(100, 100, 100, 200)))
        assertTrue(ImportGuard.isBlocked(v4(224, 0, 0, 1)))   // multicast
        assertTrue(ImportGuard.isBlocked(v4(240, 0, 0, 1)))   // reserved
        assertTrue(ImportGuard.isBlocked(v4(0, 0, 0, 0)))

        assertFalse(ImportGuard.isBlocked(v4(8, 8, 8, 8)))
        assertFalse(ImportGuard.isBlocked(v4(93, 184, 216, 34)))
        assertFalse(ImportGuard.isBlocked(v4(1, 1, 1, 1)))
        assertFalse(ImportGuard.isBlocked(v4(104, 16, 132, 229)))
    }

    // ------------------------------------------------------------ ImportThrottle

    @Test
    fun `троттлинг — минимальный интервал между импортами`() {
        var now = 1_000_000L
        val throttle = ImportThrottle(clock = { now })

        assertTrue(throttle.tryAcquire())
        now += 1_000
        assertFalse("вторая попытка через 1 с — нет", throttle.tryAcquire())
        now += 3_999
        assertFalse("через 4 с 999 мс — ещё нет", throttle.tryAcquire())
        now += 1
        assertTrue("ровно через 5 с — да", throttle.tryAcquire())
    }

    @Test
    fun `троттлинг — потолок запросов в окне 10 минут`() {
        var now = 0L
        val throttle = ImportThrottle(clock = { now })

        repeat(10) {
            assertTrue("запрос ${it + 1} из 10 должен пройти", throttle.tryAcquire())
            now += 5_000
        }
        assertFalse("11-й в окне — нет", throttle.tryAcquire())
        now += 60_000
        assertFalse("окно ещё не истекло — нет", throttle.tryAcquire())
        now += 10 * 60_000
        assertTrue("окно истекло — да", throttle.tryAcquire())
    }
}
