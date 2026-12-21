package app.duo.home.core.nothing

/**
 * Световые паттерны Glyph Interface — чистая логика без Android-зависимостей (юнит-тесты).
 *
 * Nothing Phone (3a) Pro: полосы A1–A11, B1–B5, C1–C20 (см. Glyph Developer Kit).
 * C — кольцо вокруг камеры (индексы 0–19), A — боковая полоса (20–30), B — вспышка (31–35).
 */
enum class GlyphPattern {
    /** Одиночный импульс кольца — обычное уведомление. */
    PULSE,

    /** «Сердцебиение»: три мягких пульса — нежности и рисунки партнёра. */
    HEARTBEAT,

    /** Три быстрых вспышки — посылка приехала. */
    TRIPLE,

    /** Сильная вспышка всех полос — срочное «подпихивание». */
    FLASH_ALL,

    /** Двойная вспышка боковых полос — таймер готов. */
    DOUBLE,
}

object GlyphPatterns {
    /** Сколько диодов в прогресс-шкале Duo (сохраняем для всех существующих call-site). */
    const val LED_COUNT = 24

    /**
     * Паттерн для канала уведомления; `null` — не светить
     * (тихие часы, живой прогресс «В магазине» и ETA управляются отдельно).
     *
     * Строки каналов должны совпадать с [app.duo.home.notifications.DuoNotificationChannels]
     * (сознательно без импорта — чтобы файл оставался чистым для JVM-тестов).
     */
    fun patternForChannel(channelId: String): GlyphPattern? = when (channelId) {
        "duo_nudge_urgent" -> GlyphPattern.FLASH_ALL
        "duo_poke_love" -> GlyphPattern.HEARTBEAT
        "duo_poke" -> GlyphPattern.PULSE
        "duo_parcel_ready" -> GlyphPattern.TRIPLE
        "duo_timers" -> GlyphPattern.DOUBLE
        "duo_quiet", "duo_shopping_live", "duo_eta_home" -> null
        else -> GlyphPattern.PULSE
    }

    /** Прогресс в проценты (0..100) для `GlyphManager.displayProgress`. */
    fun progressPercent(progress: Int, max: Int): Int =
        if (max <= 0) 0 else (progress * 100 / max).coerceIn(0, 100)

    /** Прогресс в «светодиоды» шкалы [LED_COUNT] — для `DuoGlyphManager.setProgress`. */
    fun progressLeds(progress: Int, max: Int): Int =
        if (max <= 0) 0 else (progress * LED_COUNT / max).coerceIn(0, LED_COUNT)
}
