package app.duo.home.core.util

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Деньги в копейках (пакет «Деньги в копейках», M1): хранение и арифметика — `Long`
 * копейки; `Double` допустим только на границе (легаси-поля Firestore, ответы ИИ).
 * Форматирование: целые рубли группируются пробелами; копейки показываются,
 * только если ненулевые («1 234,56 ₽»), — см. [formatKopecksExact].
 */
object Money {

    /** Рубли (Double из легаси-поля/ответа ИИ) → копейки, округление half-up. */
    fun rublesToKopecks(rubles: Double): Long = (rubles * 100).roundToLong()

    /**
     * Точный построчный парс строки суммы в копейки, без Double:
     * «1234.56» → 123456, «1 234,56» → 123456, «100» → 10000, «0,5» → 50.
     * Лишние знаки дроби округляются half-up («1,005» → 101). null — не число.
     */
    fun parseRublesToKopecks(raw: String): Long? {
        val s = raw.trim().replace(" ", "").replace(" ", "").replace(',', '.')
        if (s.isEmpty()) return null
        val negative = s.startsWith("-")
        val body = if (negative || s.startsWith("+")) s.substring(1) else s
        if (body.isEmpty() || body.count { it == '.' } > 1) return null
        val intPart = body.substringBefore('.')
        val fracPart = body.substringAfter('.', "")
        if (intPart.isEmpty() && fracPart.isEmpty()) return null
        if (!intPart.all { it.isDigit() } || !fracPart.all { it.isDigit() }) return null
        val whole = if (intPart.isEmpty()) 0L else intPart.toLongOrNull() ?: return null
        var kop = (fracPart + "00").substring(0, 2).toLong()
        // Третья+ цифра дроби: ≥5 → округление вверх (half-up по третьему знаку).
        if (fracPart.length > 2 && fracPart[2] >= '5') kop++
        val total = whole * 100 + kop
        return if (negative) -total else total
    }

    private fun grouped(rublesAbs: Long): String =
        rublesAbs.toString().reversed().chunked(3).joinToString(" ").reversed()

    /** Целые рубли с группировкой, копейки округлены («1 234 ₽») — как старый FinanceMath.money. */
    fun formatKopecks(kopecks: Long): String {
        val rubles = (abs(kopecks) + 50) / 100
        return (if (kopecks < 0) "−" else "") + grouped(rubles) + " ₽"
    }

    /** С копейками, если они есть: «1 234,56 ₽»; целые — без копеек. */
    fun formatKopecksExact(kopecks: Long): String {
        val kop = abs(kopecks) % 100
        if (kop == 0L) return formatKopecks(kopecks)
        return (if (kopecks < 0) "−" else "") + grouped(abs(kopecks) / 100) + "," + kop.toString().padStart(2, '0') + " ₽"
    }

    /** Для CSV: «1234.56» (точка, без группировки, знак минус при отрицательных). */
    fun csvAmount(kopecks: Long): String {
        val sign = if (kopecks < 0) "-" else ""
        return sign + (abs(kopecks) / 100).toString() + "." + (abs(kopecks) % 100).toString().padStart(2, '0')
    }
}
