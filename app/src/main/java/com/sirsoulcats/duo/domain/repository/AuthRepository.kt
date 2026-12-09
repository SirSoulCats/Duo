package com.sirsoulcats.duo.domain.repository

import com.sirsoulcats.duo.domain.model.AuthState
import com.sirsoulcats.duo.domain.model.FamilyMember
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val authState: Flow<AuthState>

    /** Последний успешно использованный e-mail для удобного повторного входа. */
    val lastEmail: Flow<String>

    suspend fun signIn(email: String, password: String): Result<FamilyMember>

    /** Восстановление сессии: проверяем семью по кэшу, затем по серверу. */
    suspend fun restoreSession(): Result<FamilyMember>

    fun signOut()
}
