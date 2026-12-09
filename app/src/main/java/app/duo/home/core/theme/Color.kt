package app.duo.home.core.theme

import androidx.compose.ui.graphics.Color

// Nothing OS — фирменная палитра
val NothingBlack = Color(0xFF000000)
val NothingWhite = Color(0xFFFFFFFF)
val NothingRed = Color(0xFFFF0000)
val NothingGray = Color(0xFF8A8A8A)

/**
 * Уютные пресеты (seed-цвета для генерации Material 3 схем).
 * @property seedRgb цвет в формате 0xRRGGBB — используется тестами контраста.
 */
enum class CozyPreset(val label: String, val seed: Color, val seedRgb: Int) {
    WARM_LATTE("Тёплый латте", Color(0xFFB08968), 0xB08968),
    SAGE_FOREST("Шалфей и лес", Color(0xFF6B8F71), 0x6B8F71),
    LAVENDER_EVENING("Лавандовый вечер", Color(0xFF9B8EC4), 0x9B8EC4),
    SEA_BREEZE("Морской бриз", Color(0xFF6FA8DC), 0x6FA8DC),
    PEACH_HOME("Персиковый дом", Color(0xFFE8A87C), 0xE8A87C),
    ROSE_DUSK("Розовые сумерки", Color(0xFFD4A0A7), 0xD4A0A7),
    HONEY_MORNING("Медовое утро", Color(0xFFD9A441), 0xD9A441),
    NOTHING_MONO("Nothing Red/Mono", Color(0xFF333333), 0x333333)
}
