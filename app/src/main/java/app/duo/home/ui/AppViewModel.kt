package app.duo.home.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.settings.AppearanceSettings
import app.duo.home.domain.model.DuoAppIcon
import app.duo.home.domain.model.DuoThemeMode
import app.duo.home.domain.repository.AppearanceRepository
import app.duo.home.ui.theme.DuoPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Единственный владелец состояния внешнего вида.
 *
 * Держит тему и иконку в синхроне: как только пользователь меняет режим/палитру/иконку,
 * ViewModel применяет `activity-alias` и показывает деликатную подсказку, если лаунчер
 * не успел перерисовать ярлык.
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appearanceRepository: AppearanceRepository,
    private val appIconManager: AppIconManager,
) : ViewModel() {

    val appearance: StateFlow<AppearanceSettings> = appearanceRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceSettings.Default)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages = _messages.asSharedFlow()

    private val isSystemDark: Boolean
        get() = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    init {
        // Иконка рабочего стола следует за темой, пока пользователь не выбрал вручную.
        viewModelScope.launch {
            appearanceRepository.settings
                .map { it.resolvedIcon(isSystemDark) }
                .distinctUntilChanged()
                .collect { icon -> applyIconSilently(icon) }
        }
    }

    // ------------------------------------------------------------------ действия
    fun setThemeMode(mode: DuoThemeMode) = launch { appearanceRepository.setThemeMode(mode) }

    fun setPalette(palette: DuoPalette?) = launch { appearanceRepository.setPalette(palette) }

    fun setDynamicColor(enabled: Boolean) = launch { appearanceRepository.setDynamicColor(enabled) }

    fun setCustomSeed(color: Color?) = launch {
        appearanceRepository.setCustomSeed(color?.toArgb())
    }

    fun setNothingMode(enabled: Boolean) = launch {
        appearanceRepository.setNothingMode(enabled)
        _messages.tryEmit(
            if (enabled) "Включён стиль Nothing OS — её дизайн теперь у тебя 🤍"
            else "Вернулись к уютному стилю Duo 🏡"
        )
    }

    fun setAppIcon(icon: DuoAppIcon) = launch {
        appearanceRepository.setAppIcon(icon)
        val changed = appIconManager.apply(icon)
        val hint = appIconManager.launcherHint()
        if (changed && hint != null) _messages.tryEmit(hint)
    }

    fun setPatternEnabled(enabled: Boolean) = launch { appearanceRepository.setPatternEnabled(enabled) }

    fun setPatternOpacity(percent: Int) = launch { appearanceRepository.setPatternOpacity(percent) }

    // ------------------------------------------------------------------ служебное
    private suspend fun applyIconSilently(icon: DuoAppIcon) {
        runCatching { appIconManager.apply(icon) }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() } }
    }

}
