package app.duo.home.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.data.auth.AuthRepository
import app.duo.home.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountUiState(
    val loading: Boolean = true,
    val signedIn: Boolean = false,
    val email: String = "",
    val name: String = "",
    val familyId: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

/** Валидация форм входа/регистрации — живые, дружелюбные подсказки. */
object AccountValidation {
    fun emailError(email: String): String? {
        val value = email.trim()
        return if (value.contains("@") && value.contains(".") && value.length >= 5) {
            null
        } else {
            "Проверь адрес почты"
        }
    }

    fun passwordError(password: String): String? =
        if (password.length >= 6) null else "Пароль — не короче 6 символов"

    fun nameError(name: String): String? =
        if (name.trim().length >= 2) null else "Напиши своё имя"

    fun familyIdError(familyId: String): String? {
        val value = familyId.trim()
        return if (value.length >= 10 && !value.contains(" ")) {
            null
        } else {
            "Семейный код — длинная строка из профиля партнёра"
        }
    }
}

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val busy = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val state: StateFlow<AccountUiState> = combine(
        authRepository.currentUser,
        settingsRepository.familyId,
        settingsRepository.userName,
        busy,
        error,
    ) { user, familyId, name, isBusy, err ->
        AccountUiState(
            loading = false,
            signedIn = user != null,
            email = user?.email ?: "",
            name = name ?: "",
            familyId = familyId,
            busy = isBusy,
            error = err,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState())

    fun signIn(email: String, password: String) = runAction(
        validation = { AccountValidation.emailError(email) ?: AccountValidation.passwordError(password) },
    ) {
        authRepository.signIn(email, password)
    }

    fun signUp(name: String, email: String, password: String) = runAction(
        validation = {
            AccountValidation.nameError(name)
                ?: AccountValidation.emailError(email)
                ?: AccountValidation.passwordError(password)
        },
    ) {
        authRepository.signUp(name, email, password)
    }

    fun joinFamily(familyId: String, name: String) = runAction(
        validation = {
            AccountValidation.nameError(name) ?: AccountValidation.familyIdError(familyId)
        },
    ) {
        authRepository.joinFamily(familyId, name)
    }

    fun signOut() {
        viewModelScope.launch {
            runCatching { authRepository.signOut() }
            _messages.emit("Вы вышли из аккаунта")
        }
    }

    fun notifyCopied() {
        viewModelScope.launch { _messages.emit("Код скопирован ✓") }
    }

    private fun runAction(
        validation: () -> String?,
        block: suspend () -> app.duo.home.data.auth.AuthResult,
    ) {
        viewModelScope.launch {
            val validationError = validation()
            if (validationError != null) {
                error.value = validationError
                return@launch
            }
            busy.value = true
            error.value = null
            when (val result = block()) {
                is app.duo.home.data.auth.AuthResult.Success -> {
                    busy.value = false
                    _messages.emit("Готово — добро пожаловать в Duo 💛")
                }
                is app.duo.home.data.auth.AuthResult.Failure -> {
                    busy.value = false
                    error.value = result.message
                }
            }
        }
    }
}
