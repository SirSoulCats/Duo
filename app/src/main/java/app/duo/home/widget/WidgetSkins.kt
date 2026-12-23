package app.duo.home.widget

/**
 * 4 скина «Универсального виджета 2.0» + ползунок прозрачности фона (20…100 %).
 *
 * Чистая логика без Android-зависимостей: цвета — ARGB `Long`, юнит-тесты гоняются на JVM.
 * Конвертация в `androidx.compose.ui.graphics.Color` — в [DuoWidget].
 */
enum class WidgetSkin(val id: String, val title: String, val blurb: String) {
    COZY(
        id = "cozy",
        title = "Cozy Material 3 Expressive",
        blurb = "Мягкие карточки 24 dp, динамические цвета обоев Material You или палитра темы Duo",
    ),
    GLASS(
        id = "glass",
        title = "Magic Glass",
        blurb = "Полупрозрачное стекло со светящейся тонкой рамкой 1 dp — сквозь фон видны обои",
    ),
    PAPER(
        id = "paper",
        title = "Warm Paper",
        blurb = "Тёплый кремовый фон #FAF6F0 с кофейно-терракотовыми акцентами",
    ),
    NOTHING(
        id = "nothing",
        title = "Nothing OS Dot-Matrix",
        blurb = "Матовый графит #141416, точечные индикаторы и акценты Nothing Red #D71921",
    ),
    ;

    companion object {
        fun byId(id: String?): WidgetSkin = entries.firstOrNull { it.id == id } ?: COZY
    }
}

/** Цвета скина в формате ARGB (Long). [glowBorder] — светящаяся рамка 1 dp (Magic Glass). */
data class WidgetSkinColors(
    val bg: Long,
    val card: Long,
    val text: Long,
    val muted: Long,
    val accent: Long,
    val signal: Long,
    val mono: Boolean,
    val radiusDp: Int,
    val glowBorder: Boolean,
)

object WidgetSkins {
    const val MIN_OPACITY = 20
    const val MAX_OPACITY = 100
    const val DEFAULT_OPACITY = 100

    fun clampOpacity(percent: Int): Int = percent.coerceIn(MIN_OPACITY, MAX_OPACITY)

    /** По умолчанию: Nothing Phone → Dot-Matrix, все остальные (Honor, Infinix, Samsung, Xiaomi, Pixel) → Cozy. */
    fun defaultSkin(isNothingDevice: Boolean): WidgetSkin =
        if (isNothingDevice) WidgetSkin.NOTHING else WidgetSkin.COZY

    /**
     * Цвета скина для текущей темы с применённой прозрачностью фона:
     * альфа ползунка накладывается только на фон ([WidgetSkinColors.bg]) —
     * карточки и текст остаются читаемыми на любых обоях.
     */
    fun colors(skin: WidgetSkin, dark: Boolean, opacityPercent: Int): WidgetSkinColors {
        val alpha = clampOpacity(opacityPercent)
        val base = when (skin) {
            WidgetSkin.COZY -> if (dark) {
                WidgetSkinColors(
                    bg = 0xFF221B17L, card = 0xFF2F2621L, text = 0xFFF5E9DDL, muted = 0xFFB7A595L,
                    accent = 0xFFE8A878L, signal = 0xFFE57373L, mono = false, radiusDp = 24, glowBorder = false,
                )
            } else {
                WidgetSkinColors(
                    bg = 0xFFFFF6ECL, card = 0xFFFFFFFFL, text = 0xFF3A2C24L, muted = 0xFF8B7568L,
                    accent = 0xFFC9825BL, signal = 0xFFD9534FL, mono = false, radiusDp = 24, glowBorder = false,
                )
            }

            WidgetSkin.GLASS -> if (dark) {
                WidgetSkinColors(
                    bg = 0xFF14141AL, card = 0x33FFFFFFL, text = 0xFFF2F2F5L, muted = 0x99FFFFFFL,
                    accent = 0xFF8AB4FFL, signal = 0xFFFF6B6BL, mono = false, radiusDp = 20, glowBorder = true,
                )
            } else {
                WidgetSkinColors(
                    bg = 0xFFF7F7FAL, card = 0x59FFFFFFL, text = 0xFF1C1C1FL, muted = 0x99000000L,
                    accent = 0xFF4C6FE0L, signal = 0xFFD9534FL, mono = false, radiusDp = 20, glowBorder = true,
                )
            }

            // Warm Paper — всегда тёплый светлый (даже в тёмной системной теме).
            WidgetSkin.PAPER -> WidgetSkinColors(
                bg = 0xFFFAF6F0L, card = 0xFFFFFFFFL, text = 0xFF3A2C24L, muted = 0xFF8B7568L,
                accent = 0xFFC9825BL, signal = 0xFFB5654AL, mono = false, radiusDp = 20, glowBorder = false,
            )

            WidgetSkin.NOTHING -> if (dark) {
                WidgetSkinColors(
                    bg = 0xFF141416L, card = 0xFF1F1F22L, text = 0xFFF4F4F4L, muted = 0xFF8C8C8CL,
                    accent = 0xFFD71921L, signal = 0xFFD71921L, mono = true, radiusDp = 14, glowBorder = false,
                )
            } else {
                WidgetSkinColors(
                    bg = 0xFFF2F2F2L, card = 0xFFFFFFFFL, text = 0xFF111111L, muted = 0xFF6E6E6EL,
                    accent = 0xFFD71921L, signal = 0xFFD71921L, mono = true, radiusDp = 14, glowBorder = false,
                )
            }
        }
        return base.copy(bg = withAlpha(base.bg, alpha))
    }

    /** ARGB-цвет с новой альфой (percent 0…100 → байт 0x00…0xFF). */
    fun withAlpha(argb: Long, percent: Int): Long {
        val a = clampOpacity(percent) * 255 / 100
        return (a.toLong() shl 24) or (argb and 0x00FFFFFFL)
    }
}
