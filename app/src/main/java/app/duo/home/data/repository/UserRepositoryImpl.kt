package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toMemberOrNull
import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.DeviceRegistration
import app.duo.home.domain.repository.UserRepository
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: AuthRepository,
    private val localState: LocalStatePreferences,
) : UserRepository {

    private fun userDoc(uid: String): DocumentReference = db.collection(FirestorePaths.USERS).document(uid)

    private fun memberDoc(familyId: String, uid: String): DocumentReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(FirestorePaths.MEMBERS).document(uid)

    private fun requireUid(): String = auth.currentUid ?: throw IllegalStateException("Сначала нужно войти в аккаунт")

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observeMe(): Flow<Member?> = auth.authState().flatMapLatest { uid ->
        if (uid == null) flowOf(null) else observeUser(uid)
    }

    private fun observeUser(uid: String): Flow<Member?> = callbackFlow {
        val registration = userDoc(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(null)
                return@addSnapshotListener
            }
            trySend(snapshot?.takeIf { it.exists() }?.toMemberOrNull())
        }
        awaitClose { registration.remove() }
    }

    override suspend fun getMe(): Member? {
        val uid = auth.currentUid ?: return null
        return runCatching { userDoc(uid).get().await().toMemberOrNull() }.getOrNull()
    }

    override suspend fun saveProfile(member: Member): Result<Member> = runCatching {
        val uid = requireUid()
        val now = Dates.now()
        val existing = getMe()
        val merged = member.copy(
            uid = uid,
            email = auth.currentEmail.orEmpty(),
            familyId = member.familyId.ifBlank { existing?.familyId.orEmpty() },
            devices = if (member.devices.isEmpty()) existing?.devices.orEmpty() else member.devices,
            activeStatusDeviceId = member.activeStatusDeviceId.ifBlank { existing?.activeStatusDeviceId.orEmpty() },
            createdAt = existing?.createdAt?.takeIf { it > 0 } ?: now,
            updatedAt = now,
        )
        userDoc(uid).set(merged, SetOptions.merge()).await()
        if (merged.familyId.isNotBlank()) {
            memberDoc(merged.familyId, uid).set(profileMirror(merged), SetOptions.merge()).await()
        }
        merged
    }

    /** Поля профиля, которые зеркалятся партнёру. Прозвище от партнёра не трогаем. */
    private fun profileMirror(m: Member): Map<String, Any?> = mapOf(
        "uid" to m.uid,
        "displayName" to m.displayName,
        "affectionateTitle" to m.affectionateTitle,
        "avatarBase64Webp" to m.avatarBase64Webp,
        "avatarColorHex" to m.avatarColorHex,
        "birthDate" to m.birthDate,
        "activeStatusDeviceId" to m.activeStatusDeviceId,
        "devices" to m.devices,
        "familyId" to m.familyId,
        "email" to m.email,
        "updatedAt" to m.updatedAt,
    )

    override suspend fun currentDeviceId(): String = localState.deviceId()

    override suspend fun registerCurrentDevice(): Result<DeviceRegistration> = runCatching {
        val uid = requireUid()
        val deviceId = localState.deviceId()
        val deviceName = localState.deviceName()
        val token = withTimeoutOrNull(4_000) {
            runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
        }.orEmpty()
        val now = Dates.now()

        val me = getMe() ?: Member(uid = uid, email = auth.currentEmail.orEmpty(), createdAt = now)
        val existingDevice = me.devices.firstOrNull { it.deviceId == deviceId }
        val isNew = existingDevice == null
        val isFirstDevice = me.devices.isEmpty()

        val updatedDevice = DeviceInfo(
            deviceId = deviceId,
            name = deviceName,
            fcmToken = token.ifBlank { existingDevice?.fcmToken.orEmpty() },
            isPrimaryForStatus = existingDevice?.isPrimaryForStatus ?: isFirstDevice,
            lastActiveAt = now,
        )
        val devices = me.devices.filter { it.deviceId != deviceId } + updatedDevice
        val active = me.activeStatusDeviceId.ifBlank { if (isFirstDevice) deviceId else "" }
        val updated = me.copy(devices = devices, activeStatusDeviceId = active, updatedAt = now)

        userDoc(uid).set(
            mapOf(
                "uid" to uid,
                "email" to updated.email,
                "devices" to devices,
                "activeStatusDeviceId" to active,
                "updatedAt" to now,
                "createdAt" to (me.createdAt.takeIf { it > 0 } ?: now),
            ),
            SetOptions.merge(),
        ).await()
        if (updated.familyId.isNotBlank()) {
            memberDoc(updated.familyId, uid).set(
                mapOf("devices" to devices, "activeStatusDeviceId" to active, "updatedAt" to now),
                SetOptions.merge(),
            ).await()
        }
        DeviceRegistration(member = updated, isNewDevice = isNew && me.isProfileComplete, device = updatedDevice)
    }

    override suspend fun setPrimaryDevice(deviceId: String): Result<Unit> = runCatching {
        val uid = requireUid()
        val me = getMe() ?: throw IllegalStateException("Профиль ещё не создан")
        val devices = me.devices.map { it.copy(isPrimaryForStatus = it.deviceId == deviceId) }
        val patch = mapOf("devices" to devices, "activeStatusDeviceId" to deviceId, "updatedAt" to Dates.now())
        userDoc(uid).set(patch, SetOptions.merge()).await()
        if (me.familyId.isNotBlank()) memberDoc(me.familyId, uid).set(patch, SetOptions.merge()).await()
    }

    override suspend fun removeDevice(deviceId: String): Result<Unit> = runCatching {
        val uid = requireUid()
        val me = getMe() ?: throw IllegalStateException("Профиль ещё не создан")
        val devices = me.devices.filter { it.deviceId != deviceId }
        val active = if (me.activeStatusDeviceId == deviceId) devices.maxByOrNull { it.lastActiveAt }?.deviceId.orEmpty() else me.activeStatusDeviceId
        val fixed = devices.map { it.copy(isPrimaryForStatus = it.deviceId == active) }
        val patch = mapOf("devices" to fixed, "activeStatusDeviceId" to active, "updatedAt" to Dates.now())
        userDoc(uid).set(patch, SetOptions.merge()).await()
        if (me.familyId.isNotBlank()) memberDoc(me.familyId, uid).set(patch, SetOptions.merge()).await()
    }

    override suspend fun updateFcmToken(token: String): Result<Unit> = runCatching {
        val uid = auth.currentUid ?: return@runCatching
        val me = getMe() ?: return@runCatching
        val deviceId = localState.deviceId()
        if (me.devices.none { it.deviceId == deviceId }) return@runCatching
        val devices = me.devices.map { if (it.deviceId == deviceId) it.copy(fcmToken = token, lastActiveAt = Dates.now()) else it }
        val patch = mapOf("devices" to devices, "updatedAt" to Dates.now())
        userDoc(uid).set(patch, SetOptions.merge()).await()
        if (me.familyId.isNotBlank()) memberDoc(me.familyId, uid).set(patch, SetOptions.merge()).await()
    }

    override suspend fun setPartnerNickname(familyId: String, partnerUid: String, nickname: String): Result<Unit> = runCatching {
        memberDoc(familyId, partnerUid).set(
            mapOf("customNicknameByPartner" to nickname.trim(), "updatedAt" to Dates.now()),
            SetOptions.merge(),
        ).await()
        Unit
    }
}
