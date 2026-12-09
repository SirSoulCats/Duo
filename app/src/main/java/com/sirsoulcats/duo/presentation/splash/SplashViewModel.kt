package com.sirsoulcats.duo.presentation.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sirsoulcats.duo.domain.model.AuthState
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.model.StartDestination
import com.sirsoulcats.duo.domain.repository.AuthRepository
import com.sirsoulcats.duo.domain.usecase.ResolveStartDestinationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SplashUiState(
    val destination: StartDestination? = null,
    val errorKind: DuoErrorKind? = null,
)

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val resolveStartDestination: ResolveStartDestinationUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SplashUiState())
    val uiState: StateFlow<SplashUiState> = _uiState.asStateFlow()

    init {
        resolve()
    }

    fun retry() {
        _uiState.update { SplashUiState() }
        resolve()
    }

    fun signOutAndGoToLogin() {
        authRepository.signOut()
        _uiState.update { SplashUiState(destination = StartDestination.LOGIN) }
    }

    private fun resolve() {
        viewModelScope.launch {
            // Минимальная длительность Splash, чтобы не мигало при быстрой проверке сессии.
            delay(MIN_SPLASH_DURATION_MS)
            val authState = authRepository.authState.first { it !is AuthState.Checking }
            val session = if (authState is AuthState.SignedIn) {
                authRepository.restoreSession()
            } else {
                null
            }
            val restored = session?.isSuccess == true
            val errorKind = session?.exceptionOrNull()?.let { throwable ->
                (throwable as? DuoException)?.kind ?: DuoErrorKind.UNKNOWN
            }
            _uiState.update {
                it.copy(
                    destination = resolveStartDestination(authState, restored),
                    errorKind = errorKind,
                )
            }
        }
    }

    private companion object {
        const val MIN_SPLASH_DURATION_MS = 700L
    }
}
