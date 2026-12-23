package app.duo.home.core.theme

import androidx.compose.ui.graphics.Color

/** Режим темы: светлая / тёмная / как в системе. */
enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Режим выбора иконки на рабочем столе. */
enum class IconMode { AUTO, MANUAL }

/**
 * Иконки приложения. [aliasName] — имя activity-alias в манифесте, [bgArgb] — фон adaptive-иконки,
 * [figureKey] — ключ фигуры в [AnimalFigures] (для зверо-иконок).
 */
enum class DuoIcon(val aliasName: String, val title: String, val bgArgb: Long, val figureKey: String? = null) {
    LIGHT("DuoIconLight", "Светлая", 0xFFFFF4E6),
    DARK("DuoIconDark", "Тёмная", 0xFF1B1A24),
    NOTHING("DuoIconNothing", "Nothing", 0xFFFFFFFF),
    COZY("DuoIconCozy", "Уютная", 0xFFF6E3D3),
    CATS("DuoIconCats", "Два котика", 0xFFF3E9EE, "cats"),
    DUCKS("DuoIconDucks", "Уточки", 0xFFDDEFF7, "ducks"),
    BEARS("DuoIconBears", "Мишки", 0xFFF3E4CF, "bears"),
    FOXES("DuoIconFoxes", "Лисички", 0xFFFFF1E3, "foxes"),
    PENGUINS("DuoIconPenguins", "Пингвины", 0xFFDCEAF5, "penguins"),
    BUNNIES("DuoIconBunnies", "Зайчики", 0xFFEFE7F7, "bunnies"),
    OTTERS("DuoIconOtters", "Выдры", 0xFFD7EEEA, "otters"),
    WHALES("DuoIconWhales", "Киты", 0xFFDCE8F7, "whales"),
    BIRDS("DuoIconBirds", "Птички", 0xFFEAF4FF, "birds"),
    HEDGEHOGS("DuoIconHedgehogs", "Ёжики", 0xFFEDE8DA, "hedgehogs"),
    COFFEE("DuoIconCoffee", "Кофе на двоих", 0xFFF3E5D7, "coffee"),
    MOON("DuoIconMoon", "Лунная ночь", 0xFF1B1A24, "moon"),
    // пак 2 (0.6.2)
    FROGS("DuoIconFrogs", "Лягушата", 0xFFE3F2DC, "frogs"),
    PANDAS("DuoIconPandas", "Панды", 0xFFEEF0F2, "pandas"),
    KOALAS("DuoIconKoalas", "Коалы", 0xFFE8ECEF, "koalas"),
    MICE("DuoIconMice", "Мышки", 0xFFF2EAF0, "mice"),
    SHEEP("DuoIconSheep", "Овечки", 0xFFEAF1E6, "sheep"),
    OWLS("DuoIconOwls", "Совы", 0xFFF1E7DA, "owls"),
    SNOWMEN("DuoIconSnowmen", "Снеговики", 0xFFDCEBF7, "snowmen"),
    HEARTS("DuoIconHearts", "Два сердца", 0xFFFBE4E6, "hearts"),
    CACTI("DuoIconCacti", "Кактусы", 0xFFEEF3E4, "cacti"),
    DONUTS("DuoIconDonuts", "Пончики", 0xFFFBEBD9, "donuts"),
    ;

    val isAnimal: Boolean get() = figureKey != null
}

/**
 * «Зверо-темы»: палитра + фоновый узор с парой зверят + своя иконка + эмодзи для пустых состояний.
 * Выбор зверо-темы переопределяет уютную палитру и Material You (но не стиль Nothing OS).
 */
