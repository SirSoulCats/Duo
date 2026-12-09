package app.duo.home.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.duo.home.core.theme.CozyPreset
import app.duo.home.core.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "duo_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PRESET = stringPreferencesKey("preset")
        val CUSTOM_SEED = intPreferencesKey("custom_seed")
        val NOTHING_MODE = booleanPreferencesKey("nothing_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ICON_CHOICE = stringPreferencesKey("icon_choice")
        val BG_ENABLED = booleanPreferencesKey("bg_enabled")
        val BG_OPACITY = floatPreferencesKey("bg_opacity")
        val FAMILY_ID = stringPreferencesKey("family_id")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val PRIMARY_DEVICE = booleanPreferencesKey("primary_device")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
    }

    val preferences: Flow<DuoPreferences> = context.dataStore.data.map { prefs ->
        DuoPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrDefault(ThemeMode.SYSTEM)
            } ?: ThemeMode.SYSTEM,
            preset = prefs[Keys.PRESET]?.let {
                runCatching { CozyPreset.valueOf(it) }.getOrDefault(CozyPreset.WARM_LATTE)
            } ?: CozyPreset.WARM_LATTE,
            customSeedArgb = prefs[Keys.CUSTOM_SEED],
            nothingOsMode = prefs[Keys.NOTHING_MODE] ?: false,
            useDynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            iconChoice = prefs[Keys.ICON_CHOICE]?.let {
                runCatching { AppIconChoice.valueOf(it) }.getOrDefault(AppIconChoice.AUTO)
            } ?: AppIconChoice.AUTO,
            backgroundsEnabled = prefs[Keys.BG_ENABLED] ?: true,
            backgroundOpacity = prefs[Keys.BG_OPACITY] ?: 0.07f,
            familyId = prefs[Keys.FAMILY_ID],
            deviceId = prefs[Keys.DEVICE_ID],
            deviceName = prefs[Keys.DEVICE_NAME],
            isPrimaryStatusDevice = prefs[Keys.PRIMARY_DEVICE] ?: true,
            fcmToken = prefs[Keys.FCM_TOKEN]
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPreset(preset: CozyPreset) {
        context.dataStore.edit { it[Keys.PRESET] = preset.name }
    }

    suspend fun setCustomSeed(argb: Int?) {
        context.dataStore.edit {
            if (argb == null) it.remove(Keys.CUSTOM_SEED) else it[Keys.CUSTOM_SEED] = argb
        }
    }

    suspend fun setNothingMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTHING_MODE] = enabled }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setIconChoice(choice: AppIconChoice) {
        context.dataStore.edit { it[Keys.ICON_CHOICE] = choice.name }
    }

    suspend fun setBackgroundsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BG_ENABLED] = enabled }
    }

    suspend fun setBackgroundOpacity(opacity: Float) {
        context.dataStore.edit { it[Keys.BG_OPACITY] = opacity }
    }

    suspend fun ensureDeviceIdentity() {
        val current = preferences.first()
        if (current.deviceId.isNullOrBlank()) {
            val androidId = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ANDROID_ID
            ) ?: "android-unknown"
            context.dataStore.edit {
                it[Keys.DEVICE_ID] = androidId
                it[Keys.DEVICE_NAME] = app.duo.home.core.common.DeviceDetector.deviceLabel()
            }
        }
    }

    suspend fun setFamilyAndDevice(familyId: String, deviceId: String, deviceName: String) {
        context.dataStore.edit {
            it[Keys.FAMILY_ID] = familyId
            it[Keys.DEVICE_ID] = deviceId
            it[Keys.DEVICE_NAME] = deviceName
        }
    }

    suspend fun setFcmToken(token: String) {
        context.dataStore.edit { it[Keys.FCM_TOKEN] = token }
    }

    suspend fun setPrimaryStatusDevice(primary: Boolean) {
        context.dataStore.edit { it[Keys.PRIMARY_DEVICE] = primary }
    }
}
