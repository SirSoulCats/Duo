package app.duo.home.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.duo.home.domain.model.DuoAppIcon
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Меняет иконку приложения на рабочем столе через `activity-alias`.
 *
 * Как это работает в Android: у каждого aliase есть свой `<intent-filter>` MAIN/LAUNCHER
 * и своя иконка. Включая/выключая компоненты, мы получаем ровно один ярлык с нужной
 * иконкой — без переустановки APK и без перезапуска лаунчера (он получает broadcast).
 *
 * Важные детали:
 *  * Сначала включаем НОВЫЙ alias, потом выключаем старые — иначе ярлык на секунду исчезает.
 *  * На некоторых лаунчерах (в т.ч. Nothing Launcher) ярлык перерисовывается не сразу:
 *    после смены показываем пользователю подсказку «если иконка не обновилась — перезапустите лаунчер».
 *  * `<monochrome>`-слой в adaptive-icon даёт автоматическую перекраску системой
 *    (Material You themed icons, Nothing Icon Pack) — в коде для этого ничего делать не нужно.
 */
@Singleton
class AppIconManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val pm: PackageManager get() = context.packageManager
    private val packageName: String get() = context.packageName

    /** Какая иконка включена сейчас (по факту, а не по настройкам). */
    fun currentIcon(): DuoAppIcon? {
        val enabled = DuoAppIcon.aliases.filter { alias ->
            pm.getComponentEnabledSetting(ComponentName(packageName, packageName + alias)) !=
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        return when (enabled.firstOrNull()) {
            ".MainActivity.Light" -> DuoAppIcon.LIGHT
            ".MainActivity.Dark" -> DuoAppIcon.DARK
            ".MainActivity.Nothing" -> DuoAppIcon.NOTHING
            ".MainActivity.Cozy" -> DuoAppIcon.COAZY
            else -> null
        }
    }

    /**
     * Применяет иконку. [auto] разрешается вызывающей стороной в конкретную,
     * чтобы в UI не было расхождений «авто → что именно».
     *
     * @return true, если что-то поменялось (нужно показать подсказку про лаунчер).
     */
    suspend fun apply(icon: DuoAppIcon): Boolean = withContext(Dispatchers.Default) {
        val targetAlias = when (icon) {
            DuoAppIcon.AUTO -> DuoAppIcon.LIGHT.alias
            else -> icon.alias
        }
        val alreadyEnabled = pm.getComponentEnabledSetting(
            ComponentName(packageName, packageName + targetAlias)
        ) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        val othersToDisable = DuoAppIcon.aliases.filter { it != targetAlias }
        val allOthersDisabled = othersToDisable.all { alias ->
            pm.getComponentEnabledSetting(ComponentName(packageName, packageName + alias)) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        if (alreadyEnabled && allOthersDisabled) return@withContext false

        // 1) Включаем целевой alias (если выключен).
        pm.setComponentEnabledSetting(
            ComponentName(packageName, packageName + targetAlias),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        // 2) Гасим остальные.
        othersToDisable.forEach { alias ->
            pm.setComponentEnabledSetting(
                ComponentName(packageName, packageName + alias),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        true
    }

    /**
     * Для Android 13+ система сама умеет брать `<monochrome>`, но некоторые лаунчеры
     * кэшируют иконку агрессивно. Возвращаем подсказку, которую покажем в Snackbar.
     */
    fun launcherHint(): String? = when {
        Build.VERSION.SDK_INT >= 33 -> null
        else -> "Если иконка не обновилась сразу — сверните и снова откройте список приложений."
    }
}
