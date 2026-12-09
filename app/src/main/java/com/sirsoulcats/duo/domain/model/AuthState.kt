package com.sirsoulcats.duo.domain.model

/** Состояние Firebase Auth. Проверка принадлежности к семье выполняется отдельно. */
sealed interface AuthState {
    data object Checking : AuthState

    data object SignedOut : AuthState

    data class SignedIn(
        val uid: String,
        val email: String,
        val familyId: String,
    ) : AuthState
}

/** Куда должен перейти Splash после проверки сессии. */
enum class StartDestination {
    SPLASH,
    LOGIN,
    HOME,
}
