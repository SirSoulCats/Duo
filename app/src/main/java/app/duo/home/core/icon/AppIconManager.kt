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
 * ВАЖНО: когда alias, через который запущена текущая задача, выключается, система завершает
 * её activity (на ColorOS/MIUI это выглядит как «приложение само свернулось»). Поэтому смена
 * иконки никогда не выполняется на переднем плане: [sync] только запоминает желаемую иконку,
 * а [applyPendingIfAny] вызывается из `MainActivity.onStop()`, когда приложение уже скрыто.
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

    /** Желаемая иконка, которую применим при уходе приложения в фон. */
    @Volatile
    private var pending: DuoIcon? = null

    /** Запоминает нужную иконку (без немедленного применения). Возвращает true, если смена потребуется. */
    fun sync(settings: AppearanceSettings, systemDark: Boolean): Boolean {
        val target = resolve(settings, systemDark)
        val needsChange = target != currentIcon() || !isExplicitlyEnabled(target)
        pending = if (needsChange) target else null
        return needsChange
    }

    /** Есть ли отложенная смена иконки (для подсказки в настройках). */
    val hasPendingChange: Boolean get() = pending != null

    /** Применяет отложенную иконку. Вызывать ТОЛЬКО когда приложение не на экране. */
    fun applyPendingIfAny() {
        val target = pending ?: return
        pending = null
        runCatching { apply(target) }
    }

    private companion object {
        const val NAMESPACE = "app.duo.home"
    }
}