enum class AnimalTheme(
    val title: String,
    val description: String,
    val seed: Color,
    val icon: DuoIcon,
    val emoji: String,
) {
    CATS("Два котика", "пепельная роза и сливки", Color(0xFFA8788A), DuoIcon.CATS, "🐱"),
    DUCKS("Уточки", "солнечный жёлтый и вода", Color(0xFFD9A021), DuoIcon.DUCKS, "🦆"),
    BEARS("Мишки", "мёд и какао", Color(0xFFA0673F), DuoIcon.BEARS, "🐻"),
    FOXES("Лисички", "рыжий и крем", Color(0xFFD9772F), DuoIcon.FOXES, "🦊"),
    PENGUINS("Пингвины", "графит и лёд", Color(0xFF4F6D8A), DuoIcon.PENGUINS, "🐧"),
    BUNNIES("Зайчики", "лаванда и мята", Color(0xFF9A86C9), DuoIcon.BUNNIES, "🐰"),
    OTTERS("Выдры", "речная бирюза", Color(0xFF3F9A93), DuoIcon.OTTERS, "🦦"),
    WHALES("Киты", "глубокий синий", Color(0xFF3F6FB5), DuoIcon.WHALES, "🐳"),
    BIRDS("Птички", "небо и персик", Color(0xFF5E9FCB), DuoIcon.BIRDS, "🐦"),
    HEDGEHOGS("Ёжики", "лесная зелень и яблоко", Color(0xFF6F8F57), DuoIcon.HEDGEHOGS, "🦔"),
    ;

    val figureKey: String get() = icon.figureKey ?: "cats"
}

/**
 * 8 уютных пресетов палитр + свой цвет.
 * [seed] — исходный цвет, из которого генерируется гармоничная Material 3 схема.
 */
enum class CozyPalette(val title: String, val seed: Color, val description: String) {
    WARM_LATTE("Тёплый латте", Color(0xFFC58B5B), "карамель и корица"),
    SAGE_FOREST("Шалфей и лес", Color(0xFF6B8F71), "спокойная зелень и хвоя"),
    LAVENDER_EVENING("Лавандовый вечер", Color(0xFF8B7BB8), "мягкие сумерки"),
    SEA_BREEZE("Морской бриз", Color(0xFF4A90A4), "прохлада и свежесть"),
    PEACH_SUNSET("Персиковый закат", Color(0xFFE58F6B), "тёплый вечерний свет"),
    CRANBERRY_PLAID("Клюквенный плед", Color(0xFFA64B5C), "уютно, как под пледом"),
    MINT_TEA("Мятный чай", Color(0xFF5FA68A), "бодрость и лёгкость"),
    NOTHING_RED_MONO("Nothing Red/Mono", Color(0xFFD71921), "моно и красный акцент"),
    CUSTOM("Свой цвет", Color(0xFF7D5BA6), "любой цвет на ваш вкус"),
}

/** Все настройки внешнего вида (хранятся в DataStore). */
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = false,
    /** «Стиль Nothing OS (Дизайн любимой)». */
    val nothingMode: Boolean = false,
    /**
     * Уровень контраста динамической (Material You) палитры (P3-15): 0f — стандартный,
     * 0.5f — повышенный, 1f — высокий. Работает только когда включён Material You.
     */
    val contrastLevel: Float = 0f,
    /** Material You — брать цвета из обоев (Android 12+). */
    val dynamicColor: Boolean = true,
    val palette: CozyPalette = CozyPalette.WARM_LATTE,
    val customSeedArgb: Int = 0xFF7D5BA6.toInt(),
    val iconMode: IconMode = IconMode.AUTO,
    val manualIcon: DuoIcon = DuoIcon.LIGHT,
    val backgroundsEnabled: Boolean = true,
    /** Прозрачность фоновых иллюстраций, 0..20 (%). */
    val backgroundOpacityPercent: Int = 8,
    /** Выбранная зверо-тема (null — обычная уютная палитра / Material You). */
    val animalTheme: AnimalTheme? = null,
    /** Выставляется после первого запуска, когда определили производителя устройства. */
    val initialized: Boolean = false,
) {
    val seedColor: Color
        get() = animalTheme?.seed ?: if (palette == CozyPalette.CUSTOM) Color(customSeedArgb) else palette.seed

    /** Активна ли зверо-тема (в стиле Nothing OS она не применяется). */
    val activeAnimalTheme: AnimalTheme? get() = if (nothingMode) null else animalTheme

    companion object {
        const val MAX_BACKGROUND_OPACITY = 20
    }
}
