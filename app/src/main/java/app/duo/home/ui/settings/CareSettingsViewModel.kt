package app.duo.home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.data.preferences.NotificationSettings
import app.duo.home.notifications.PartnerPush
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** «Уведомления и забота»: тихие часы, батарея, статусы, аппаратная кнопка. */
@HiltViewModel
class CareSettingsViewModel @Inject constructor(
    private val prefs: NotificationPreferences,
    partnerPush: PartnerPush,
) : ViewModel() {
    val settings: StateFlow<NotificationSettings?> = prefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    /** Есть ли в сборке ключ для прямых push-уведомлений партнёру. */
    val pushConfigured: Boolean = partnerPush.isConfigured

    fun update(block: (NotificationSettings) -> NotificationSettings) {
        viewModelScope.launch { prefs.update(block) }
    }
}
