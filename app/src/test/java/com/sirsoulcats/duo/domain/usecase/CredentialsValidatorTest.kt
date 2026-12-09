package com.sirsoulcats.duo.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialsValidatorTest {

    @Test
    fun `valid credentials are trimmed and returned`() {
        val outcome = CredentialsValidator.validate("  duo@example.com  ", "secret1")

        assertTrue(outcome is CredentialsValidator.Outcome.Valid)
        val valid = outcome as CredentialsValidator.Outcome.Valid
        assertEquals("duo@example.com", valid.email)
        assertEquals("secret1", valid.password)
    }

    @Test
    fun `empty email is rejected`() {
        assertEquals(
            CredentialsValidator.Outcome.EmptyEmail,
            CredentialsValidator.validate("   ", "secret1"),
        )
    }

    @Test
    fun `email without domain is rejected`() {
        assertEquals(
            CredentialsValidator.Outcome.InvalidEmail,
            CredentialsValidator.validate("duo@localhost", "secret1"),
        )
    }

    @Test
    fun `empty password is rejected`() {
        assertEquals(
            CredentialsValidator.Outcome.EmptyPassword,
            CredentialsValidator.validate("duo@example.com", ""),
        )
    }

    @Test
    fun `short password is rejected`() {
        assertEquals(
            CredentialsValidator.Outcome.ShortPassword,
            CredentialsValidator.validate("duo@example.com", "12345"),
        )
    }
}
