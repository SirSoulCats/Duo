package app.duo.home.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthFormState(
    val email: String = "",
    val password: String = "",
    val displayName: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AuthFormState())
    val state: StateFlow<AuthFormState> = _state.asStateFlow()

    fun onEmailChange(value: String) {
        _state.value = _state.value.copy(email = value, error = null)
    }

    fun onPasswordChange(value: String) {
        _state.value = _state.value.copy(password = value, error = null)
    }

    fun onNameChange(value: String) {
        _state.value = _state.value.copy(displayName = value, error = null)
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun signIn() {
        val form = _state.value
        val validation = validate(email = form.email, password = form.password, name = null)
        if (validation != null) {
            _state.value = form.copy(error = validation)
            return
        }
        _state.value = form.copy(isSubmitting = true, error = null)
        viewModelScope.launch {
            val result = authRepository.signIn(form.email, form.password)
            _state.value = _state.value.copy(
                isSubmitting = false,
                error = result.exceptionOrNull()?.message
            )
        }
    }

    fun signUp() {
        val form = _state.value
        val validation = validate(email = form.email, password = form.password, name = form.displayName)
        if (validation != null) {
            _state.value = form.copy(error = validation)
            return
        }
        _state.value = form.copy(isSubmitting = true, error = null)
        viewModelScope.launch {
            val result = authRepository.signUp(form.email, form.password, form.displayName)
            _state.value = _state.value.copy(
                isSubmitting = false,
                error = result.exceptionOrNull()?.message
            )
        }
    }

    fun signOut() {
        viewModelScope.launch { authRepository.signOut() }
    }

    private fun validate(email: String, password: String, name: String?): String? = when {
        email.isBlank() || password.isBlank() -> "Заполните почту и пароль"
        !email.contains("@") -> "Почта должна содержать @"
        password.length < 6 -> "Пароль короче 6 символов"
        name != null && name.isBlank() -> "Напишите, как вас называть"
        else -> null
    }
}
