package com.sirsoulcats.duo.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.sirsoulcats.duo.data.remote.firebase.toDuoException
import com.sirsoulcats.duo.data.remote.firebase.toFamily
import com.sirsoulcats.duo.data.remote.firebase.toMember
import com.sirsoulcats.duo.di.DuoQualifiers
import com.sirsoulcats.duo.domain.model.DuoErrorKind
import com.sirsoulcats.duo.domain.model.DuoException
import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.model.FamilyMember
import com.sirsoulcats.duo.domain.model.FamilySource
import com.sirsoulcats.duo.domain.repository.FamilyRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class FamilyRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    @Named(DuoQualifiers.FAMILY_ID) private val familyId: String,
) : FamilyRepository {

    private fun familyDocument() = firestore.collection(COLLECTION_FAMILIES).document(familyId)

    private fun membersCollection() = familyDocument().collection(COLLECTION_MEMBERS)

    override fun observeFamily(): Flow<Result<Family>> = callbackFlow<Result<Family>> {
        val registration = familyDocument().addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(Result.failure(error.toDuoException()))
                return@addSnapshotListener
            }
            val family = snapshot?.toFamily(familyId)
            val result = if (family != null) {
                Result.success(family)
            } else {
                Result.failure(DuoException(DuoErrorKind.NOT_FOUND))
            }
            trySend(result)
        }
        awaitClose { registration.remove() }
    }.catch { error -> emit(Result.failure(error.toDuoException())) }

    override fun observeMembers(): Flow<Result<List<FamilyMember>>> = callbackFlow<Result<List<FamilyMember>>> {
        val registration = membersCollection().addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(Result.failure(error.toDuoException()))
                return@addSnapshotListener
            }
            val members = snapshot?.documents.orEmpty().map { document -> document.toMember(document.id) }
            trySend(Result.success(members))
        }
        awaitClose { registration.remove() }
    }.catch { error -> emit(Result.failure(error.toDuoException())) }

    override suspend fun loadFamily(source: FamilySource): Result<Family> = try {
        val snapshot = familyDocument().get(source.toFirestoreSource()).await()
        val family = snapshot.toFamily(familyId)
            ?: throw DuoException(DuoErrorKind.NOT_FOUND, "Документ семьи $familyId не найден")
        Result.success(family)
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }

    override suspend fun refreshFamily(): Result<Family> = loadFamily(FamilySource.SERVER)

    override suspend fun ensureMember(uid: String, email: String): Result<FamilyMember> = try {
        val document = membersCollection().document(uid)
        // Читаем именно кэш: при первом офлайн-входе запись уйдёт в локальную очередь Firestore.
        val cached = document.get(Source.CACHE).await()
        if (!cached.exists()) {
            val data = mapOf(
                FIELD_UID to uid,
                FIELD_DISPLAY_NAME to email.substringBefore('@').ifBlank { "Участник" },
                FIELD_AVATAR_COLOR to DEFAULT_AVATAR_COLOR,
                FIELD_FCM_TOKEN to "",
                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            )
            document.set(data, SetOptions.merge()).await()
        }
        val member = document.get(Source.CACHE).await().toMember(uid)
        Result.success(member)
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }

    override suspend fun updateFcmToken(uid: String, token: String): Result<Unit> = try {
        membersCollection().document(uid).set(
            mapOf(
                FIELD_UID to uid,
                FIELD_FCM_TOKEN to token,
                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
        Result.success(Unit)
    } catch (error: Exception) {
        Result.failure(error.toDuoException())
    }

    private fun FamilySource.toFirestoreSource(): Source = when (this) {
        FamilySource.DEFAULT -> Source.DEFAULT
        FamilySource.CACHE -> Source.CACHE
        FamilySource.SERVER -> Source.SERVER
    }

    private companion object {
        const val COLLECTION_FAMILIES = "families"
        const val COLLECTION_MEMBERS = "members"
        const val FIELD_UID = "uid"
        const val FIELD_DISPLAY_NAME = "displayName"
        const val FIELD_AVATAR_COLOR = "avatarColor"
        const val FIELD_FCM_TOKEN = "fcmToken"
        const val FIELD_UPDATED_AT = "updatedAt"
        const val DEFAULT_AVATAR_COLOR = "#FFFFFF"
    }
}
