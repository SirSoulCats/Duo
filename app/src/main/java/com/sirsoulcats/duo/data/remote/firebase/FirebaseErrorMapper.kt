package com.sirsoulcats.duo.data.remote.firebase

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException

/** Превращает исключения Firebase в доменные ошибки, понятные UI. */
internal fun Throwable.toDuoException(): DuoException = when (this) {
    is DuoException -> this
    is FirebaseNetworkException -> DuoException(DuoErrorKind.NETWORK, message)
    is FirebaseAuthInvalidUserException,
    is FirebaseAuthInvalidCredentialsException,
    -> DuoException(DuoErrorKind.INVALID_CREDENTIALS, message)
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> DuoException(DuoErrorKind.ACCESS_DENIED, message)
        FirebaseFirestoreException.Code.UNAVAILABLE -> DuoException(DuoErrorKind.NETWORK, message)
        FirebaseFirestoreException.Code.NOT_FOUND -> DuoException(DuoErrorKind.NOT_FOUND, message)
        else -> DuoException(DuoErrorKind.UNKNOWN, message)
    }
    else -> DuoException(DuoErrorKind.UNKNOWN, message)
}
