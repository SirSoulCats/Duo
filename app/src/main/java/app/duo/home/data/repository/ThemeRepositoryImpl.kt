package app.duo.home.data.repository

import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import app.duo.home.core.util.DeviceIdentityProvider
import app.duo.home.data.local.AppearanceKeys
import app.duo.home.domain.model.AppIconVariant
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.IconPreference
import app.duo.home.domain.model.PaletteId
import app.duo.home.domain.model.ThemeMode
import app.duo.home.domain.repository.ThemeRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Singleton
class ThemeRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val deviceIdentity: DeviceIdentityProvider
) : ThemeRepository {

    override val settings: Flow<AppearanceSettings> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { it.toSettings() }
        .distinctUntilChanged()

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[AppearanceKeys.THEME_MODE] = mode.name.lowercase() }
    }

    override suspend fun setPalette(paletteId: PaletteId) {
        dataStore.edit { it[AppearanceKeys.PALETTE] = paletteId.key }
    }

    override suspend fun setCustomSeed(argb: Int) {
        dataStore.edit {
            it[AppearanceKeys.CUSTOM_SEED] = argb
            it[AppearanceKeys.PALETTE] = PaletteId.CUSTOM.key
        }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[AppearanceKeys.DYNAMIC_COLOR] = enabled }
    }

    override suspend fun setNothingMode(enabled: Boolean) {
        dataStore.edit { it[AppearanceKeys.NOTHING_MODE] = enabled }
    }

    override suspend fun setIconPreference(preference: IconPreference) {
        dataStore.edit { it[AppearanceKeys.ICON_PREFERENCE] = preference.name.lowercase() }
    }

    override suspend fun setManualIcon(variant: AppIconVariant) {
        dataStore.edit { it[AppearanceKeys.MANUAL_ICON] = variant.name.lowercase() }
    }

    override suspend fun setCozyBackgroundEnabled(enabled: Boolean) {
        dataStore.edit { it[AppearanceKeys.COZY_BACKGROUND] = enabled }
    }

    override suspend fun setCozyBackgroundAlpha(alpha: Float) {
        dataStore.edit { it[AppearanceKeys.COZY_ALPHA] = alpha.coerceIn(0f, 0.20f) }
    }

    /**
     * Первый запуск: на Nothing Phone сразу включаем её стиль (AMOLED + dot-matrix),
     * на остальных — Material You, если система его поддерживает.
     * Пользовательский выбор всегда важнее значений по умолчанию.
     */
    private fun Preferences.toSettings(): AppearanceSettings {
        val nothingDefault = deviceIdentity.isNothingDevice
        val dynamicDefault = !nothingDefault && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        return AppearanceSettings(
            themeMode = ThemeMode.fromKey(this[AppearanceKeys.THEME_MODE])
                ?: if (nothingDefault) ThemeMode.AMOLED else ThemeMode.SYSTEM,
            paletteId = this[AppearanceKeys.PALETTE]?.let(PaletteId::fromKey)
                ?: if (nothingDefault) PaletteId.NOTHING_MONO else PaletteId.WARM_LATTE,
            customSeedArgb = this[AppearanceKeys.CUSTOM_SEED] ?: DEFAULT_SEED,
            dynamicColor = this[AppearanceKeys.DYNAMIC_COLOR] ?: dynamicDefault,
            nothingMode = this[AppearanceKeys.NOTHING_MODE] ?: nothingDefault,
            iconPreference = IconPreference.fromKey(this[AppearanceKeys.ICON_PREFERENCE]),
            manualIcon = AppIconVariant.fromKey(this[AppearanceKeys.MANUAL_ICON]),
            cozyBackgroundEnabled = this[AppearanceKeys.COZY_BACKGROUND] ?: true,
            cozyBackgroundAlpha = this[AppearanceKeys.COZY_ALPHA] ?: 0.08f
        )
    }

    private companion object {
        /** Тёплый латте по умолчанию. */
        const val DEFAULT_SEED = 0xFFC68A5B.toInt()
    }
}
