package app.duo.home.core.icon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.duo.home.domain.model.IconMode
import app.duo.home.domain.model.IconVariant
import app.duo.home.domain.model.ThemeMode
import app.duo.home.domain.model.ThemeSettings

/**
 * Программная смена иконки на рабочем столе через activity-alias
 * (4 варианта: Light / Dark / Nothing / Cozy) + слой monochrome
 * в каждом adaptive-icon для системных тематических иконок Android 13+.
 */
object AppIconManager {

    /** Какая иконка включена по умолчанию (совпадает с AndroidManifest). */
    private val DEFAULT_ENABLED = IconVariant.LIGHT

    /** Авто-режим: иконка следует за выбранной темой оформления. */
    fun resolveAutoIcon(settings: ThemeSettings, systemDark: Boolean): IconVariant = when {
        settings.nothingMode -> IconVariant.NOTHING
        settings.mode == ThemeMode.LIGHT -> IconVariant.LIGHT
        settings.mode == ThemeMode.DARK || settings.mode == ThemeMode.AMOLED -> IconVariant.DARK
        else -> if (systemDark) IconVariant.DARK else IconVariant.LIGHT
    }

    fun activeIcon(settings: ThemeSettings, systemDark: Boolean): IconVariant =
        if (settings.iconMode == IconMode.MANUAL) settings.manualIcon
        else resolveAutoIcon(settings, systemDark)

    /**
     * Включает нужный activity-alias и выключает остальные.
     * Сначала включаем целевой, чтобы иконка на рабочем столе не пропала.
     */
    fun apply(context: Context, variant: IconVariant) {
        val pm = context.packageManager
        setAlias(pm, context, variant, enabled = true)
        IconVariant.entries
            .filter { it != variant }
            .forEach { setAlias(pm, context, it, enabled = false) }
    }

    private fun setAlias(pm: PackageManager, context: Context, variant: IconVariant, enabled: Boolean) {
        val component = ComponentName(context, variant.alias)
        val desired = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        if (!isInState(pm, component, variant, enabled)) {
            pm.setComponentEnabledSetting(
                component,
                desired,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    private fun isInState(
        pm: PackageManager,
        component: ComponentName,
        variant: IconVariant,
        enabled: Boolean,
    ): Boolean {
        return when (pm.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> enabled
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> !enabled
            // DEFAULT: из манифеста включён только DEFAULT_ENABLED
            else -> enabled == (variant == DEFAULT_ENABLED)
        }
    }
}
