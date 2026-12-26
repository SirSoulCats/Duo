package app.duo.home.core.util

import app.duo.home.core.ai.LinkSorter
import app.duo.home.core.parcel.ParcelParser
import app.duo.home.core.parcel.ParcelScreenDigits
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * B4: единый cap входа локальных парсеров + мягкий perf-бюджет.
 * Цель perf-теста — ловить порядки регрессии (патологические regex), а не микро-замеры:
 * порог средней стоимости одного разбора заведомо щедрый (10 мс при типичных микросекундах).
 */
class ParserLimitsPerfTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 25)

    // ---- Константа: каждая публичная точка режет вход до INPUT_MAX ----

    @Test
    fun `analyze truncates beyond cap - promo past cap is invisible`() {
        val text = "а".repeat(5000) + " промокод: SALE2026"
        assertNull(SmartClipboard.analyze(text, today))
    }

    @Test
    fun `analyze raw never exceeds cap`() {
        val text = "промокод: SALE2026 " + "x".repeat(5000)
        val insight = SmartClipboard.analyze(text, today)
        assertTrue(insight != null && insight.raw.length <= TextLimits.INPUT_MAX)
    }

    @Test
    fun `parcel parse truncates beyond cap`() {
        // Трек-номер целиком за пределами cap — парсер его не видит.
        val text = "Посылка прибыла в ПВЗ ".repeat(200) + "1234567890123"
        assertNull(ParcelParser.parse(text, "WB", today)?.track?.takeIf { it.isNotBlank() })
    }

    @Test
    fun `screen digits truncates beyond cap`() {
        val text = "текст экрана ".repeat(400) + " 4821 "
        assertNull(ParcelScreenDigits.extract(text, today)?.code?.takeIf { it.isNotBlank() })
    }

    @Test
    fun `link sorter prompt caps url and title`() {
        val prompt = LinkSorter.prompt("https://example.ru/" + "a".repeat(5000), "t".repeat(5000))
        assertTrue(prompt.length < 2 * TextLimits.INPUT_MAX + 500)
    }

    // ---- Perf-бюджет: враждебные входы в пределах cap ----

    private fun adversarialInputs(): List<Pair<String, String>> = listOf(
        "plain long" to "а".repeat(TextLimits.INPUT_MAX),
        "promo bait" to "промокод ".repeat(220),
        "url bait" to "https://" + "a-".repeat(990) + ".ru/" + "b".repeat(60),
        "www bait" to ("www." + "a".repeat(1990)),
        "digits bait" to "1".repeat(TextLimits.INPUT_MAX),
        "dates bait" to "12.12.2026 ".repeat(180),
        "separators" to "///---___   ".repeat(160),
        "parcel bait" to ("Заберите заказ 1234567890123 в пункте выдачи по адресу г. Москва, ул. " + "Длинная ".repeat(200)),
    )

    private fun avgMs(block: () -> Unit, runs: Int = 100): Double {
        block() // прогрев JIT
        val started = System.nanoTime()
        repeat(runs) { block() }
        return (System.nanoTime() - started) / 1_000_000.0 / runs
    }

    @Test
    fun `smartclipboard analyze stays fast on adversarial inputs`() {
        for ((name, input) in adversarialInputs()) {
            val avg = avgMs({ SmartClipboard.analyze(input, today) })
            assertTrue("$name: $avg ms", avg < 10.0)
        }
    }

    @Test
    fun `parcel parser stays fast on adversarial inputs`() {
        for ((name, input) in adversarialInputs()) {
            val avg = avgMs({ ParcelParser.parse(input, "WB", today) })
            assertTrue("$name: $avg ms", avg < 10.0)
        }
    }

    @Test
    fun `screen digits stays fast on adversarial inputs`() {
        for ((name, input) in adversarialInputs()) {
            val avg = avgMs({ ParcelScreenDigits.extract(input, today) })
            assertTrue("$name: $avg ms", avg < 10.0)
        }
    }
}
