package app.duo.home.data.firestore

import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.model.DuoStatus
import app.duo.home.domain.model.DuoUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FamilyRepositoryImpl @Inject constructor(
    private val firebase: FirebaseClient,
) : FamilyRepository {

    private val db: FirebaseFirestore?
        get() = firebase.firestore

    private fun family(familyId: String) = db?.collection("families")?.document(familyId)

    override fun members(familyId: String): Flow<List<DuoUser>> = callbackFlow {
        val ref = family(familyId)?.collection("members")
        if (ref == null) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = ref.addSnapshotListener { snapshot, _ ->
            val users = snapshot?.documents?.map { doc ->
                DuoUser(
                    uid = doc.getString("uid") ?: doc.id,
                    email = doc.getString("email") ?: "",
                    displayName = doc.getString("displayName") ?: "",
                    familyId = familyId,
                    avatarColor = (doc.getLong("avatarColor") ?: 0xFFE2734F).toLong(),
                    emoji = doc.getString("emoji") ?: "🏠",
                    devices = (doc.get("devices") as? List<*>)?.mapNotNull { raw ->
                        (raw as? Map<*, *>)?.let { m ->
                            DeviceInfo(
                                deviceId = m["deviceId"] as? String ?: "",
                                name = m["name"] as? String ?: "",
                                model = m["model"] as? String ?: "",
                                manufacturer = m["manufacturer"] as? String ?: "",
                                fcmToken = m["fcmToken"] as? String,
                                isPrimaryForStatus = m["isPrimaryForStatus"] as? Boolean ?: false,
                                appVersion = m["appVersion"] as? String ?: "",
                            )
                        }
                    } ?: emptyList(),
                )
            } ?: emptyList()
            trySend(users.sortedBy { it.createdAt })
        }
        awaitClose { listener.remove() }
    }

    override fun status(familyId: String, userId: String): Flow<DuoStatus?> = callbackFlow {
        val ref = family(familyId)?.collection("statuses")?.document(userId)
        if (ref == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = ref.addSnapshotListener { snapshot, _ ->
            val data = snapshot?.data
            trySend(
                data?.let {
                    DuoStatus(
                        userId = userId,
                        statusText = it["statusText"] as? String ?: "",
                        emoji = it["emoji"] as? String ?: "🏠",
                        presetKey = it["presetKey"] as? String ?: "custom",
                        etaMinutes = (it["etaMinutes"] as? Number)?.toInt(),
                        updatedAt = (it["updatedAt"] as? com.google.firebase.Timestamp)?.toDate()?.time ?: 0L,
                        batteryLevel = (it["batteryLevel"] as? Number)?.toInt(),
                        isCharging = it["isCharging"] as? Boolean ?: false,
                        sourceDeviceName = it["sourceDeviceName"] as? String,
                        sourceDeviceId = it["sourceDeviceId"] as? String,
                        quietHours = it["quietHours"] as? Boolean ?: false,
                    )
                }
            )
        }
        awaitClose { listener.remove() }
    }

    override suspend fun publishStatus(
        familyId: String,
        userId: String,
        status: DuoStatus,
    ): Result<Unit> = runCatching {
        val ref = family(familyId)?.collection("statuses")?.document(userId)
            ?: error("Облако не настроено")
        ref.set(
            mapOf(
                "userId" to userId,
                "statusText" to status.statusText,
                "emoji" to status.emoji,
                "presetKey" to status.presetKey,
                "etaMinutes" to status.etaMinutes,
                "batteryLevel" to status.batteryLevel,
                "isCharging" to status.isCharging,
                "sourceDeviceName" to status.sourceDeviceName,
                "sourceDeviceId" to status.sourceDeviceId,
                "quietHours" to status.quietHours,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        ).await()
    }

    override suspend fun touchMember(familyId: String, userId: String, activeStatusDeviceId: String) {
        runCatching {
            family(familyId)?.collection("members")?.document(userId)?.set(
                mapOf(
                    "activeStatusDeviceId" to activeStatusDeviceId,
                    "lastActiveAt" to FieldValue.serverTimestamp(),
                ),
                SetOptions.merge(),
            )?.await()
        }
    }

    override suspend fun updateProfile(
        familyId: String,
        userId: String,
        displayName: String,
        emoji: String,
        avatarColor: Long,
    ) {
        runCatching {
            family(familyId)?.collection("members")?.document(userId)?.set(
                mapOf(
                    "displayName" to displayName,
                    "emoji" to emoji,
                    "avatarColor" to avatarColor,
                ),
                SetOptions.merge(),
            )?.await()
        }
    }

    override suspend fun removeDevice(familyId: String, userId: String, deviceId: String) {
        runCatching {
            val ref = family(familyId)?.collection("members")?.document(userId) ?: return@runCatching
            val snapshot = ref.get().await()
            val devices = (snapshot.get("devices") as? List<*>)?.filterNot { raw ->
                (raw as? Map<*, *>)?.get("deviceId") == deviceId
            } ?: emptyList<Any>()
            ref.update("devices", devices).await()
        }
    }

    /** Служебный запрос для «важных дат» — понадобится в Фазе 9, но коллекция уже описана. */
    internal fun recentParcelsQuery(familyId: String): Query? =
        db?.collection("families")?.document(familyId)?.collection("parcels")
            ?.whereIn("status", listOf("ожидается", "забрать"))
            ?.limit(10)
}
