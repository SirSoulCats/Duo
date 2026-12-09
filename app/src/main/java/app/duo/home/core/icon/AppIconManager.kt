package app.duo.home.core.icon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.duo.home.core.theme.AppearanceSettings
import app.duo.home.core.theme.DuoIcon
import app.duo.home.core.theme.IconMode
import app.duo.home.core.theme.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Переключение иконки на рабочем столе через `activity-alias`.
 *
 * Все alias-ы (4 базовых + пак зверо-иконок) объявлены в манифесте внутри namespace `app.duo.home`; в debug-сборке
 * packageName = `app.duo.home.debug`, но имя класса alias-а остаётся `app.duo.home.DuoIconX`.
 */
@Singleton
class AppIconManager @Inject constructor(@ApplicationContext private val context: Context) {

    private val pm: PackageManager get() = context.packageManager

    private fun component(icon: DuoIcon) = ComponentName(context.packageName, "$NAMESPACE.${icon.aliasName}")

    /** Какая иконка включена сейчас (по состоянию компонентов). */
    fun currentIcon(): DuoIcon {
        DuoIcon.entries.forEach { icon ->
            val state = pm.getComponentEnabledSetting(component(icon))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return icon
        }
        // Ничего явно не включено — значит, работает значение из манифеста (Light).
        return DuoIcon.entries.firstOrNull { icon ->
            pm.getComponentEnabledSetting(component(icon)) == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == DuoIcon.LIGHT
        } ?: DuoIcon.LIGHT
    }

    /** Применяет иконку: сначала включаем новую, затем выключаем остальные — иконка не «мигает» на столе. */
    fun apply(icon: DuoIcon) {
        if (currentIcon() == icon && isExplicitlyEnabled(icon)) return
        pm.setComponentEnabledSetting(
            component(icon),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        DuoIcon.entries.filter { it != icon }.forEach { other ->
            pm.setComponentEnabledSetting(
                component(other),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    private fun isExplicitlyEnabled(icon: DuoIcon): Boolean =
        pm.getComponentEnabledSetting(component(icon)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    /** Иконка, соответствующая настройкам (учитывает авто-режим и системную тёмную тему). */
    fun resolve(settings: AppearanceSettings, systemDark: Boolean): DuoIcon = when (settings.iconMode) {
        IconMode.MANUAL -> settings.manualIcon
        IconMode.AUTO -> {
            val dark = when (settings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }
            when {
                settings.nothingMode -> DuoIcon.NOTHING
                settings.animalTheme != null -> settings.animalTheme.icon
                dark -> DuoIcon.DARK
                else -> DuoIcon.LIGHT
            }
        }
    }

    fun sync(settings: AppearanceSettings, systemDark: Boolean) = apply(resolve(settings, systemDark))

    private companion object {
        const val NAMESPACE = "app.duo.home"
    }
}
