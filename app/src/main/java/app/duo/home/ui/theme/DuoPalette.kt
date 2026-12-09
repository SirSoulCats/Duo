package app.duo.home.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Уютные палитры Duo.
 *
 * Каждый пресет — это «семя» (seed = primary) и тёплый характер вторичных цветов.
 * Из семени [ThemePaletteFactory] строит полноценную Material 3 [androidx.compose.material3.ColorScheme]
 * для светлой и тёмной темы (в духе Material Color Utilities: тон/хрома, а не просто затемнение).
 *
 * Ничего не захардкожено в экранах: любая тема — это только данные.
 */
enum class DuoPalette(
    val title: String,
    val subtitle: String,
    val seed: Color,
    val secondary: Color,
    val tertiary: Color,
    /** Цвет тёплого фонового узора в светлой теме. */
    val backgroundTintLight: Color,
    /** Цвет фонового узора в тёмной теме. */
    val backgroundTintDark: Color,
) {
    WARM_LATTE(
        title = "Тёплый латте",
        subtitle = "Молоко, корица и утро вдвоём",
        seed = Color(0xFF8A5A3B),
        secondary = Color(0xFFC98B5E),
        tertiary = Color(0xFF7C6A58),
        backgroundTintLight = Color(0xFF9A6B4A),
        backgroundTintDark = Color(0xFFE6C3A5),
    ),
    SAGE_FOREST(
        title = "Шалфей и лес",
        subtitle = "Дом, где пахнет хвоей и чаем",
        seed = Color(0xFF4F6B4A),
        secondary = Color(0xFF7E9B72),
        tertiary = Color(0xFF9A7B4F),
        backgroundTintLight = Color(0xFF5C7A55),
        backgroundTintDark = Color(0xFFBBD3B0),
    ),
    LAVENDER_EVENING(
        title = "Лавровый вечер",
        subtitle = "Лаванда, плед и сериал",
        seed = Color(0xFF6C4FA0),
        secondary = Color(0xFFA98BD6),
        tertiary = Color(0xFFB0637E),
        backgroundTintLight = Color(0xFF7659AC),
        backgroundTintDark = Color(0xFFD2C2EC),
    ),
    SEA_BREEZE(
        title = "Морской бриз",
        subtitle = "Соль, ветер и дорога к морю",
        seed = Color(0xFF2F6E7E),
        secondary = Color(0xFF69A5AE),
        tertiary = Color(0xFF7E8F5A),
        backgroundTintLight = Color(0xFF397C8C),
        backgroundTintDark = Color(0xFFA9D3D9),
    ),
    TERRACOTTA(
        title = "Терракота",
        subtitle = "Глина, закат и бабушкина керамика",
        seed = Color(0xFFA9503C),
        secondary = Color(0xFFD38463),
        tertiary = Color(0xFF8C7A45),
        backgroundTintLight = Color(0xFFB25A45),
        backgroundTintDark = Color(0xFFEFB9A6),
    ),
    ROSE_MARSHMALLOW(
        title = "Розовый зефир",
        subtitle = "Нежность, ваниль и щёчки",
        seed = Color(0xFFB4466B),
        secondary = Color(0xFFE08AA8),
        tertiary = Color(0xFF9A6FA0),
        backgroundTintLight = Color(0xFFBE5275),
        backgroundTintDark = Color(0xFFF4BFD0),
    ),
    INDIGO_NIGHT(
        title = "Ночной индиго",
        subtitle = "Звёзды, тишина и тёплый свет",
        seed = Color(0xFF3A4B8C),
        secondary = Color(0xFF7A8BC6),
        tertiary = Color(0xFF8C6E9E),
        backgroundTintLight = Color(0xFF465897),
        backgroundTintDark = Color(0xFFB9C3E8),
    ),
    NOTHING_MONO(
        title = "Nothing Red / Mono",
        subtitle = "Чёрное, белое и красная точка",
        seed = Color(0xFFFF0000),
        secondary = Color(0xFF8E8E8E),
        tertiary = Color(0xFFFFFFFF),
        backgroundTintLight = Color(0xFF220000),
        backgroundTintDark = Color(0xFF5A0000),
    );

    companion object {
        fun byNameOrFallback(name: String?): DuoPalette =
            entries.firstOrNull { it.name == name } ?: WARM_LATTE
    }
}

/** «Материалы» интерфейса: два мира, переключаемые на лету. */
enum class DuoWorld {
    /** Светлая/тёмная Material 3 с уютными формами. */
    COZY,

    /** Строгий AMOLED-мир Nothing: dot-matrix, красные точки, прямые углы. */
    NOTHING,
}

/** Источник палитры для Nothing-мира (красный на чёрном, без «уютных» оттенков). */
object NothingColors {
    val black = Color(0xFF000000)
    val elevated = Color(0xFF0B0B0B)
    val card = Color(0xFF101010)
    val outline = Color(0xFF262626)
    val outlineStrong = Color(0xFF3A3A3A)
    val white = Color(0xFFFFFFFF)
    val onSurface = Color(0xFFEDEDED)
    val onSurfaceVariant = Color(0xFF9E9E9E)
    val red = Color(0xFFFF0000)
    val redDim = Color(0xFF8A0000)
    val dotGrid = Color(0xFF1A1A1A)
}
