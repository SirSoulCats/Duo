package com.sirsoulcats.duo.domain.repository

interface FcmTokenRepository {
    suspend fun syncCurrentToken(): Result<Unit>

    suspend fun saveTokenForCurrentUser(token: String): Result<Unit>
}
