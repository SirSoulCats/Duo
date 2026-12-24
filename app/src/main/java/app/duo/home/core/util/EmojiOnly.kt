package app.duo.home.core.util

/**
 * Фильтр поля «Свой эмодзи» (Б2, фидбек 24.12.2026): ввод принимает **только эмодзи** —
 * текст, цифры и прочий набор отбрасываются по мере ввода, в поле не попадает ничего,
 * кроме валидной пиктограммы (или её последовательности: ZWJ, skin tone, флаг, keycap).
 */
object EmojiOnly {

    /**
     * Оставляет из [input] только код-поинты эмодзи; всё остальное удаляет.
     * Цифры сохраняются только как начало keycap-последовательности («1️⃣»),
     * чтобы введённые «123» не проходили в поле.
     */
    fun filter(input: String): String {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val width = Character.charCount(cp)
            val next = if (i + width < input.length) input.codePointAt(i + width) else -1
            if (isEmoji(cp, next)) out.appendCodePoint(cp)
            i += width
        }
        return out.toString()
    }

    private fun isEmoji(cp: Int, next: Int): Boolean = when {
        // Составные последовательности: ZWJ, variation selector, ключ-эмодзи.
        cp == 0x200D || cp == 0xFE0F || cp == 0x20E3 -> true
        // Основные блоки пиктограмм: эмодзи, флаги, скин-тоны (1F300–1FAFF внутри).
        cp in 0x1F000..0x1FAFF -> true
        // Misc symbols + dingbats: ☀️ ❤️ ✅ ❌ ⬜❄ и т. п.
        cp in 0x2600..0x27BF -> true
        // Misc symbols and arrows: ⭐ ⬛ ➕ ➖ …
        cp in 0x2B00..0x2BFF -> true
        // Стрелки и геометрия: ← ↑ ⬟ ▶ …
        cp in 0x2190..0x21FF -> true
        cp in 0x2300..0x23FF -> true
        cp in 0x25AA..0x25FF -> true
        // © ® ™ — часто используются как иконки.
        cp == 0x00A9 || cp == 0x00AE || cp == 0x2122 -> true
        // Keycap: цифра только в связке «цифра + FE0F/20E3» (1️⃣, 9️⃣).
        cp in 0x30..0x39 && (next == 0xFE0F || next == 0x20E3) -> true
        else -> false
    }
}
