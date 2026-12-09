package app.duo.home.core.util

import android.content.ClipboardManager
import android.content.Context
import java.net.URI

/**
 * «Умный буфер обмена»: распознаём в скопированном тексте ссылку или промокод и предлагаем сохранить в 1 тап.
 * Чтение буфера возможно только когда окно приложения в фокусе (ограничение Android 10+).
 */
object SmartClipboard {

    sealed interface Insight {
        val raw: String
        val hash: String get() = raw.hashCode().toUInt().toString(16)

        data class Link(override val raw: String, val url: String, val host: String, val category: String) : Insight
        data class Promo(override val raw: String, val code: String) : Insight
    }

    fun readText(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        if (!cm.hasPrimaryClip()) return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        return text.takeIf { it.isNotBlank() && it.length <= 2000 }
    }

    fun analyze(text: String?): Insight? {
        val t = text?.trim().orEmpty()
        if (t.isEmpty()) return null
        extractUrl(t)?.let { url ->
            val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
            return Insight.Link(raw = t, url = url, host = host, category = guessLinkCategory(host, url))
        }
        extractPromo(t)?.let { return Insight.Promo(raw = t, code = it) }
        return null
    }

    private val urlRegex = Regex("""(?i)\b((?:https?://|www\.)[^\s<>"'«»]+)""")

    private fun extractUrl(t: String): String? {
        val candidate = urlRegex.find(t)?.groupValues?.getOrNull(1)?.trimEnd('.', ',', ')', '!', '?') ?: return null
        return if (candidate.startsWith("www.", ignoreCase = true)) "https://$candidate" else candidate
    }

    private val promoKeyword = Regex("""(?:промокод|promo ?code|код|code)\s*[:\-—]?\s*([A-ZА-Я0-9][A-ZА-Я0-9\-_]{2,23})""", RegexOption.IGNORE_CASE)
    private val bareCode = Regex("""^[A-Z0-9][A-Z0-9\-_]{3,23}$""")

    private fun extractPromo(t: String): String? {
        promoKeyword.find(t)?.groupValues?.getOrNull(1)?.let { return it.uppercase() }
        if (bareCode.matches(t)) {
            val hasLetter = t.any { it.isLetter() }
            val hasDigit = t.any { it.isDigit() }
            // Чисто числовой код (например, 4-значный код приглашения или номер) промокодом не считаем.
            if (hasLetter && (hasDigit || t.length >= 6)) return t
        }
        return null
    }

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
