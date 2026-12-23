package app.duo.home.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.SectionTitle
import app.duo.home.core.designsystem.SettingRow
import app.duo.home.core.security.DuoBiometrics
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.core.designsystem.DuoSwitch
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SecurityViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val localState: LocalStatePreferences,
) : ViewModel() {
    val available: Boolean = DuoBiometrics.available(context)
    val biometric: Boolean = DuoBiometrics.hasBiometrics(context)

    /** Тумблер «Вход в Документы по отпечатку»: по умолчанию включён, если защищать есть чем. */
    val documentsLock: StateFlow<Boolean> = localState.documentsLock.map { it ?: available }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), available)

    fun setDocumentsLock(enabled: Boolean) {
        viewModelScope.launch { localState.setDocumentsLock(enabled) }
    }
}

/** Раздел «Безопасность» на вкладке «Ещё»: биометрический сейф документов и справка о шифровании. */
@Composable
fun SecuritySection(viewModel: SecurityViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lock by viewModel.documentsLock.collectAsStateWithLifecycle()
    val accent = DuoTheme.style.accent
    SectionTitle("Безопасность")
    DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
        SettingRow(
            title = "🔒 Вход в Документы по отпечатку пальца / Face Unlock",
            subtitle = when {
                !viewModel.available -> "На телефоне нет биометрии и блокировки экрана — настройте их в системе, и сейф включится"
                viewModel.biometric -> "Перед открытием раздела «Документы» Duo попросит отпечаток или лицо; сам экран скрыт в «недавних» и защищён от скриншотов"
                else -> "Биометрия не настроена — подойдёт PIN / графический ключ телефона; экран скрыт в «недавних» и защищён от скриншотов"
            },
            leading = { Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = accent) },
            trailing = {
                DuoSwitch(
                    checked = lock && viewModel.available,
                    enabled = viewModel.available,
                    onCheckedChange = { on ->
                        if (!on) DuoBiometrics.authenticate(context, "Выключить защиту Документов?", "Подтвердите, что это вы") { ok -> if (ok) viewModel.setDocumentsLock(false) }
                        else viewModel.setDocumentsLock(true)
                    },
                )
            },
            onClick = null,
        )
        SettingRow(
            title = "Сквозное шифрование",
            subtitle = "Номера документов, заметки, сканы и 🔒 секретные статьи вики лежат в облаке зашифрованными (AES-256-GCM); ключ выводится из секрета пары и не покидает ваши два телефона",
            leading = { Icon(Icons.Filled.Lock, contentDescription = null, tint = accent) },
        )
    }
}
