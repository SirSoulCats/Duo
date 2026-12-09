package app.duo.home.core.icons

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.duo.home.domain.model.AppIconVariant
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Переключение иконки приложения через activity-alias.
 *
 * Порядок важен: сначала включаем нужный alias, только потом гасим остальные —
 * иначе на некоторых лаунчерах приложение на мгновение «пропадает» из меню.
 */
@Singleton
class AppIconManager @Inject constructor(
    @ApplicationContext context: Context
) {
    private val appContext = context.applicationContext

    fun enabledVariant(): AppIconVariant? = AppIconVariant.entries.firstOrNull { variant ->
        componentState(variant) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    private fun componentState(variant: AppIconVariant): Int = runCatching {
        appContext.packageManager.getComponentEnabledSetting(componentOf(variant))
    }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

    private fun componentOf(variant: AppIconVariant) =
        ComponentName(appContext.packageName, variant.componentName)

    /** @return true, если иконка действительно переключилась. */
    suspend fun apply(variant: AppIconVariant): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val pm = appContext.packageManager
            pm.setComponentEnabledSetting(
                componentOf(variant),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            AppIconVariant.entries
                .filter { it != variant }
                .forEach { other ->
                    val component = componentOf(other)
                    if (pm.getComponentEnabledSetting(component) !=
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    ) {
                        pm.setComponentEnabledSetting(
                            component,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            true
        }.getOrDefault(false)
    }
}
