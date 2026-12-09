package app.duo.home.domain.model

/**
 * Доменные модели настроек оформления Duo.
 * Движок тем: Light / Dark / System / AMOLED + тумблер Nothing OS Mode.
 */

enum class ThemeMode { LIGHT, DARK, SYSTEM, AMOLED }

enum class IconMode { AUTO, MANUAL }

/** Четыре переключаемых иконки приложения (activity-alias в AndroidManifest). */
enum class IconVariant(val alias: String) {
    LIGHT("app.duo.home.DuoIconLight"),
    DARK("app.duo.home.DuoIconDark"),
    NOTHING("app.duo.home.DuoIconNothing"),
    COZY("app.duo.home.DuoIconCozy"),
}

/** Восемь уютных пресетов палитры + свой цвет через Color Picker. */
enum class PalettePreset(val id: String, val titleRes: String, val seed: Long, val mono: Boolean = false) {
    LATTE("latte", "palette_latte", 0xFFB4552D),
    SAGE("sage", "palette_sage", 0xFF6E9455),
    LAVENDER("lavender", "palette_lavender", 0xFF7A6BB4),
    SEA("sea", "palette_sea", 0xFF4E7F92),
    NOTHING_MONO("nothing_mono", "palette_nothing_mono", 0xFFFF2B2B, mono = true),
    PEACH("peach", "palette_peach", 0xFFE08D6F),
    MINT("mint", "palette_mint", 0xFF5FA88F),
    GRAPHITE("graphite", "palette_graphite", 0xFF6F6A78);

    companion object {
        const val CUSTOM_ID = "custom"

        fun byId(id: String): PalettePreset? = entries.find { it.id == id }
    }
}

data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val paletteId: String = PalettePreset.LATTE.id,
    val customColorArgb: Long? = null,
    val dynamicColor: Boolean = false,
    val nothingMode: Boolean = false,
    val backgroundIllustrations: Boolean = true,
    val backgroundOpacity: Int = 8,
    val iconMode: IconMode = IconMode.AUTO,
    val manualIcon: IconVariant = IconVariant.LIGHT,
) {
    /** Итоговый seed-цвет для генератора схемы. */
    val seedColorArgb: Long
        get() = if (paletteId == PalettePreset.CUSTOM_ID && customColorArgb != null) {
            customColorArgb
        } else {
            PalettePreset.byId(paletteId)?.seed ?: PalettePreset.LATTE.seed
        }

    val paletteMono: Boolean
        get() = PalettePreset.byId(paletteId)?.mono == true

    companion object {
        /**
         * Стартовые настройки: на Nothing Phone сразу включаем Nothing OS стиль,
         * на остальных — уютную Material 3 тему по системной.
         */
        fun defaultFor(manufacturer: String?): ThemeSettings {
            val isNothing = manufacturer.equals("Nothing", ignoreCase = true)
            return ThemeSettings(
                mode = if (isNothing) ThemeMode.AMOLED else ThemeMode.SYSTEM,
                paletteId = if (isNothing) PalettePreset.NOTHING_MONO.id else PalettePreset.LATTE.id,
                nothingMode = isNothing,
            )
        }
    }
}
