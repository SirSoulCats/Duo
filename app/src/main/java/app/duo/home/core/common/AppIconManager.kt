package app.duo.home.core.common

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.duo.home.core.datastore.AppIconChoice
import app.duo.home.core.theme.ThemeMode

/**
 * Переключает иконку приложения на рабочем столе через activity-alias.
 * Все 4 алиаса объявлены в AndroidManifest.xml, включён всегда ровно один.
 */
class AppIconManager(private val context: Context) {

    private val allAliases = listOf(
        ALIAS_LIGHT,
        ALIAS_DARK,
        ALIAS_NOTHING,
        ALIAS_COZY
    )

    fun apply(choice: AppIconChoice, themeMode: ThemeMode, nothingMode: Boolean, systemDark: Boolean) {
        setEnabledAlias(resolveAlias(choice, themeMode, nothingMode, systemDark))
    }

    private fun setEnabledAlias(target: String) {
        val pm = context.packageManager
        val pkg = context.packageName
        // Сначала включаем нужный, затем выключаем остальные: иначе лаунчер
        // на миг останется без иконки.
        pm.setComponentEnabledSetting(
            ComponentName(pkg, target),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        allAliases.filter { it != target }.forEach { alias ->
            pm.setComponentEnabledSetting(
                ComponentName(pkg, alias),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    fun currentAlias(): String? {
        val pm = context.packageManager
        val pkg = context.packageName
        return allAliases.firstOrNull { alias ->
            pm.getComponentEnabledSetting(ComponentName(pkg, alias)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
    }

    companion object {
        /**
         * Какая иконка должна быть включена. Чистая функция — покрыта unit-тестом.
         * Авто-режим: Nothing Mode → иконка Nothing, иначе светлая/тёмная под тему.
         */
        fun resolveAlias(
            choice: AppIconChoice,
            themeMode: ThemeMode,
            nothingMode: Boolean,
            systemDark: Boolean
        ): String = when (choice) {
            AppIconChoice.AUTO -> when {
                nothingMode -> ALIAS_NOTHING
                themeMode == ThemeMode.LIGHT -> ALIAS_LIGHT
                themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED -> ALIAS_DARK
                systemDark -> ALIAS_DARK
                else -> ALIAS_LIGHT
            }
            AppIconChoice.LIGHT -> ALIAS_LIGHT
            AppIconChoice.DARK -> ALIAS_DARK
            AppIconChoice.NOTHING -> ALIAS_NOTHING
            AppIconChoice.COZY -> ALIAS_COZY
        }

        const val ALIAS_LIGHT = "app.duo.home.DuoIconLight"
        const val ALIAS_DARK = "app.duo.home.DuoIconDark"
        const val ALIAS_NOTHING = "app.duo.home.DuoIconNothing"
        const val ALIAS_COZY = "app.duo.home.DuoIconCozy"
    }
}
