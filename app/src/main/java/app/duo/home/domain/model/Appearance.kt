package app.duo.home.domain.model

/** Режим темы приложения. AMOLED — чистый чёрный фон для OLED-экранов. */
enum class ThemeMode {
    LIGHT,
    DARK,
    SYSTEM,
    AMOLED;

    companion object {
        fun fromKey(key: String?): ThemeMode? = entries.firstOrNull { it.name.lowercase() == key }
    }
}

/** Палитры, из которых собирается Material 3 ColorScheme (светлая и тёмная). */
enum class PaletteId(val key: String) {
    WARM_LATTE("warm_latte"),
    SAGE_FOREST("sage_forest"),
    LAVENDER_EVENING("lavender_evening"),
    SEA_BREEZE("sea_breeze"),
    NOTHING_MONO("nothing_mono"),
    HONEY_MORNING("honey_morning"),
    MINT_TEA("mint_tea"),
    CHERRY_PIE("cherry_pie"),
    CUSTOM("custom");

    companion object {
        fun fromKey(key: String?): PaletteId = entries.firstOrNull { it.key == key } ?: WARM_LATTE

        /** Палитры, которые показываем в конструкторе схемы. */
        val presets: List<PaletteId> = entries.filter { it != CUSTOM }
    }
}

/** Как выбирается иконка на рабочем столе. */
enum class IconPreference {
    AUTO,
    MANUAL;

    companion object {
        fun fromKey(key: String?): IconPreference =
            entries.firstOrNull { it.name.lowercase() == key } ?: AUTO
    }
}

/** Четыре варианта иконки — соответствуют activity-alias в AndroidManifest. */
enum class AppIconVariant(val aliasSuffix: String) {
    LIGHT("DuoIconLight"),
    DARK("DuoIconDark"),
    NOTHING("DuoIconNothing"),
    COZY("DuoIconCozy");

    val componentName: String get() = "app.duo.home.$aliasSuffix"

    companion object {
        fun fromKey(key: String?): AppIconVariant =
            entries.firstOrNull { it.name.lowercase() == key } ?: LIGHT
    }
}

/**
 * Все настройки внешнего вида. Хранятся локально в DataStore: у каждого телефона
 * свой вкус, поэтому тема не синхронизируется между устройствами.
 */
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteId: PaletteId = PaletteId.WARM_LATTE,
    val customSeedArgb: Int = 0xFFC68A5B.toInt(),
    val dynamicColor: Boolean = false,
    val nothingMode: Boolean = false,
    val iconPreference: IconPreference = IconPreference.AUTO,
    val manualIcon: AppIconVariant = AppIconVariant.LIGHT,
    val cozyBackgroundEnabled: Boolean = true,
    /** 0f..0.20f — прозрачность фонового узора. */
    val cozyBackgroundAlpha: Float = 0.08f
) {
    /** Иконка, которую нужно включить при текущих настройках. */
    fun resolveIcon(isSystemDark: Boolean): AppIconVariant = when {
        nothingMode -> AppIconVariant.NOTHING
        iconPreference == IconPreference.MANUAL -> manualIcon
        isSystemDark -> AppIconVariant.DARK
        else -> AppIconVariant.LIGHT
    }
}
