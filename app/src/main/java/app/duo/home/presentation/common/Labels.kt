package app.duo.home.presentation.common

import app.duo.home.domain.model.AppIconVariant
import app.duo.home.domain.model.PaletteId
import app.duo.home.domain.model.ThemeMode
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Человеческие подписи для всех перечислений — всегда по-русски. */
object Labels {

    fun themeMode(mode: ThemeMode): String = when (mode) {
        ThemeMode.LIGHT -> "Светлая"
        ThemeMode.DARK -> "Тёмная"
        ThemeMode.SYSTEM -> "Как в системе"
        ThemeMode.AMOLED -> "AMOLED"
    }

    fun palette(id: PaletteId): String = when (id) {
        PaletteId.WARM_LATTE -> "Тёплый латте"
        PaletteId.SAGE_FOREST -> "Шалфей и лес"
        PaletteId.LAVENDER_EVENING -> "Лавандовый вечер"
        PaletteId.SEA_BREEZE -> "Морской бриз"
        PaletteId.NOTHING_MONO -> "Nothing Red / Mono"
        PaletteId.HONEY_MORNING -> "Утренний мёд"
        PaletteId.MINT_TEA -> "Мятный чай"
        PaletteId.CHERRY_PIE -> "Вишнёвый пирог"
        PaletteId.CUSTOM -> "Свой цвет"
    }

    fun icon(variant: AppIconVariant): String = when (variant) {
        AppIconVariant.LIGHT -> "Светлая"
        AppIconVariant.DARK -> "Тёмная"
        AppIconVariant.NOTHING -> "Nothing"
        AppIconVariant.COZY -> "Парная"
    }

    fun greeting(hour: Int = LocalTime.now().hour): String = when {
        hour in 5..11 -> "Доброе утро"
        hour in 12..17 -> "Добрый день"
        hour in 18..22 -> "Добрый вечер"
        else -> "Тихой ночи"
    }

    fun relativeTime(epochMillis: Long, now: Long = System.currentTimeMillis()): String {
        if (epochMillis <= 0L) return "ещё не подключалось"
        val minutes = ((now - epochMillis) / 60_000L).coerceAtLeast(0L)
        return when {
            minutes < 1 -> "только что"
            minutes < 60 -> "$minutes мин назад"
            minutes < 60 * 24 -> "${minutes / 60} ч назад"
            else -> "${minutes / (60 * 24)} дн назад"
        }
    }

    fun shortDateTime(epochMillis: Long): String {
        if (epochMillis <= 0L) return "—"
        val dateTime = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        return "%02d.%02d.%d".format(dateTime.dayOfMonth, dateTime.monthValue, dateTime.year)
    }
}
