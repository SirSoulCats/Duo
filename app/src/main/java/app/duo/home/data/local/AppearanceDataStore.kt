package app.duo.home.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

/** Единственный DataStore приложения: настройки внешнего вида. */
val Context.duoAppearanceDataStore: DataStore<Preferences> by preferencesDataStore(name = "duo_appearance")

object AppearanceKeys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val PALETTE = stringPreferencesKey("palette")
    val CUSTOM_SEED = intPreferencesKey("custom_seed")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val NOTHING_MODE = booleanPreferencesKey("nothing_mode")
    val ICON_PREFERENCE = stringPreferencesKey("icon_preference")
    val MANUAL_ICON = stringPreferencesKey("manual_icon")
    val COZY_BACKGROUND = booleanPreferencesKey("cozy_background")
    val COZY_ALPHA = floatPreferencesKey("cozy_alpha")
}
