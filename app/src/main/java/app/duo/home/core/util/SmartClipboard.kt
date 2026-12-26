package app.duo.home.core.util

import android.content.ClipboardManager
import android.content.Context
import java.net.URI
import java.net.URLDecoder
import java.time.LocalDate
import java.time.ZoneId

/**
 * «Умный буфер обмена»: распознаём в скопированном тексте ссылку или промокод
 * и предлагаем сохранить в 1 тап. Авто-парсер промокодов:
 * код достаётся и из промо-ссылок (query/path), вместе с магазином (по хосту),
 * скидкой («−20 %», «скидка 500 ₽») и сроком («до 31.12.2026», «до 31 декабря»).
 *
 * Чтение буфера возможно только когда окно приложения в фокусе (ограничение Android 10+);
 * текст из «Поделиться → Duo» приходит напрямую через ACTION_SEND и этим ограничением не ограничен.
 */
object SmartClipboard {

    sealed interface Insight {
        val raw: String
        val hash: String get() = raw.hashCode().toUInt().toString(16)

        data class Link(override val raw: String, val url: String, val host: String, val category: String) : Insight

        /** Промокод + всё, что парсер вытащил: для префилла диалога сохранения. */
        data class Promo(
            override val raw: String,
            val code: String,
            val shop: String = "",
            val discount: String = "",
            /** Конец срока (эпоха, 23:59 локального дня), если дата была в тексте. */
            val expiresAt: Long? = null,
        ) : Insight
    }

    fun readText(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        if (!cm.hasPrimaryClip()) return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        // B4: длинные тексты обрезаем (как analyze/parse), а не отклоняем целиком.
        return text.take(TextLimits.INPUT_MAX).takeIf { it.isNotBlank() }
    }

    /**
     * Разбор текста. [today] — опорная дата для срока действия (в тестах подставляется фиксированная).
     * Приоритет: промо-ссылка → обычная ссылка → промокод в тексте.
     */
    fun analyze(text: String?, today: LocalDate = LocalDate.now()): Insight? {
        val t = text?.trim()?.take(TextLimits.INPUT_MAX).orEmpty()
        if (t.isEmpty()) return null
        extractUrl(t)?.let { url ->
            val host = hostOf(url)
            promoCodeInUrl(url)?.let { code -> return promoInsight(t, code, host, today) }
            return Insight.Link(raw = t, url = url, host = host, category = guessLinkCategory(host, url))
        }
        extractPromo(t)?.let { code -> return promoInsight(t, code, host = "", today = today) }
        return null
    }

    private fun promoInsight(raw: String, code: String, host: String, today: LocalDate): Insight.Promo = Insight.Promo(
        raw = raw,
        code = code.uppercase(),
        shop = guessShop(host),
        discount = extractDiscount(raw),
        expiresAt = extractExpiry(raw, today),
    )

    // ---- Ссылки -----------------------------------------------------------------

    private val urlRegex = Regex(
        """(?i)\b((?:https?://|www\.|(?:[a-z0-9-]+\.)+(?:ru|com|net|org|io|me|shop|store)/)[^\s<>"'«»]+)""",
    )

