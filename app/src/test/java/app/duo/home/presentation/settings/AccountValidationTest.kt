package app.duo.home.presentation.settings

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AccountValidationTest {

    @Test
    fun `valid email passes`() {
        assertNull(AccountValidation.emailError("duo@example.com"))
    }

    @Test
    fun `broken email gets friendly error`() {
        assertNotNull(AccountValidation.emailError("duo.example.com"))
        assertNotNull(AccountValidation.emailError(""))
    }

    @Test
    fun `short password rejected`() {
        assertNotNull(AccountValidation.passwordError("12345"))
        assertNull(AccountValidation.passwordError("123456"))
    }

    @Test
    fun `name required`() {
        assertNotNull(AccountValidation.nameError(" "))
        assertNull(AccountValidation.nameError("Аня"))
    }

    @Test
    fun `family code validation`() {
        assertNull(AccountValidation.familyIdError("AbCdEfGhIjKlMnOpQrSt"))
        assertNotNull(AccountValidation.familyIdError("short"))
        assertNotNull(AccountValidation.familyIdError("has spaces in it"))
    }
}
