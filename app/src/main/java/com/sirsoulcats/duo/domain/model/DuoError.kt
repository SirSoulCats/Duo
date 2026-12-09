package com.sirsoulcats.duo.domain.model

/** Типы ошибок, которые понимает UI. Доменный слой не зависит от Android и Firebase. */
enum class DuoErrorKind {
    NETWORK,
    INVALID_CREDENTIALS,
    ACCESS_DENIED,
    NOT_FOUND,
    UNKNOWN,
}

/** Обёртка над ошибкой: позволяет безопасно передавать её через Kotlin Result и Flow. */
class DuoException(
    val kind: DuoErrorKind,
    detail: String? = null,
) : Exception(detail ?: kind.name)
