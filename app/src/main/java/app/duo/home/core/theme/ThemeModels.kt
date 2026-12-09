package app.duo.home.core.theme

import androidx.compose.ui.graphics.Color

/** Режим темы: светлая / тёмная / как в системе. */
enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Режим выбора иконки на рабочем столе. */
enum class IconMode { AUTO, MANUAL }

/** 4 иконки приложения. [aliasName] — имя activity-alias в манифесте. */
enum class DuoIcon(val aliasName: String, val title: String) {
    LIGHT("DuoIconLight", "Светлая"),
    DARK("DuoIconDark", "Тёмная"),
    NOTHING("DuoIconNothing", "Nothing"),
    COZY("DuoIconCozy", "Уютная"),
}

/**
 * 8 уютных пресетов палитр + свой цвет.
 * [seed] — исходный цвет, из которого генерируется гармоничная Material 3 схема.
 */
enum class CozyPalette(val title: String, val seed: Color, val description: String) {
    WARM_LATTE("Тёплый латте", Color(0xFFC58B5B), "карамель, молоко и корица"),
    SAGE_FOREST("Шалфей и лес", Color(0xFF6B8F71), "спокойная зелень и хвоя"),
    LAVENDER_EVENING("Лавандовый вечер", Color(0xFF8B7BB8), "мягкие сумерки"),
    SEA_BREEZE("Морской бриз", Color(0xFF4A90A4), "прохлада и свежесть"),
    PEACH_SUNSET("Персиковый закат", Color(0xFFE58F6B), "тёплый вечерний свет"),
    CRANBERRY_PLAID("Клюквенный плед", Color(0xFFA64B5C), "уютно, как под пледом"),
    MINT_TEA("Мятный чай", Color(0xFF5FA68A), "бодрость и лёгкость"),
    NOTHING_RED_MONO("Nothing Red/Mono", Color(0xFFFF0000), "строгое моно с красным акцентом"),
    CUSTOM("Свой цвет", Color(0xFF7D5BA6), "любой цвет на ваш вкус"),
}

/** Все настройки внешнего вида (хранятся в DataStore). */
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = false,
    /** «Стиль Nothing OS (Дизайн любимой)». */
    val nothingMode: Boolean = false,
    /** Material You — брать цвета из обоев (Android 12+). */
    val dynamicColor: Boolean = true,
    val palette: CozyPalette = CozyPalette.WARM_LATTE,
    val customSeedArgb: Int = 0xFF7D5BA6.toInt(),
    val iconMode: IconMode = IconMode.AUTO,
    val manualIcon: DuoIcon = DuoIcon.LIGHT,
    val backgroundsEnabled: Boolean = true,
    /** Прозрачность фоновых иллюстраций, 0..20 (%). */
    val backgroundOpacityPercent: Int = 8,
    /** Выставляется после первого запуска, когда определили производителя устройства. */
    val initialized: Boolean = false,
) {
    val seedColor: Color
        get() = if (palette == CozyPalette.CUSTOM) Color(customSeedArgb) else palette.seed

    companion object {
        const val MAX_BACKGROUND_OPACITY = 20
    }
}
