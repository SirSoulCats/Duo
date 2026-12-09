package app.duo.home.core.theme

import app.duo.home.domain.model.PaletteId

/**
 * Восемь продуманных уютных палитр + свой цвет.
 * Каждая палитра — это «семечко», из которого [DuoColorSchemeFactory] собирает светлую и тёмную схему.
 */
object DuoPalettes {

    fun seedOf(paletteId: PaletteId, customSeedArgb: Int): Int = when (paletteId) {
        PaletteId.WARM_LATTE -> 0xFFC68A5B.toInt()
        PaletteId.SAGE_FOREST -> 0xFF6F8F72.toInt()
        PaletteId.LAVENDER_EVENING -> 0xFF8B7AB8.toInt()
        PaletteId.SEA_BREEZE -> 0xFF4F8EA8.toInt()
        PaletteId.NOTHING_MONO -> 0xFFFF0000.toInt()
        PaletteId.HONEY_MORNING -> 0xFFD9A244.toInt()
        PaletteId.MINT_TEA -> 0xFF5FA88C.toInt()
        PaletteId.CHERRY_PIE -> 0xFFB8576B.toInt()
        PaletteId.CUSTOM -> customSeedArgb
    }
}
