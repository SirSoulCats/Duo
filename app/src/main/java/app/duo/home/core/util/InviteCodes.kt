package app.duo.home.core.util

import kotlin.random.Random

/** Коды приглашения и payload QR-кода для сопряжения пары. */
object InviteCodes {
    const val SCHEME = "duo"
    const val HOST = "join"
    private const val PARAM_FAMILY = "family"
    private const val PARAM_CODE = "code"

    /** 4-значный код без ведущих нулей-«путаниц»: 1000..9999. */
    fun generate(random: Random = Random.Default): String = random.nextInt(1000, 10000).toString()

    fun isValidCode(code: String): Boolean = code.length == 4 && code.all { it.isDigit() }

    fun buildQrPayload(familyId: String, code: String): String =
        "$SCHEME://$HOST?$PARAM_FAMILY=$familyId&$PARAM_CODE=$code"

    data class JoinPayload(val familyId: String, val code: String)

    /** Разбирает `duo://join?family=...&code=1234`. Возвращает null для чужих QR. */
    fun parseQrPayload(raw: String?): JoinPayload? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (!trimmed.startsWith("$SCHEME://$HOST", ignoreCase = true)) return null
        val query = trimmed.substringAfter('?', missingDelimiterValue = "")
        if (query.isBlank()) return null
        val params = query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null else part.substring(0, idx) to part.substring(idx + 1)
        }.toMap()
        val family = params[PARAM_FAMILY]?.takeIf { it.isNotBlank() } ?: return null
        val code = params[PARAM_CODE]?.takeIf { isValidCode(it) } ?: return null
        return JoinPayload(family, code)
    }
}
