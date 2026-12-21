@file:OptIn(ExperimentalTextApi::class)

package app.duo.home.core.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.duo.home.R

/**
 * Шрифты Duo (все — SIL Open Font License, с кириллицей; лицензии в docs/licenses/):
 *
 * • **Geist** (Vercel) — основной текстовый шрифт обоих режимов, геометрический гротеск
 *   в духе Nothing OS 5 (там он стал системным); вариативный `wght` 400–700.
 * • **Handjet** (Rosetta) — вариативный пиксельно-точечный шрифт для заголовков Nothing-режима
 *   в духе «Ndot». Оси: `ELGR` (шаг сетки элементов) и `ELSH` (форма элемента: 6 ≈ круглая точка).
 * • **JetBrains Mono** — моноширинный для подписей, капс-меток и цифр (виджеты/плитки).
 *
 * Фирменные Ndot 57 / NType 82 принадлежат Nothing и не распространяются под открытой лицензией,
 * поэтому в репозитории их нет; при желании их файлы можно положить в `res/font/` и заменить семейства ниже.
 */
object DuoFonts {
    /** Основной текстовый шрифт (Geist, Nothing OS 5; docs/licenses/Geist-OFL.txt). */
    val Geist: FontFamily = FontFamily(
        Font(R.font.geist, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.geist, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.geist, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.geist, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

    private val dotSettings = FontVariation.Settings(
        FontVariation.weight(600),
        FontVariation.Setting("ELGR", 2f),
        FontVariation.Setting("ELSH", 6f),
    )

    private val dotSettingsBold = FontVariation.Settings(
        FontVariation.weight(700),
        FontVariation.Setting("ELGR", 2f),
        FontVariation.Setting("ELSH", 6f),
    )

    /** Точечный заголовочный шрифт. */
    val NothingDot: FontFamily = FontFamily(
        Font(R.font.handjet, weight = FontWeight.SemiBold, variationSettings = dotSettings),
        Font(R.font.handjet, weight = FontWeight.Bold, variationSettings = dotSettingsBold),
    )

    /** Моноширинный для подписей и цифр. */
    val NothingMono: FontFamily = FontFamily(
        Font(R.font.jetbrains_mono, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.jetbrains_mono, weight = FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.jetbrains_mono, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.jetbrains_mono, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )
}
