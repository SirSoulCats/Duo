package app.duo.home.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.datastore.PreferencesRepository
import app.duo.home.data.auth.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val signedIn: Boolean? = null, // null = ещё проверяем
    val userId: String? = null,
    val email: String? = null,
    val error: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val preferencesRepository: PreferencesRepository,
    private val bootstrapper: app.duo.home.data.auth.AuthBootstrapper
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _formState = MutableStateFlow(AuthFormState())
    val formState: StateFlow<AuthFormState> = _formState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.authState.collect { state ->
                _uiState.update {
                    it.copy(
                        signedIn = state.user != null,
                        userId = state.user?.uid,
                        email = state.user?.email,
                        error = if (state.user == null) null else it.error
                    )
                }
                val user = state.user
                if (user != null) {
                    // Возвращающийся пользователь: подхватываем familyId на новом телефоне.
                    runCatching { bootstrapper.syncOnSignIn() }
                }
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (!validate(email, password)) return
        _formState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { authRepository.signIn(email, password) }
                .onSuccess { _formState.update { it.copy(loading = false) } }
                .onFailure { e ->
                    _formState.update { it.copy(loading = false, error = friendly(e)) }
                    _uiState.update { it.copy(error = friendly(e)) }
                }
        }
    }

    fun signUp(email: String, password: String, name: String, familyId: String, isPrimary: Boolean) {
        if (!validate(email, password)) return
        if (name.isBlank() || familyId.isBlank()) {
            _formState.update { it.copy(error = "Заполните имя и код семьи") }
            return
        }
        _formState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching {
                authRepository.signUp(email, password, name, familyId, isPrimary)
            }.onSuccess {
                preferencesRepository.setFamilyAndDevice(
                    familyId = familyId.trim(),
                    deviceId = authRepository.deviceId(),
                    deviceName = app.duo.home.core.common.DeviceDetector.deviceLabel()
                )
                preferencesRepository.setPrimaryStatusDevice(isPrimary)
                _formState.update { it.copy(loading = false) }
            }.onFailure { e ->
                _formState.update { it.copy(loading = false, error = friendly(e)) }
                _uiState.update { it.copy(error = friendly(e)) }
            }
        }
    }

    /** Вход вторым человеком (или с другого телефона) в существующую семью. */
    fun joinFamily(familyId: String, name: String, isPrimary: Boolean) {
        if (familyId.isBlank() || name.isBlank()) {
            _formState.update { it.copy(error = "Заполните имя и код семьи") }
            return
        }
        _formState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching {
                authRepository.joinFamily(familyId.trim(), name.trim(), isPrimary)
            }.onSuccess {
                preferencesRepository.setFamilyAndDevice(
                    familyId = familyId.trim(),
                    deviceId = authRepository.deviceId(),
                    deviceName = app.duo.home.core.common.DeviceDetector.deviceLabel()
                )
                preferencesRepository.setPrimaryStatusDevice(isPrimary)
                _uiState.update { it.copy(signedIn = true) }
                _formState.update { it.copy(loading = false) }
            }.onFailure { e ->
                _formState.update { it.copy(loading = false, error = friendly(e)) }
                _uiState.update { it.copy(error = friendly(e)) }
            }
        }
    }

    fun toggleMode() = _formState.update { it.copy(signingUp = !it.signingUp, error = null) }

    fun clearError() {
        _formState.update { it.copy(error = null) }
        _uiState.update { it.copy(error = null) }
    }

    fun signOut() {
        authRepository.signOut()
        _uiState.update { AuthUiState(signedIn = false) }
    }

    private fun validate(email: String, password: String): Boolean {
        if (email.isBlank() || password.isBlank()) {
            _formState.update { it.copy(error = "Введите email и пароль") }
            return false
        }
        if (password.length < 6) {
            _formState.update { it.copy(error = "Пароль короче 6 символов") }
            return false
        }
        return true
    }

    private fun friendly(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            msg.contains("password is invalid", true) ||
                msg.contains("INVALID_LOGIN_CREDENTIALS", true) ||
                msg.contains("wrong-password", true) -> "Неверный пароль"
            msg.contains("no user record", true) ||
                msg.contains("user-not-found", true) -> "Такого аккаунта нет — создайте его"
            msg.contains("already in use", true) ||
                msg.contains("email-already-in-use", true) -> "Этот email уже зарегистрирован — войдите"
            msg.contains("network", true) || msg.contains("UNAVAILABLE", true) ->
                "Нет связи. Duo работает офлайн, но первый вход требует интернета"
            msg.contains("badly formatted", true) || msg.contains("invalid-email", true) ->
                "Похоже, в email опечатка"
            msg.contains("Firebase ещё не настроен", true) -> firebaseHint()
            msg.isBlank() -> "Не получилось. Проверьте данные и попробуйте ещё раз"
            else -> "Не получилось: $msg"
        }
    }

    private fun firebaseHint() =
        "Firebase ещё не настроен. Добавьте app/google-services.json и пересоберите приложение"
}

data class AuthFormState(
    val signingUp: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null
)
