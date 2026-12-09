package app.duo.home.data.repository

import app.duo.home.data.remote.FirestoreMappers
import app.duo.home.di.IoDispatcher
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.model.DuoFamily
import app.duo.home.domain.model.FamilyMember
import app.duo.home.domain.model.FamilySnapshot
import app.duo.home.domain.model.InviteCode
import app.duo.home.domain.repository.FamilyError
import app.duo.home.domain.repository.FamilyRepository
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class FamilyRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    @IoDispatcher private val io: CoroutineDispatcher
) : FamilyRepository {

    private val users get() = firestore.collection(FirestoreMappers.COLLECTION_USERS)
    private val families get() = firestore.collection(FirestoreMappers.COLLECTION_FAMILIES)

    override fun observeFamily(uid: String): Flow<FamilySnapshot?> =
        familyIdFlow(uid).flatMapLatest { familyId ->
            if (familyId == null) {
                flowOf<FamilySnapshot?>(null)
            } else {
                combine(familyFlow(familyId), membersFlow(familyId)) { family, members ->
                    if (family == null) null else FamilySnapshot(family = family, members = members)
                }
            }
        }

    override suspend fun createFamily(
        uid: String,
        displayName: String,
        avatarColorArgb: Long
    ): Result<String> = withContext(io) {
        // Код должен быть уникальным: пробуем несколько раз, прежде чем сдаться.
        var code = InviteCode.generate()
        var attempt = 0
        while (attempt < MAX_CODE_ATTEMPTS) {
            val alreadyTaken = families
                .whereEqualTo(FirestoreMappers.FIELD_INVITE_CODE, code)
                .limit(1)
                .get()
                .await()
                .documents
                .isNotEmpty()
            if (!alreadyTaken) break
            code = InviteCode.generate()
            attempt++
        }

        runCatching {
            val now = System.currentTimeMillis()
            val familyRef = families.document()
            val family = DuoFamily(
                id = familyRef.id,
                name = "Наша семья",
                inviteCode = code,
                createdAt = now,
                createdByUid = uid
            )
            val member = FamilyMember(
                uid = uid,
                displayName = displayName,
                avatarColorArgb = avatarColorArgb,
                joinedAt = now
            )
            firestore.runBatch { batch ->
                batch.set(familyRef, FirestoreMappers.familyToMap(family))
                batch.set(
                    familyRef.collection(FirestoreMappers.COLLECTION_MEMBERS).document(uid),
                    FirestoreMappers.memberToMap(member)
                )
                batch.set(
                    users.document(uid),
                    mapOf(
                        FirestoreMappers.FIELD_FAMILY_ID to familyRef.id,
                        "updatedAt" to now
                    ),
                    SetOptions.merge()
                )
            }.await()
            familyRef.id
        }.mapError()
    }

    override suspend fun joinFamily(
        uid: String,
        inviteCode: String,
        displayName: String,
        avatarColorArgb: Long
    ): Result<String> = withContext(io) {
        val code = InviteCode.normalize(inviteCode)
        if (!InviteCode.isValid(code)) {
            return@withContext Result.failure(FamilyError.InviteCodeNotFound)
        }
        runCatching {
            val found = families.whereEqualTo(FirestoreMappers.FIELD_INVITE_CODE, code)
                .limit(1)
                .get()
                .await()
                .documents
                .firstOrNull()
                ?: throw FamilyError.InviteCodeNotFound

            val familyRef = found.reference
            val now = System.currentTimeMillis()

            firestore.runTransaction<String> { transaction ->
                val members = transaction.get(
                    familyRef.collection(FirestoreMappers.COLLECTION_MEMBERS)
                )
                val alreadyInside = members.documents.any { it.id == uid }
                if (!alreadyInside && members.size() >= MAX_MEMBERS) {
                    throw FamilyError.FamilyIsFull
                }
                val member = FamilyMember(
                    uid = uid,
                    displayName = displayName,
                    avatarColorArgb = avatarColorArgb,
                    joinedAt = now
                )
                transaction.set(
                    familyRef.collection(FirestoreMappers.COLLECTION_MEMBERS).document(uid),
                    FirestoreMappers.memberToMap(member)
                )
                transaction.set(
                    users.document(uid),
                    mapOf(
                        FirestoreMappers.FIELD_FAMILY_ID to familyRef.id,
                        "updatedAt" to now
                    ),
                    SetOptions.merge()
                )
                familyRef.id
            }.await()
        }.mapError()
    }

    override suspend fun registerDevice(
        uid: String,
        familyId: String,
        device: DeviceInfo
    ): Result<Unit> = withContext(io) {
        runCatching {
            val memberRef = families.document(familyId)
                .collection(FirestoreMappers.COLLECTION_MEMBERS)
                .document(uid)

            firestore.runTransaction<String> { transaction ->
                val snapshot = transaction.get(memberRef)
                val existing = snapshot.memberDevices()
                val upserted = existing.filterNot { it.deviceId == device.deviceId } + device
                val normalized = normalizePrimary(upserted, preferredId = device.deviceId)
                val payload = mutableMapOf<String, Any?>(
                    FirestoreMappers.FIELD_DEVICES to normalized.map { it.toMap() },
                    FirestoreMappers.FIELD_ACTIVE_STATUS_DEVICE_ID to
                        normalized.firstOrNull { it.isPrimaryForStatus }?.deviceId
                )
                if (!snapshot.exists()) {
                    payload[FirestoreMappers.FIELD_DISPLAY_NAME] =
                        snapshot.getString(FirestoreMappers.FIELD_DISPLAY_NAME) ?: "Участник Duo"
                    payload["joinedAt"] = System.currentTimeMillis()
                }
                transaction.set(memberRef, payload, SetOptions.merge())
                memberRef.path
            }.await()
            Unit
        }.mapError()
    }

    override suspend fun setPrimaryDevice(
        uid: String,
        familyId: String,
        deviceId: String
    ): Result<Unit> = withContext(io) {
        runCatching {
            val memberRef = families.document(familyId)
                .collection(FirestoreMappers.COLLECTION_MEMBERS)
                .document(uid)

            firestore.runTransaction<String> { transaction ->
                val snapshot = transaction.get(memberRef)
                val devices = snapshot.memberDevices()
                    .map { it.copy(isPrimaryForStatus = it.deviceId == deviceId) }
                transaction.set(
                    memberRef,
                    mapOf(
                        FirestoreMappers.FIELD_DEVICES to devices.map { it.toMap() },
                        FirestoreMappers.FIELD_ACTIVE_STATUS_DEVICE_ID to deviceId
                    ),
                    SetOptions.merge()
                )
                memberRef.path
            }.await()
            Unit
        }.mapError()
    }

    override suspend fun touchDevice(uid: String, familyId: String, deviceId: String) {
        withContext(io) {
            runCatching {
                val memberRef = families.document(familyId)
                    .collection(FirestoreMappers.COLLECTION_MEMBERS)
                    .document(uid)
                firestore.runTransaction<String> { transaction ->
                    val snapshot = transaction.get(memberRef)
                    if (!snapshot.exists()) return@runTransaction memberRef.path
                    val devices = snapshot.memberDevices().map {
                        if (it.deviceId == deviceId) it.copy(lastActiveAt = System.currentTimeMillis()) else it
                    }
                    transaction.set(
                        memberRef,
                        mapOf(FirestoreMappers.FIELD_DEVICES to devices.map { it.toMap() }),
                        SetOptions.merge()
                    )
                    memberRef.path
                }.await()
            }
        }
    }

    // ---------------------------------------------------------------- listeners

    private fun familyIdFlow(uid: String): Flow<String?> = callbackFlow {
        val registration = users.document(uid).addSnapshotListener { snapshot, _ ->
            trySend(snapshot?.getString(FirestoreMappers.FIELD_FAMILY_ID))
        }
        awaitClose { registration.remove() }
    }.distinctUntilChanged()

    private fun familyFlow(familyId: String): Flow<DuoFamily?> = callbackFlow {
        val registration = families.document(familyId).addSnapshotListener { snapshot, _ ->
            trySend(snapshot?.let(FirestoreMappers::familyFrom))
        }
        awaitClose { registration.remove() }
    }

    private fun membersFlow(familyId: String): Flow<List<FamilyMember>> = callbackFlow {
        val query: Query = families.document(familyId).collection(FirestoreMappers.COLLECTION_MEMBERS)
        val registration = query.addSnapshotListener { snapshot, _ ->
            val members = snapshot?.documents?.mapNotNull(FirestoreMappers::memberFrom).orEmpty()
            trySend(members.sortedBy { it.joinedAt })
        }
        awaitClose { registration.remove() }
    }

    // ------------------------------------------------------------------ helpers

    private fun DocumentSnapshot.memberDevices(): List<DeviceInfo> =
        FirestoreMappers.devicesFrom(get(FirestoreMappers.FIELD_DEVICES))

    /** Ровно один «основной» телефон: приоритет — тот, о котором только что узнали. */
    private fun normalizePrimary(devices: List<DeviceInfo>, preferredId: String?): List<DeviceInfo> {
        if (devices.isEmpty()) return devices
        val currentPrimary = devices.firstOrNull { it.isPrimaryForStatus }?.deviceId
        val primaryId = when {
            preferredId != null && devices.any { it.deviceId == preferredId } &&
                currentPrimary == null -> preferredId
            currentPrimary != null -> currentPrimary
            else -> devices.first().deviceId
        }
        return devices.map { it.copy(isPrimaryForStatus = it.deviceId == primaryId) }
    }

    private fun <T> Result<T>.mapError(): Result<T> = fold(
        onSuccess = { Result.success(it) },
        onFailure = { throwable ->
            val mapped = when (throwable) {
                is FamilyError -> throwable
                else -> {
                    val message = throwable.message.orEmpty()
                    when {
                        message.contains("network", ignoreCase = true) ||
                            message.contains("UNAVAILABLE", ignoreCase = true) -> FamilyError.Network
                        else -> FamilyError.Unknown
                    }
                }
            }
            Result.failure(mapped)
        }
    )

    private companion object {
        const val MAX_MEMBERS = 2
        const val MAX_CODE_ATTEMPTS = 5
    }
}
