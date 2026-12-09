package com.sirsoulcats.duo.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import com.sirsoulcats.duo.data.remote.firebase.toDuoException
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import com.sirsoulcats.duo.domain.repository.FcmTokenRepository
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FcmTokenRepositoryImpl @Inject constructor(
    private val messaging: FirebaseMessaging,
    private val firebaseAuth: FirebaseAuth,
    private val familyRepository: FamilyRepository,
) : FcmTokenRepository {

    override suspend fun syncCurrentToken(): Result<Unit> = try {
        saveTokenForCurrentUser(messaging.token.await())
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }

    override suspend fun saveTokenForCurrentUser(token: String): Result<Unit> = try {
        val uid = firebaseAuth.currentUser?.uid
        if (uid == null) Result.success(Unit) else familyRepository.updateFcmToken(uid, token)
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }
}