    private fun extractUrl(t: String): String? {
        val candidate = urlRegex.find(t)?.groupValues?.getOrNull(1)?.trimEnd('.', ',', ')', '!', '?') ?: return null
        return if (candidate.startsWith("http", ignoreCase = true)) candidate else "https://$candidate"
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")

    // ---- Промокоды --------------------------------------------------------------

    // На JVM RegexOption.IGNORE_CASE фолдит только US-ASCII — «Промокод» с большой П
    // не совпал бы, а \w не знает кириллицы. Поэтому ищем по нижнему регистру
    // и явно перечисляем кириллицу в классах.
    private val promoKeyword = Regex(
        """(промо[\s-]?код[а-яё]*|promo[\s-]?code|код[а-яё]*|code)(?:\s*)([:\-—]?)(?:\s*)([A-Za-zА-Яа-я0-9][A-Za-zА-Яа-я0-9\-_]{2,23})""",
    )
    private val bareCode = Regex("""^[A-Z0-9][A-Z0-9\-_]{3,23}$""")

    private fun extractPromo(t: String): String? {
        val low = t.lowercase()
        promoKeyword.findAll(low).forEach { m ->
            val delim = m.groupValues[2]
            val code = m.groupValues[3]
            // «barcode123» → «123» или фрагмент даты «до31» — не коды.
            if (code.startsWith("до") && code.drop(2).all { it.isDigit() }) return@forEach
            // Без явного разделителя код обязан содержать цифру: «код подключения» — не промо.
            if (delim.isEmpty() && !code.any { it.isDigit() }) return@forEach
            if (isPlausibleCode(code)) return code.uppercase()
        }
        if (bareCode.matches(t)) {
            val hasLetter = t.any { it.isLetter() }
            val hasDigit = t.any { it.isDigit() }
            // Чисто числовой код (например, 4-значный код приглашения или номер) промокодом не считаем.
            if (hasLetter && (hasDigit || t.length >= 6)) return t
        }
        return null
    }

    /** Параметры и пути, в которых код прячут промо-ссылки. */
    private val promoParams = setOf(
        "promo", "promocode", "promokod", "promo_code", "code",
        "invite", "invite_code", "ref", "referral", "referral_code",
    )
    private val promoPath = Regex("""/(?:promo|promocode|promo-code|invite|ref)/([A-Za-z0-9][A-Za-z0-9\-_]{2,23})(?=[/?#]|$)""", RegexOption.IGNORE_CASE)

    /** Код внутри URL; `null` если похоже не на промокод (например, числовый `?code=`). */
    internal fun promoCodeInUrl(url: String): String? {
        promoPath.find(url)?.groupValues?.getOrNull(1)?.let { if (isPlausibleCode(it)) return it }
        val query = runCatching { URI(url).query }.getOrNull() ?: return null
        for (pair in query.split('&')) {
            val parts = pair.split('=', limit = 2)
            val name = parts.getOrNull(0)?.lowercase() ?: continue
            if (name !in promoParams) continue
            val value = runCatching { URLDecoder.decode(parts.getOrNull(1).orEmpty(), "UTF-8") }.getOrDefault("")
                .trim()
            if (isPlausibleCode(value)) return value
        }
        return null
    }

    private fun isPlausibleCode(code: String): Boolean {
        val c = code.trim().uppercase()
        if (!bareCode.matches(c)) return false
        val hasLetter = c.any { it.isLetter() }
        val hasDigit = c.any { it.isDigit() }
        return hasLetter && (hasDigit || c.length >= 6)
    }

    // ---- Скидка -----------------------------------------------------------------

    private val percentDiscount = Regex("""(?:скидк[а-яё]*\s*(?:до\s*)?|[-−]\s?)(\d{1,3})\s?%""")
    private val rubleDiscount = Regex("""(\d[\d\s]{0,4}\d)\s?(?:₽|руб(?:лей|ля)?)\.?""")

    /** «−20 %» / «500 ₽» из текста, пустая строка если скидки нет. */
    internal fun extractDiscount(t: String): String {
        val low = t.lowercase()
        percentDiscount.find(low)?.let { return "−${it.groupValues[1]} %" }
        rubleDiscount.find(low)?.let { return "${it.groupValues[1].replace(Regex("\\s+"), "")} ₽" }
        return ""
    }

    // ---- Срок действия ----------------------------------------------------------

    private val numericDate = Regex("""до\s+(\d{1,2})[./](\d{1,2})(?:[./](\d{2,4}))?""")
    private val monthNames = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )
    private val namedDate = Regex(
        """до\s+(\d{1,2})\s+(${monthNames.joinToString("|")})(?:\s+(\d{4}))?""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Срок из «до 31.12.2026» / «до 31.12» / «до 31 декабря 2026» → эпоха 23:59 этого дня.
     * Без года — ближайшая будущая дата; прошедшие даты игнорируются (промо уже истекло).
     * [allowPast] — для посылок: просроченный срок хранения в ПВЗ тоже важен.
     */
    internal fun extractExpiry(t: String, today: LocalDate, allowPast: Boolean = false): Long? {
        val low = t.lowercase()
        numericDate.find(low)?.let { m ->
            val day = m.groupValues[1].toIntOrNull()
            val month = m.groupValues[2].toIntOrNull()
            val yearRaw = m.groupValues[3].ifBlank { null }
            val year = yearRaw?.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            if (day != null && month != null) resolveDate(day, month, year, today, allowPast)?.let { return endOfDay(it) }
        }
        namedDate.find(low)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = monthNames.indexOfFirst { it.equals(m.groupValues[2], ignoreCase = true) } + 1
            val year = m.groupValues[3].toIntOrNull()
            if (month in 1..12) resolveDate(day, month, year, today, allowPast)?.let { return endOfDay(it) }
        }
        return null
    }

    private fun resolveDate(day: Int, month: Int, year: Int?, today: LocalDate, allowPast: Boolean = false): LocalDate? {
        val y = year ?: run {
            val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
            when {
                thisYear == null -> today.year + 1
                allowPast || !thisYear.isBefore(today) -> today.year
                else -> today.year + 1
            }
        }
        return runCatching { LocalDate.of(y, month, day) }.getOrNull()
            ?.takeIf { allowPast || !it.isBefore(today) }
    }

    private fun endOfDay(d: LocalDate): Long =
        d.atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ---- Магазин по хосту -------------------------------------------------------

    /** Имя магазина для префилла; пустая строка, если хост неизвестен. */
    internal fun guessShop(host: String): String {
        val h = host.lowercase()
        return when {
            // Яндекс — все сервисы, где бывают магазины и промо
            "market.yandex" in h || "ya.market" in h -> "Яндекс Маркет"
            "lavka" in h -> "Яндекс Лавка"
            "go.yandex" in h -> "Яндекс Го"
            "delivery.yandex" in h -> "Яндекс Доставка"
            "eda.yandex" in h || "food.yandex" in h -> "Яндекс Еда"
            // Продуктовые сети
            "magnit" in h -> "Магнит"
            "perekrestok" in h -> "Перекрёсток"
            "pyaterochka" in h || h.endsWith("5ka.ru") -> "Пятёрочка"
            "lenta.com" in h -> "Лента" // lenta.ru — это новости, не магазин
            "metro-cc" in h -> "Метро"
            "samokat" in h -> "Самокат"
            "kuper" in h -> "Купер"
            "auchan" in h -> "Ашан"
            "vkusvill" in h -> "ВкусВилл"
            "dixy" in h -> "Дикси"
            "krasnoebeloe" in h -> "Красное & Белое"
            "svetofor" in h -> "Светофор"
            "fix-price" in h -> "Fix Price"
            "okey" in h -> "О'Кей"
            "nizhe" in h -> "Ниже"
            "chizhik" in h -> "Чижик"
            // Прочее
            "ozon" in h -> "Ozon"
            "wildberries" in h || h.startsWith("wb.") -> "Wildberries"
            "lamoda" in h -> "Lamoda"
            "dns-shop" in h -> "DNS"
            "mvideo" in h -> "М.Видео"
            "eldorado" in h -> "Eldorado"
            "megamarket" in h -> "Мегамаркет"
            "avito" in h -> "Авито"
            "aliexpress" in h -> "AliExpress"
            "citilink" in h -> "Ситилинк"
            "sportmaster" in h -> "Спортмастер"
            "letu" in h -> "Л'Этуаль"
            "rendezvous" in h -> "Ренессанс"
            "techport" in h -> "Технопарк"
            else -> ""
        }
    }

    // ---- Категории ссылок -------------------------------------------------------

    fun guessLinkCategory(host: String, url: String): String {
        val h = host.lowercase()
        val u = url.lowercase()
        return when {
            listOf("eda.ru", "povar", "recipe", "recept", "food", "gotovim", "kulinar", "edimdoma", "iamcook").any { it in h || it in u } -> "рецепт"
            listOf("ozon", "wildberries", "wb.ru", "market.yandex", "aliexpress", "lamoda", "dns-shop", "mvideo", "eldorado", "sbermegamarket", "megamarket", "avito").any { it in h } -> "покупка"
            listOf("afisha", "kudago", "tripadvisor", "yandex.ru/maps", "2gis", "kinopoisk", "ticketland", "kassir", "booking", "ostrovok", "aviasales").any { it in h || it in u } -> "свидание"
            listOf("tiktok", "youtube", "youtu.be", "instagram", "vk.com/clip", "t.me", "pikabu", "reddit").any { it in h || it in u } -> "мем"
            else -> "другое"
        }
    }
}
