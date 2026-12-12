package app.duo.home.widget

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.widgetDataStore: DataStore<Preferences> by preferencesDataStore(name = "widget_config")

/** Настройки «Универсального виджета 2.0»: скин + прозрачность фона. Общие для всех экземпляров. */
data class WidgetConfig(
    /** null — ещё не выбирали: применяется скин по умолчанию (Nothing → Dot-Matrix, остальные → Cozy). */
    val skinId: String? = null,
    val opacityPercent: Int = WidgetSkins.DEFAULT_OPACITY,
)

@Singleton
class WidgetPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val SKIN = stringPreferencesKey("widget_skin")
        val OPACITY = intPreferencesKey("widget_opacity")
    }

    val config: Flow<WidgetConfig> = context.widgetDataStore.data.map { prefs ->
        WidgetConfig(
            skinId = prefs[Keys.SKIN],
            opacityPercent = WidgetSkins.clampOpacity(prefs[Keys.OPACITY] ?: WidgetSkins.DEFAULT_OPACITY),
        )
    }

    suspend fun current(): WidgetConfig = config.first()

    suspend fun setSkin(skin: WidgetSkin) {
        context.widgetDataStore.edit { it[Keys.SKIN] = skin.id }
    }

    suspend fun setOpacity(percent: Int) {
        context.widgetDataStore.edit { it[Keys.OPACITY] = WidgetSkins.clampOpacity(percent) }
    }
}
