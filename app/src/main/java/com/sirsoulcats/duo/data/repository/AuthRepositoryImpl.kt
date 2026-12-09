package com.sirsoulcats.duo.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.sirsoulcats.duo.data.local.SessionPreferences
import com.sirsoulcats.duo.data.remote.firebase.toDuoException
import com.sirsoulcats.duo.di.DuoQualifiers
import com.sirsoulcats.duo.domain.model.AuthState
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.model.FamilyMember
import com.sirsoulcats.duo.domain.model.FamilySource
import com.sirsoulcats.duo.domain.repository.AuthRepository
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import com.sirsoulcats.duo.domain.usecase.FamilyMembershipVerifier
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val firebaseAuth: FirebaseAuth,
    private val familyRepository: FamilyRepository,
    private val sessionPreferences: SessionPreferences,
    @Named(DuoQualifiers.FAMILY_ID) private val familyId: String,
) : AuthRepository {

    override val authState: Flow<AuthState> = callbackFlow<AuthState> {
        trySend(AuthState.Checking)
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val user = auth.currentUser
            val state = if (user == null) {
                AuthState.SignedOut
            } else {
                AuthState.SignedIn(user.uid, user.email.orEmpty(), familyId)
            }
            trySend(state)
        }
        firebaseAuth.addAuthStateListener(listener)
        awaitClose { firebaseAuth.removeAuthStateListener(listener) }
    }

    override val lastEmail: Flow<String> = sessionPreferences.lastEmail

    override suspend fun signIn(email: String, password: String): Result<FamilyMember> = try {
        val user = firebaseAuth.signInWithEmailAndPassword(email, password).await().user
            ?: throw DuoException(DuoErrorKind.UNKNOWN, "Firebase не вернул пользователя")
        val session = verifySession(user.uid, user.email.orEmpty(), FamilySource.SERVER)
        if (session.isFailure) {
            // Не оставляем в приложении аккаунт, который не состоит в семье.
            firebaseAuth.signOut()
            throw session.exceptionOrNull() ?: DuoException(DuoErrorKind.ACCESS_DENIED)
        }
        sessionPreferences.saveLastEmail(email)
        session
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }

    override suspend fun restoreSession(): Result<FamilyMember> = try {
        val user = firebaseAuth.currentUser
            ?: throw DuoException(DuoErrorKind.ACCESS_DENIED, "Сессия Firebase отсутствует")
        verifySession(user.uid, user.email.orEmpty(), FamilySource.CACHE)
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }

    override fun signOut() {
        firebaseAuth.signOut()
    }

    /** Общая проверка: документ семьи → членство → документ участника. */
    private suspend fun verifySession(
        uid: String,
        email: String,
        preferredSource: FamilySource,
    ): Result<FamilyMember> = try {
        val family: Family = familyRepository.loadFamily(preferredSource).getOrElse { error ->
            // Офлайн-first: если сервер недоступен, используем сохранённый документ семьи.
            if (preferredSource == FamilySource.SERVER) {
                familyRepository.loadFamily(FamilySource.CACHE).getOrThrow()
            } else {
                throw error
            }
        }
        FamilyMembershipVerifier.verify(family, uid).getOrThrow()
        val member = familyRepository.ensureMember(uid, email).getOrThrow()
        Result.success(member)
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }
}
