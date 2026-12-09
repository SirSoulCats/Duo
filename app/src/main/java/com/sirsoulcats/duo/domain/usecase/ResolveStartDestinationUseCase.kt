package com.sirsoulcats.duo.domain.usecase

import com.sirsoulcats.duo.domain.model.AuthState
import com.sirsoulcats.duo.domain.model.StartDestination
import javax.inject.Inject

/** Определяет стартовый экран: без подтверждённой семьи вход в приложение закрыт. */
class ResolveStartDestinationUseCase @Inject constructor() {
    operator fun invoke(state: AuthState, familyRestored: Boolean): StartDestination = when (state) {
        AuthState.Checking -> StartDestination.SPLASH
        AuthState.SignedOut -> StartDestination.LOGIN
        is AuthState.SignedIn -> if (familyRestored) StartDestination.HOME else StartDestination.SPLASH
    }
}
