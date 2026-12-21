package app.duo.home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.nothing.DuoGlyphManager
import app.duo.home.data.preferences.NotificationPreferences
import app.duo.home.data.preferences.NotificationSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** «Глифы»: тумблер Glyph-подсветки на уведомления и прогресс (Nothing Phone). */
@HiltViewModel
class GlyphSettingsViewModel @Inject constructor(
    private val prefs: NotificationPreferences,
) : ViewModel() {
    val settings: StateFlow<NotificationSettings?> = prefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    fun update(block: (NotificationSettings) -> NotificationSettings) {
        viewModelScope.launch {
            prefs.update(block)
            // Мгновенно обновить кэш — чтобы тестовые кнопки работали без перезапуска.
            DuoGlyphManager.enabled = runCatching { prefs.current().glyphEnabled }.getOrDefault(false)
        }
    }
}
