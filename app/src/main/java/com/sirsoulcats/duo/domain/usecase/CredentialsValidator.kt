package com.sirsoulcats.duo.domain.usecase

/** Чистая логика валидации формы входа — удобно тестировать без Android. */
object CredentialsValidator {
    const val MIN_PASSWORD_LENGTH = 6

    private val EMAIL_PATTERN = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    sealed interface Outcome {
        data class Valid(val email: String, val password: String) : Outcome
        data object EmptyEmail : Outcome
        data object InvalidEmail : Outcome
        data object EmptyPassword : Outcome
        data object ShortPassword : Outcome
    }

    fun validate(email: String, password: String): Outcome {
        val normalizedEmail = email.trim()
        return when {
            normalizedEmail.isEmpty() -> Outcome.EmptyEmail
            !EMAIL_PATTERN.matches(normalizedEmail) -> Outcome.InvalidEmail
            password.isEmpty() -> Outcome.EmptyPassword
            password.length < MIN_PASSWORD_LENGTH -> Outcome.ShortPassword
            else -> Outcome.Valid(normalizedEmail, password)
        }
    }
}
