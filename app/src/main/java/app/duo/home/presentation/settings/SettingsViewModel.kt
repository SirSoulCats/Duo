package app.duo.home.presentation.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.icon.AppIconManager
import app.duo.home.data.settings.SettingsRepository
import app.duo.home.domain.model.IconMode
import app.duo.home.domain.model.IconVariant
import app.duo.home.domain.model.ThemeMode
import app.duo.home.domain.model.ThemeSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Единый источник правды по оформлению: тема, палитра, Nothing OS стиль,
 * фоны, иконка — плюс автосинхронизация иконки рабочего стола.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val settings: StateFlow<ThemeSettings> = settingsRepository.settings
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            ThemeSettings.defaultFor(android.os.Build.MANUFACTURER),
        )

    private var systemDark: Boolean = false

    fun updateSystemDark(dark: Boolean) {
        systemDark = dark
    }

    private fun mutate(transform: (ThemeSettings) -> ThemeSettings) {
        viewModelScope.launch {
            settingsRepository.update(transform)
            syncIcon()
        }
    }

    /** Иконка рабочего стола следует за темой (или за ручным выбором). */
    fun syncIcon() {
        val current = settings.value
        AppIconManager.apply(context, AppIconManager.activeIcon(current, systemDark))
    }

    fun setMode(mode: ThemeMode) = mutate { it.copy(mode = mode) }

    fun setPalette(paletteId: String) = mutate {
        it.copy(paletteId = paletteId, dynamicColor = false)
    }

    fun setCustomColor(argb: Long) = mutate {
        it.copy(
            paletteId = app.duo.home.domain.model.PalettePreset.CUSTOM_ID,
            customColorArgb = argb,
            dynamicColor = false,
        )
    }

    fun setDynamicColor(enabled: Boolean) = mutate { it.copy(dynamicColor = enabled) }

    fun setNothingMode(enabled: Boolean) = mutate { it.copy(nothingMode = enabled) }

    fun setBackgroundIllustrations(enabled: Boolean) =
        mutate { it.copy(backgroundIllustrations = enabled) }

    fun setBackgroundOpacity(percent: Int) =
        mutate { it.copy(backgroundOpacity = percent.coerceIn(0, 20)) }

    fun setIconMode(mode: IconMode) = mutate { it.copy(iconMode = mode) }

    fun setManualIcon(variant: IconVariant) = mutate {
        it.copy(manualIcon = variant, iconMode = IconMode.MANUAL)
    }
}
