package com.sirsoulcats.duo.domain.usecase

import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.model.Family

/** Проверяет, что пользователь входит ровно в двухучастниковую семью. */
object FamilyMembershipVerifier {
    fun verify(family: Family?, uid: String): Result<Family> {
        if (family == null) {
            return Result.failure(DuoException(DuoErrorKind.NOT_FOUND))
        }
        if (!family.isComplete) {
            return Result.failure(
                DuoException(
                    DuoErrorKind.ACCESS_DENIED,
                    "В документе семьи должно быть ровно два уникальных участника",
                ),
            )
        }
        if (!family.isMember(uid)) {
            return Result.failure(
                DuoException(
                    DuoErrorKind.ACCESS_DENIED,
                    "UID $uid отсутствует в memberUids",
                ),
            )
        }
        return Result.success(family)
    }
}
