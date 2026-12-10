package app.duo.home.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.security.CredentialVault
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.data.repository.AuthException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AuthMode { SIGN_IN, REGISTER }

data class AuthUiState(
    val mode: AuthMode = AuthMode.SIGN_IN,
    val email: String = "",
    val password: String = "",
    val passwordRepeat: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    /** Галочка «Запомнить логин и пароль на этом устройстве». */
    val remember: Boolean = true,
    /** Поля подставлены из сохранённой пары. */
    val prefilled: Boolean = false,
    /** Идёт автоматический вход по сохранённой паре (после того как «выкинуло»). */
    val autoSigningIn: Boolean = false,
) {
    val emailValid: Boolean get() = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val passwordValid: Boolean get() = password.length >= 6
    val canSubmit: Boolean
        get() = emailValid && passwordValid && !loading &&
            (mode == AuthMode.SIGN_IN || password == passwordRepeat)
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val vault: CredentialVault,
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state

    init {
        val saved = vault.load()
        if (saved != null) {
            _state.update { it.copy(email = saved.email, password = saved.password, remember = true, prefilled = true) }
            // «Выкинуло» (сессия истекла, переустановка, сброс) — заходим сами. После ручного «Выйти» — только подставляем поля.
            if (!vault.manualSignOut) autoSignIn()
        }
    }

    private fun autoSignIn() {
        _state.update { it.copy(autoSigningIn = true, loading = true) }
        viewModelScope.launch {
            auth.signIn(_state.value.email, _state.value.password).fold(
                onSuccess = { _state.update { it.copy(loading = false, autoSigningIn = false) } },
                onFailure = { e ->
                    // Неверный пароль (сменили на другом устройстве) — забываем пару, иначе (нет сети) просто показываем форму.
                    val invalid = (e as? AuthException)?.invalidCredentials == true
                    if (invalid) vault.clear()
                    _state.update { it.copy(loading = false, autoSigningIn = false, error = e.message, prefilled = !invalid, password = if (invalid) "" else it.password) }
                },
            )
        }
    }

    fun onRemember(v: Boolean) = _state.update { it.copy(remember = v) }

    /** Забыть сохранённую пару и очистить поля. */
    fun forgetSaved() {
        vault.clear()
        _state.update { it.copy(email = "", password = "", passwordRepeat = "", prefilled = false, remember = true, info = "Сохранённые логин и пароль удалены с устройства") }
    }

    fun onEmail(v: String) = _state.update { it.copy(email = v, error = null) }
    fun onPassword(v: String) = _state.update { it.copy(password = v, error = null) }
    fun onPasswordRepeat(v: String) = _state.update { it.copy(passwordRepeat = v, error = null) }
    fun toggleMode() = _state.update {
        it.copy(mode = if (it.mode == AuthMode.SIGN_IN) AuthMode.REGISTER else AuthMode.SIGN_IN, error = null, info = null)
    }

    fun submit() {
        val s = _state.value
        if (!s.canSubmit) return
        _state.update { it.copy(loading = true, error = null, info = null) }
        viewModelScope.launch {
            val result = when (s.mode) {
                AuthMode.SIGN_IN -> auth.signIn(s.email, s.password)
                AuthMode.REGISTER -> auth.register(s.email, s.password)
            }
            result.fold(
                onSuccess = {
                    if (s.remember) vault.save(s.email, s.password) else vault.clear()
                    _state.update { it.copy(loading = false) }
                },
                onFailure = { e -> _state.update { it.copy(loading = false, error = e.message) } },
            )
        }
    }

    fun resetPassword() {
        val s = _state.value
        if (!s.emailValid) {
            _state.update { it.copy(error = "Введите почту, и мы пришлём ссылку для сброса пароля.") }
            return
        }
        viewModelScope.launch {
            auth.sendPasswordReset(s.email).fold(
                onSuccess = { _state.update { it.copy(info = "Письмо со ссылкой отправлено на ${s.email.trim()} ✉️") } },
                onFailure = { e -> _state.update { it.copy(error = e.message) } },
            )
        }
    }

    fun clearMessages() = _state.update { it.copy(error = null, info = null) }
}
