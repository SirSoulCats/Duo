package app.duo.home.widget

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.DuoApp
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Экран настройки виджета: 4 скина + прозрачность 20…100 %.
 * Значения пишутся в [WidgetPreferences] и применяются ко всем экземплярам виджета
 * через `DuoWidget().updateAll()` по нажатию «Применить».
 */
@HiltViewModel
class WidgetConfigViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: WidgetPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(WidgetConfig())
    val state: StateFlow<WidgetConfig> = _state

    init {
        viewModelScope.launch {
            val stored = runCatching { prefs.current() }.getOrNull()
            _state.update {
                stored ?: WidgetConfig(
                    skinId = WidgetSkins.defaultSkin(DuoApp.isNothingDevice()).id,
                    opacityPercent = WidgetSkins.DEFAULT_OPACITY,
                )
            }
        }
    }

    fun setSkin(skin: WidgetSkin) = _state.update { it.copy(skinId = skin.id) }

    fun setOpacity(percent: Int) = _state.update { it.copy(opacityPercent = WidgetSkins.clampOpacity(percent)) }

    /** Сохранить и перерисовать все виджеты на рабочем столе. */
    fun apply() {
        val config = _state.value
        viewModelScope.launch {
            runCatching {
                config.skinId?.let { prefs.setSkin(WidgetSkin.byId(it)) }
                prefs.setOpacity(config.opacityPercent)
                DuoWidget.refresh(context)
            }
        }
    }
}
