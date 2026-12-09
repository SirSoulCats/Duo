package app.duo.home.domain.model

import app.duo.home.ui.theme.DuoPalette

/** Режим светлоты. AMOLED — отдельный режим, как просится на Nothing и OnePlus. */
enum class DuoThemeMode {
    LIGHT, DARK, SYSTEM, AMOLED;

    val title: String
        get() = when (this) {
            LIGHT -> "Светлая"
            DARK -> "Тёмная"
            SYSTEM -> "Как в системе"
            AMOLED -> "AMOLED-чёрная"
        }
}

/**
 * Иконка рабочего стола.
 * [AUTO] — сама подстраивается под тему: светлая тема → Light, тёмная → Dark,
 * Nothing-мир → Nothing. Остальные значения прибивают иконку вручную.
 */
enum class DuoAppIcon(val alias: String, val title: String, val hint: String) {
    AUTO(".MainActivity.Light", "Автоматически под тему", "Светлая тема — светлая иконка, тёмная — тёмная, Nothing-режим — точечная"),
    LIGHT(".MainActivity.Light", "Duo Светлая", "Тёплый домик с сердцем"),
    DARK(".MainActivity.Dark", "Duo Тёмная", "Ночник: тёплый свет в темноте"),
    NOTHING(".MainActivity.Nothing", "Duo Nothing", "Матовый чёрный, точки и красная точка"),
    COZY(".MainActivity.Cozy", "Duo Для двоих", "Две капли и сердечко");

    companion object {
        val aliases = listOf(
            ".MainActivity.Light",
            ".MainActivity.Dark",
            ".MainActivity.Nothing",
            ".MainActivity.Cozy",
        )
    }
}

/** Статус разрешения «с ограниченным доступом» для спец-сервисов. */
enum class SpecialAccessStatus {
    UNKNOWN, ALLOWED, DENIED, NOT_APPLICABLE
}
