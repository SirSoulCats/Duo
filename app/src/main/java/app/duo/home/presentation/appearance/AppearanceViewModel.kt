package app.duo.home.presentation.appearance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.icons.AppIconManager
import app.duo.home.domain.model.AppIconVariant
import app.duo.home.domain.model.AppearanceSettings
import app.duo.home.domain.model.IconPreference
import app.duo.home.domain.model.PaletteId
import app.duo.home.domain.model.ThemeMode
import app.duo.home.domain.repository.ThemeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val themeRepository: ThemeRepository,
    private val appIconManager: AppIconManager
) : ViewModel() {

    /** null — настройки ещё читаются из DataStore. */
    val settings: StateFlow<AppearanceSettings?> = themeRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { themeRepository.setThemeMode(mode) }

    fun setPalette(paletteId: PaletteId) = viewModelScope.launch { themeRepository.setPalette(paletteId) }

    fun setCustomSeed(argb: Int) = viewModelScope.launch { themeRepository.setCustomSeed(argb) }

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { themeRepository.setDynamicColor(enabled) }

    fun setNothingMode(enabled: Boolean) = viewModelScope.launch { themeRepository.setNothingMode(enabled) }

    fun setIconPreference(preference: IconPreference) =
        viewModelScope.launch { themeRepository.setIconPreference(preference) }

    fun setManualIcon(variant: AppIconVariant) = viewModelScope.launch {
        themeRepository.setIconPreference(IconPreference.MANUAL)
        themeRepository.setManualIcon(variant)
    }

    fun setBackgroundEnabled(enabled: Boolean) =
        viewModelScope.launch { themeRepository.setCozyBackgroundEnabled(enabled) }

    fun setBackgroundAlpha(alpha: Float) =
        viewModelScope.launch { themeRepository.setCozyBackgroundAlpha(alpha) }

    /** Держит иконку рабочего стола в согласии с выбранной темой. */
    fun syncLauncherIcon(settings: AppearanceSettings, systemDark: Boolean) {
        viewModelScope.launch {
            val target = settings.resolveIcon(systemDark)
            if (appIconManager.enabledVariant() != target) {
                appIconManager.apply(target)
            }
        }
    }
}
