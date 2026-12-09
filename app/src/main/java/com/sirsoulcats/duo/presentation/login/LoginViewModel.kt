package com.sirsoulcats.duo.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.repository.AuthRepository
import com.sirsoulcats.duo.domain.usecase.CredentialsValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val isPrefilling: Boolean = true,
    val isSubmitting: Boolean = false,
    val hasSavedEmail: Boolean = false,
    val formErrorRes: Int? = null,
    val errorKind: DuoErrorKind? = null,
    val isSignedIn: Boolean = false,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val savedEmail = try {
                authRepository.lastEmail.first()
            } catch (error: Exception) {
                // Повреждённые настройки не должны блокировать экран входа.
                ""
            }
            _uiState.update {
                it.copy(
                    email = savedEmail,
                    hasSavedEmail = savedEmail.isNotBlank(),
                    isPrefilling = false,
                )
            }
        }
    }

    fun onEmailChange(value: String) {
        _uiState.update { it.copy(email = value, formErrorRes = null, errorKind = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, formErrorRes = null, errorKind = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(formErrorRes = null, errorKind = null) }
    }

    fun submit() {
        val current = _uiState.value
        if (current.isSubmitting) return
        when (val outcome = CredentialsValidator.validate(current.email, current.password)) {
            is CredentialsValidator.Outcome.Valid -> signIn(outcome.email, outcome.password)
            CredentialsValidator.Outcome.EmptyEmail -> showFormError(R.string.login_error_empty_email)
            CredentialsValidator.Outcome.InvalidEmail -> showFormError(R.string.login_error_invalid_email)
            CredentialsValidator.Outcome.EmptyPassword -> showFormError(R.string.login_error_empty_password)
            CredentialsValidator.Outcome.ShortPassword -> showFormError(R.string.login_error_short_password)
        }
    }

    private fun showFormError(messageRes: Int) {
        _uiState.update { it.copy(formErrorRes = messageRes) }
    }

    private fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, errorKind = null, formErrorRes = null) }
            val result = authRepository.signIn(email, password)
            _uiState.update {
                if (result.isSuccess) {
                    it.copy(isSubmitting = false, isSignedIn = true)
                } else {
                    it.copy(
                        isSubmitting = false,
                        errorKind = (result.exceptionOrNull() as? DuoException)?.kind
                            ?: DuoErrorKind.UNKNOWN,
                    )
                }
            }
        }
    }
}
