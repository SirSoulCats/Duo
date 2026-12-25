package app.duo.home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.preferences.LocalStatePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PermissionsViewModel @Inject constructor(
    private val localState: LocalStatePreferences,
) : ViewModel() {
    val calendarLogEnabled: StateFlow<Boolean> = localState.calendarLogEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val promoFromSms: StateFlow<Boolean> = localState.promoFromSms
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // Default true в префах — начальное значение флага тоже true, чтобы не мигал при старте.
    val promoFromNotifications: StateFlow<Boolean> = localState.promoFromNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val parcelFromNotifications: StateFlow<Boolean> = localState.parcelFromNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val geminiApiKey: StateFlow<String> = localState.geminiApiKey
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    fun saveGeminiKey(key: String) {
        viewModelScope.launch { localState.setGeminiApiKey(key) }
    }

    fun setCalendarLog(enabled: Boolean) {
        viewModelScope.launch { localState.setCalendarLogEnabled(enabled) }
    }

    fun setPromoFromSms(enabled: Boolean) {
        viewModelScope.launch { localState.setPromoFromSms(enabled) }
    }

    fun setPromoFromNotifications(enabled: Boolean) {
        viewModelScope.launch { localState.setPromoFromNotifications(enabled) }
    }

    fun setParcelFromNotifications(enabled: Boolean) {
        viewModelScope.launch { localState.setParcelFromNotifications(enabled) }
    }
}
