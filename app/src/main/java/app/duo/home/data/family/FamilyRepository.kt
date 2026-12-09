package app.duo.home.data.family

import app.duo.home.data.await
import app.duo.home.data.settings.SettingsRepository
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.model.MemberInfo
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Семья в Cloud Firestore (offline-first):
 * families/{familyId}/members/{userId} — имя, устройства, основной телефон статуса.
 */
@Singleton
class FamilyRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val settingsRepository: SettingsRepository,
) {

    private fun familyRef(familyId: String) = db.collection("families").document(familyId)

    private fun memberRef(familyId: String, uid: String) =
        familyRef(familyId).collection("members").document(uid)

    /** Создаёт новое семейное пространство и профиль участника с текущим устройством. */
    suspend fun createFamily(displayName: String): String {
        val uid = requireNotNull(auth.uid) { "Пользователь не вошёл в аккаунт" }
        val family = db.collection("families").document()
        val device = currentDeviceInfo()
        val member = memberMap(displayName, device)

        val batch = db.batch()
        batch.set(
            family,
            mapOf("createdAt" to FieldValue.serverTimestamp(), "createdBy" to uid),
        )
        batch.set(memberRef(family.id, uid), member)
        // Якорь users/{uid}: по нему любое устройство найдёт семью после входа
        batch.set(db.collection("users").document(uid), mapOf("familyId" to family.id))
        batch.commit().await()

        settingsRepository.setFamilyId(family.id)
        settingsRepository.setUserName(displayName)
        return family.id
    }

    /** Присоединяется к существующей семье по семейному коду. */
    suspend fun joinFamily(familyId: String, displayName: String) {
        val uid = requireNotNull(auth.uid) { "Пользователь не вошёл в аккаунт" }
        val target = familyRef(familyId).get().await()
        check(target.exists()) { "Семьи с таким кодом не существует" }

        val device = currentDeviceInfo()
        memberRef(familyId, uid).set(memberMap(displayName, device)).await()
        db.collection("users").document(uid).set(mapOf("familyId" to familyId)).await()

        settingsRepository.setFamilyId(familyId)
        settingsRepository.setUserName(displayName)
    }

    /**
     * Восстанавливает семейный код после входа с нового смартфона:
     * читает якорь users/{uid} и запоминает familyId локально.
     */
    suspend fun restoreFamilyIdIfMissing() {
        val uid = auth.uid ?: return
        if (settingsRepository.getFamilyId() != null) return
        val doc = db.collection("users").document(uid).get().await()
        val familyId = doc.getString("familyId")
        if (!familyId.isNullOrBlank()) {
            settingsRepository.setFamilyId(familyId)
        }
    }

    private fun memberMap(displayName: String, device: DeviceInfo): Map<String, Any?> = mapOf(
        "name" to displayName,
        "colorArgb" to 0xFFB4552D,
        "activeStatusDeviceId" to device.deviceId,
        "devices" to listOf(device.toMap()),
        "joinedAt" to FieldValue.serverTimestamp(),
    )

    private fun DeviceInfo.toMap(): Map<String, Any?> = mapOf(
        "deviceId" to deviceId,
        "name" to name,
        "fcmToken" to fcmToken,
        "isPrimaryForStatus" to isPrimaryForStatus,
        // Внутри массивов Firestore не поддерживает serverTimestamp — кладём millis
        "lastActiveAt" to (lastActiveAt ?: System.currentTimeMillis()),
    )

    /** Информация об этом устройстве (имя модели + FCM-токен, если доступен). */
    suspend fun currentDeviceInfo(): DeviceInfo {
        val deviceId = settingsRepository.getOrCreateDeviceId()
        val token = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
        return DeviceInfo(
            deviceId = deviceId,
            name = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim(),
            fcmToken = token,
            isPrimaryForStatus = true,
            lastActiveAt = System.currentTimeMillis(),
        )
    }

    /**
     * Регистрирует/обновляет это устройство в профиле участника.
     * FCM-токен обновляется при каждом старте — так пуш дойдёт до всех смартфонов.
     */
    suspend fun registerDevice() {
        val familyId = settingsRepository.getFamilyId() ?: return
        val uid = auth.uid ?: return
        val device = currentDeviceInfo()

        // Перечитываем профиль и кладём обновлённый список устройств
        val snapshot = memberRef(familyId, uid).get().await()
        val existing = parseDevices(snapshot.data?.get("devices"))
        val updated = existing.filter { it.deviceId != device.deviceId } + device

        memberRef(familyId, uid)
            .update("devices", updated.map { it.toMap() })
            .await()
    }

    /** Слушатель профиля текущего участника (устройства, имя, основной телефон). */
    fun observeSelf(): Flow<MemberInfo?> {
        return callbackFlow {
            val familyId = settingsRepository.getFamilyId()
            val uid = auth.uid
            if (familyId == null || uid == null) {
                trySend(null)
                awaitClose { }
                return@callbackFlow
            }
            val registration = memberRef(familyId, uid).addSnapshotListener { snapshot, _ ->
                trySend(snapshot?.toMember(uid))
            }
            awaitClose { registration.remove() }
        }
    }

    /** Все участники семьи (для статусов партнёра и его устройств). */
    fun observeMembers(): Flow<List<MemberInfo>> {
        return callbackFlow {
            val familyId = settingsRepository.getFamilyId()
            if (familyId == null) {
                trySend(emptyList())
                awaitClose { }
                return@callbackFlow
            }
            val registration = familyRef(familyId).collection("members")
                .addSnapshotListener { snapshot, _ ->
                    val members = snapshot?.documents?.mapNotNull { it.toMember(it.id) }.orEmpty()
                    trySend(members)
                }
            awaitClose { registration.remove() }
        }
    }

    /** Отмечает устройство, с которого реально едешь/живёшь (чтобы телефон дома не перебивал статус). */
    suspend fun setPrimaryStatusDevice(deviceId: String) {
        val familyId = settingsRepository.getFamilyId() ?: return
        val uid = auth.uid ?: return
        val snapshot = memberRef(familyId, uid).get().await()
        val updated = parseDevices(snapshot.data?.get("devices")).map {
            it.copy(isPrimaryForStatus = it.deviceId == deviceId)
        }
        memberRef(familyId, uid).update(
            mapOf(
                "activeStatusDeviceId" to deviceId,
                "devices" to updated.map { it.toMap() },
            ),
        ).await()
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toMember(uid: String): MemberInfo? {
        val data = data ?: return null
        return MemberInfo(
            uid = uid,
            name = data["name"] as? String ?: "",
            colorArgb = (data["colorArgb"] as? Number)?.toLong() ?: 0xFFB4552D,
            activeStatusDeviceId = data["activeStatusDeviceId"] as? String ?: "",
            devices = parseDevices(data["devices"]),
            joinedAt = (data["joinedAt"] as? com.google.firebase.Timestamp)?.toDate()?.time,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseDevices(raw: Any?): List<DeviceInfo> {
        val list = raw as? List<Map<String, Any?>> ?: return emptyList()
        return list.map { map ->
            DeviceInfo(
                deviceId = map["deviceId"] as? String ?: "",
                name = map["name"] as? String ?: "",
                fcmToken = map["fcmToken"] as? String,
                isPrimaryForStatus = map["isPrimaryForStatus"] as? Boolean ?: false,
                lastActiveAt = (map["lastActiveAt"] as? Number)?.toLong(),
            )
        }
    }
}
