package app.duo.home.data.settings

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.duo.home.domain.model.IconMode
import app.duo.home.domain.model.IconVariant
import app.duo.home.domain.model.PalettePreset
import app.duo.home.domain.model.ThemeMode
import app.duo.home.domain.model.ThemeSettings
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.duoDataStore: DataStore<Preferences> by preferencesDataStore(name = "duo_settings")

/**
 * Все локальные настройки Duo (offline-first).
 * При самом первом запуске тема определяется по производителю устройства:
 * Nothing Phone → Nothing OS Style, остальные → Standard Cozy Material 3.
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val context: Context,
) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PALETTE_ID = stringPreferencesKey("palette_id")
        val CUSTOM_COLOR = longPreferencesKey("custom_color")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val NOTHING_MODE = booleanPreferencesKey("nothing_mode")
        val BG_ENABLED = booleanPreferencesKey("bg_enabled")
        val BG_OPACITY = intPreferencesKey("bg_opacity")
        val ICON_MODE = stringPreferencesKey("icon_mode")
        val MANUAL_ICON = stringPreferencesKey("manual_icon")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val FAMILY_ID = stringPreferencesKey("family_id")
        val USER_NAME = stringPreferencesKey("user_name")
    }

    val settings: Flow<ThemeSettings> = context.duoDataStore.data.map { prefs ->
        val defaults = ThemeSettings.defaultFor(Build.MANUFACTURER)
        ThemeSettings(
            mode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: defaults.mode,
            paletteId = prefs[Keys.PALETTE_ID] ?: defaults.paletteId,
            customColorArgb = prefs[Keys.CUSTOM_COLOR],
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            nothingMode = prefs[Keys.NOTHING_MODE] ?: defaults.nothingMode,
            backgroundIllustrations = prefs[Keys.BG_ENABLED] ?: true,
            backgroundOpacity = prefs[Keys.BG_OPACITY] ?: 8,
            iconMode = prefs[Keys.ICON_MODE]?.let { runCatching { IconMode.valueOf(it) }.getOrNull() }
                ?: IconMode.AUTO,
            manualIcon = prefs[Keys.MANUAL_ICON]?.let { runCatching { IconVariant.valueOf(it) }.getOrNull() }
                ?: IconVariant.LIGHT,
        )
    }

    /** Семейный код (familyId) — доступен как поток для экранов. */
    val familyId: Flow<String?> = context.duoDataStore.data.map { it[Keys.FAMILY_ID] }

    /** Имя пользователя из профиля. */
    val userName: Flow<String?> = context.duoDataStore.data.map { it[Keys.USER_NAME] }

    suspend fun currentSettings(): ThemeSettings = settings.first()

    suspend fun update(transform: (ThemeSettings) -> ThemeSettings) {
        val updated = transform(currentSettings())
        context.duoDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = updated.mode.name
            prefs[Keys.PALETTE_ID] = updated.paletteId
            if (updated.customColorArgb != null) {
                prefs[Keys.CUSTOM_COLOR] = updated.customColorArgb
            } else {
                prefs.remove(Keys.CUSTOM_COLOR)
            }
            prefs[Keys.DYNAMIC_COLOR] = updated.dynamicColor
            prefs[Keys.NOTHING_MODE] = updated.nothingMode
            prefs[Keys.BG_ENABLED] = updated.backgroundIllustrations
            prefs[Keys.BG_OPACITY] = updated.backgroundOpacity
            prefs[Keys.ICON_MODE] = updated.iconMode.name
            prefs[Keys.MANUAL_ICON] = updated.manualIcon.name
        }
    }

    /** Стабильный идентификатор этого устройства (для мульти-девайс профиля). */
    suspend fun getOrCreateDeviceId(): String {
        val existing = context.duoDataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val fresh = UUID.randomUUID().toString()
        context.duoDataStore.edit { it[Keys.DEVICE_ID] = fresh }
        return fresh
    }

    suspend fun getFamilyId(): String? = context.duoDataStore.data.first()[Keys.FAMILY_ID]

    suspend fun setFamilyId(familyId: String?) {
        context.duoDataStore.edit { prefs ->
            if (familyId.isNullOrBlank()) prefs.remove(Keys.FAMILY_ID) else prefs[Keys.FAMILY_ID] = familyId
        }
    }

    suspend fun getUserName(): String? = context.duoDataStore.data.first()[Keys.USER_NAME]

    suspend fun setUserName(name: String?) {
        context.duoDataStore.edit { prefs ->
            if (name.isNullOrBlank()) prefs.remove(Keys.USER_NAME) else prefs[Keys.USER_NAME] = name
        }
    }

    suspend fun resolveSeedColor(): Long {
        val s = currentSettings()
        return if (s.paletteId == PalettePreset.CUSTOM_ID && s.customColorArgb != null) {
            s.customColorArgb
        } else {
            s.seedColorArgb
        }
    }
}
