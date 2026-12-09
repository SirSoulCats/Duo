package app.duo.home.domain.repository

import app.duo.home.domain.model.AppIconVariant
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.IconPreference
import app.duo.home.domain.model.PaletteId
import app.duo.home.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow

/** Локальные настройки внешнего вида (DataStore). */
interface ThemeRepository {
    val settings: Flow<AppearanceSettings>

    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setPalette(paletteId: PaletteId)
    suspend fun setCustomSeed(argb: Int)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setNothingMode(enabled: Boolean)
    suspend fun setIconPreference(preference: IconPreference)
    suspend fun setManualIcon(variant: AppIconVariant)
    suspend fun setCozyBackgroundEnabled(enabled: Boolean)
    suspend fun setCozyBackgroundAlpha(alpha: Float)
}
