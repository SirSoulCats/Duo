package com.sirsoulcats.duo.domain.usecase

import com.sirsoulcats.duo.domain.model.AuthState
import com.sirsoulcats.duo.domain.model.StartDestination
import org.junit.Assert.assertEquals
import org.junit.Test

class ResolveStartDestinationUseCaseTest {

    private val useCase = ResolveStartDestinationUseCase()

    @Test
    fun `checking keeps splash`() {
        assertEquals(StartDestination.SPLASH, useCase(AuthState.Checking, familyRestored = false))
    }

    @Test
    fun `signed out goes to login`() {
        assertEquals(StartDestination.LOGIN, useCase(AuthState.SignedOut, familyRestored = false))
    }

    @Test
    fun `signed in with restored family goes home`() {
        val state = AuthState.SignedIn("uid", "duo@example.com", "duo-family")

        assertEquals(StartDestination.HOME, useCase(state, familyRestored = true))
    }

    @Test
    fun `signed in without family stays on splash`() {
        val state = AuthState.SignedIn("uid", "duo@example.com", "duo-family")

        assertEquals(StartDestination.SPLASH, useCase(state, familyRestored = false))
    }
}
