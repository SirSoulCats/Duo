package app.duo.home.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.duo.home.core.theme.AnimalTheme
import app.duo.home.core.theme.AppearanceSettings
import app.duo.home.core.theme.CozyPalette
import app.duo.home.core.theme.DuoIcon
import app.duo.home.core.theme.IconMode
import app.duo.home.core.theme.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appearanceDataStore: DataStore<Preferences> by preferencesDataStore(name = "appearance")

/** Хранилище настроек внешнего вида (локально, на каждом устройстве своё). */
@Singleton
class AppearancePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED = booleanPreferencesKey("amoled_black")
        val NOTHING_MODE = booleanPreferencesKey("nothing_mode")
        val CONTRAST = intPreferencesKey("contrast_level")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val PALETTE = stringPreferencesKey("palette")
        val CUSTOM_SEED = intPreferencesKey("custom_seed_argb")
        val ICON_MODE = stringPreferencesKey("icon_mode")
        val MANUAL_ICON = stringPreferencesKey("manual_icon")
        val BACKGROUNDS = booleanPreferencesKey("backgrounds_enabled")
        val BG_OPACITY = intPreferencesKey("background_opacity")
        val INITIALIZED = booleanPreferencesKey("initialized")
        val ANIMAL_THEME = stringPreferencesKey("animal_theme")
    }

    val settings: Flow<AppearanceSettings> = context.appearanceDataStore.data.map { p ->
        val defaults = AppearanceSettings()
        AppearanceSettings(
            themeMode = p[Keys.THEME_MODE].toEnum(defaults.themeMode),
            amoledBlack = p[Keys.AMOLED] ?: defaults.amoledBlack,
            nothingMode = p[Keys.NOTHING_MODE] ?: defaults.nothingMode,
            contrastLevel = (p[Keys.CONTRAST] ?: 0).coerceIn(0, 2) * 0.5f,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: defaults.dynamicColor,
            palette = p[Keys.PALETTE].toEnum(defaults.palette),
            customSeedArgb = p[Keys.CUSTOM_SEED] ?: defaults.customSeedArgb,
            iconMode = p[Keys.ICON_MODE].toEnum(defaults.iconMode),
            manualIcon = p[Keys.MANUAL_ICON].toEnum(defaults.manualIcon),
            backgroundsEnabled = p[Keys.BACKGROUNDS] ?: defaults.backgroundsEnabled,
            backgroundOpacityPercent = (p[Keys.BG_OPACITY] ?: defaults.backgroundOpacityPercent)
                .coerceIn(0, AppearanceSettings.MAX_BACKGROUND_OPACITY),
            initialized = p[Keys.INITIALIZED] ?: false,
            animalTheme = p[Keys.ANIMAL_THEME]?.toEnumOrNull<AnimalTheme>(),
        )
    }

    suspend fun current(): AppearanceSettings = settings.first()

    suspend fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        context.appearanceDataStore.edit { p ->
            val old = readFrom(p)
            val new = transform(old)
            p[Keys.THEME_MODE] = new.themeMode.name
            p[Keys.AMOLED] = new.amoledBlack
            p[Keys.NOTHING_MODE] = new.nothingMode
            p[Keys.CONTRAST] = (new.contrastLevel * 2f).toInt().coerceIn(0, 2)
            p[Keys.DYNAMIC_COLOR] = new.dynamicColor
            p[Keys.PALETTE] = new.palette.name
            p[Keys.CUSTOM_SEED] = new.customSeedArgb
            p[Keys.ICON_MODE] = new.iconMode.name
            p[Keys.MANUAL_ICON] = new.manualIcon.name
            p[Keys.BACKGROUNDS] = new.backgroundsEnabled
            p[Keys.BG_OPACITY] = new.backgroundOpacityPercent.coerceIn(0, AppearanceSettings.MAX_BACKGROUND_OPACITY)
            p[Keys.INITIALIZED] = new.initialized
            p[Keys.ANIMAL_THEME] = new.animalTheme?.name ?: ""
        }
    }

    private fun readFrom(p: Preferences): AppearanceSettings {
        val d = AppearanceSettings()
        return AppearanceSettings(
            themeMode = p[Keys.THEME_MODE].toEnum(d.themeMode),
            amoledBlack = p[Keys.AMOLED] ?: d.amoledBlack,
            nothingMode = p[Keys.NOTHING_MODE] ?: d.nothingMode,
            contrastLevel = (p[Keys.CONTRAST] ?: 0).coerceIn(0, 2) * 0.5f,
            dynamicColor = p[Keys.DYNAMIC_COLOR] ?: d.dynamicColor,
            palette = p[Keys.PALETTE].toEnum(d.palette),
            customSeedArgb = p[Keys.CUSTOM_SEED] ?: d.customSeedArgb,
            iconMode = p[Keys.ICON_MODE].toEnum(d.iconMode),
            manualIcon = p[Keys.MANUAL_ICON].toEnum(d.manualIcon),
            backgroundsEnabled = p[Keys.BACKGROUNDS] ?: d.backgroundsEnabled,
            backgroundOpacityPercent = p[Keys.BG_OPACITY] ?: d.backgroundOpacityPercent,
            initialized = p[Keys.INITIALIZED] ?: false,
            animalTheme = p[Keys.ANIMAL_THEME]?.toEnumOrNull<AnimalTheme>(),
        )
    }

    private inline fun <reified T : Enum<T>> String.toEnumOrNull(): T? =
        enumValues<T>().firstOrNull { it.name == this }

    private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
        this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
}
