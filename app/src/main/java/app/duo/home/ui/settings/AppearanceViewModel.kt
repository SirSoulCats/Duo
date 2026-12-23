package app.duo.home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.theme.AnimalTheme
import app.duo.home.core.theme.AppearanceSettings
import app.duo.home.core.theme.CozyPalette
import app.duo.home.core.theme.DuoIcon
import app.duo.home.core.theme.IconMode
import app.duo.home.core.theme.ThemeMode
import app.duo.home.data.preferences.AppearancePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val prefs: AppearancePreferences,
    private val haptics: DuoHaptics,
) : ViewModel() {

    val settings: StateFlow<AppearanceSettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppearanceSettings())

    private fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        viewModelScope.launch { prefs.update(transform) }
    }

    fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setAmoled(enabled: Boolean) = update { it.copy(amoledBlack = enabled) }
    fun setDynamicColor(enabled: Boolean) = update { it.copy(dynamicColor = enabled, animalTheme = if (enabled) null else it.animalTheme) }

    /** P3-15: уровень контраста Material You (0f/0.5f/1f). */
    fun setContrast(level: Float) = update { it.copy(contrastLevel = level.coerceIn(0f, 1f)) }

    /** «Перейти на её дизайн»: включает Nothing OS Mode целиком (тема, шрифты, иконка, уведомления). */
    fun setNothingMode(enabled: Boolean) {
        haptics.nothingPulse()
        update { it.copy(nothingMode = enabled, dynamicColor = if (enabled) false else it.dynamicColor) }
    }

    /** Выбор уютной палитры автоматически выключает Nothing-режим и Material You. */
    fun setPalette(palette: CozyPalette) {
        haptics.tap()
        update { it.copy(palette = palette, nothingMode = false, dynamicColor = false, animalTheme = null) }
    }

    /** Зверо-тема: палитра + узор + иконка. null — вернуться к обычной палитре. */
    fun setAnimalTheme(theme: AnimalTheme?) {
        haptics.tap()
        update {
            if (theme == null) it.copy(animalTheme = null)
            else it.copy(animalTheme = theme, nothingMode = false, dynamicColor = false)
        }
    }

    fun setCustomSeed(argb: Int) {
        haptics.tap()
        update { it.copy(palette = CozyPalette.CUSTOM, customSeedArgb = argb, nothingMode = false, dynamicColor = false, animalTheme = null) }
    }

    fun setIconMode(mode: IconMode) = update { it.copy(iconMode = mode) }
    fun setManualIcon(icon: DuoIcon) {
        haptics.tap()
        update { it.copy(iconMode = IconMode.MANUAL, manualIcon = icon) }
    }

    fun setBackgroundsEnabled(enabled: Boolean) = update { it.copy(backgroundsEnabled = enabled) }
    fun setBackgroundOpacity(percent: Int) = update {
        it.copy(backgroundOpacityPercent = percent.coerceIn(0, AppearanceSettings.MAX_BACKGROUND_OPACITY))
    }
}
