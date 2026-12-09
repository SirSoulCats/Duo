package app.duo.home.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.domain.repository.AuthRepository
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
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state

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
                onSuccess = { _state.update { it.copy(loading = false) } },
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
