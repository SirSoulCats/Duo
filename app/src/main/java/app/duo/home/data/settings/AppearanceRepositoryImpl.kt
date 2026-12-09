package app.duo.home.data.settings

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.duo.home.domain.model.DuoAppIcon
import app.duo.home.domain.model.DuoThemeMode
import app.duo.home.domain.repository.AppearanceRepository
import app.duo.home.ui.theme.DuoPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * DataStore Preferences — единственный источник истины для внешнего вида.
 *
 * Почему не Firestore: тема должна применяться мгновенно и без сети.
 * Между устройствами настройки мира синхронизируются отдельно, мягко (last-write-wins).
 */
@Singleton
class AppearanceRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : AppearanceRepository {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PALETTE = stringPreferencesKey("palette")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val CUSTOM_SEED = intPreferencesKey("custom_seed")
        val NOTHING_MODE = booleanPreferencesKey("nothing_mode")
        val APP_ICON = stringPreferencesKey("app_icon")
        val PATTERN_ENABLED = booleanPreferencesKey("pattern_enabled")
        val PATTERN_OPACITY = intPreferencesKey("pattern_opacity")
        val FIRST_RUN = booleanPreferencesKey("first_run_done")
        val MANUFACTURER = stringPreferencesKey("manufacturer")
    }

    override val settings: Flow<AppearanceSettings> = dataStore.data.map { prefs ->
        val mode = prefs[Keys.THEME_MODE]?.let { name ->
            runCatching { DuoThemeMode.valueOf(name) }.getOrNull()
        } ?: DuoThemeMode.SYSTEM
        val paletteName = prefs[Keys.PALETTE]
        val palette = when {
            paletteName == null -> DuoPalette.WARM_LATTE
            paletteName == "NONE" -> null
            else -> runCatching { DuoPalette.valueOf(paletteName) }.getOrNull()
        }
        AppearanceSettings(
            themeMode = mode,
            palette = palette,
            useDynamicColor = prefs[Keys.DYNAMIC] ?: false,
            customSeed = prefs[Keys.CUSTOM_SEED]?.let { Color(it) },
            nothingMode = prefs[Keys.NOTHING_MODE] ?: false,
            appIcon = prefs[Keys.APP_ICON]?.let { name ->
                runCatching { DuoAppIcon.valueOf(name) }.getOrNull()
            } ?: DuoAppIcon.AUTO,
            patternEnabled = prefs[Keys.PATTERN_ENABLED] ?: true,
            patternOpacity = prefs[Keys.PATTERN_OPACITY] ?: 8,
            firstRunDone = prefs[Keys.FIRST_RUN] ?: false,
        )
    }

    override suspend fun current(): AppearanceSettings = settings.first()

    override suspend fun setThemeMode(mode: DuoThemeMode) = put(Keys.THEME_MODE, mode.name)

    override suspend fun setPalette(palette: DuoPalette?) =
        put(Keys.PALETTE, palette?.name ?: "NONE")

    override suspend fun setDynamicColor(enabled: Boolean) = put(Keys.DYNAMIC, enabled)

    override suspend fun setCustomSeed(argb: Int?) {
        dataStore.edit { prefs ->
            if (argb == null) prefs.remove(Keys.CUSTOM_SEED) else prefs[Keys.CUSTOM_SEED] = argb
            // Свой цвет и пресет взаимоисключающие: пользователь выбрал конкретный оттенок.
            if (argb != null) prefs.remove(Keys.PALETTE)
        }
    }

    override suspend fun setNothingMode(enabled: Boolean) = put(Keys.NOTHING_MODE, enabled)

    override suspend fun setAppIcon(icon: DuoAppIcon) = put(Keys.APP_ICON, icon.name)

    override suspend fun setPatternEnabled(enabled: Boolean) = put(Keys.PATTERN_ENABLED, enabled)

    override suspend fun setPatternOpacity(percent: Int) =
        put(Keys.PATTERN_OPACITY, percent.coerceIn(0, 20))

    override suspend fun markFirstRunDone(manufacturer: String) {
        dataStore.edit { prefs ->
            prefs[Keys.FIRST_RUN] = true
            prefs[Keys.MANUFACTURER] = manufacturer
        }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    companion object {
        /** Имя файла DataStore с настройками внешнего вида. */
        const val FILE_NAME = "duo_appearance"

        /** Первый запуск: на Nothing Phone включаем её мир по умолчанию. */
        fun defaultsFor(manufacturer: String): AppearanceSettings =
            if (manufacturer.equals("Nothing", ignoreCase = true)) {
                AppearanceSettings.NothingDefault
            } else {
                AppearanceSettings.Default.copy(palette = DuoPalette.WARM_LATTE)
            }

        fun isNothingDevice(context: Context): Boolean =
            android.os.Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
                android.os.Build.BRAND.equals("Nothing", ignoreCase = true)
    }
}
