package com.sirsoulcats.duo.presentation.core

import androidx.annotation.StringRes
import com.sirsoulcats.duo.R
import com.sirsoulcats.duo.domain.model.DuoErrorKind

@StringRes
fun DuoErrorKind.messageRes(): Int = when (this) {
    DuoErrorKind.NETWORK -> R.string.error_network
    DuoErrorKind.INVALID_CREDENTIALS -> R.string.error_invalid_credentials
    DuoErrorKind.ACCESS_DENIED -> R.string.error_access_denied
    DuoErrorKind.NOT_FOUND -> R.string.error_not_found
    DuoErrorKind.UNKNOWN -> R.string.error_unknown
}
