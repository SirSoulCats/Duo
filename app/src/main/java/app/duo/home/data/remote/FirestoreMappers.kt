package app.duo.home.data.remote

import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.model.DuoFamily
import app.duo.home.domain.model.FamilyMember
import com.google.firebase.firestore.DocumentSnapshot

/**
 * Ручная (де)сериализация документов Firestore.
 *
 * Специально без рефлексии: так схемы совпадают с ARCHITECTURE.md один в один и
 * ничего не ломается при обфускации в release-сборке.
 */
object FirestoreMappers {

    const val COLLECTION_USERS = "users"
    const val COLLECTION_FAMILIES = "families"
    const val COLLECTION_MEMBERS = "members"

    const val FIELD_FAMILY_ID = "familyId"
    const val FIELD_INVITE_CODE = "inviteCode"
    const val FIELD_DISPLAY_NAME = "displayName"
    const val FIELD_DEVICES = "devices"
    const val FIELD_ACTIVE_STATUS_DEVICE_ID = "activeStatusDeviceId"

    // --- устройства ---
    fun deviceFromMap(map: Map<*, *>): DeviceInfo = DeviceInfo(
        deviceId = map["deviceId"] as? String ?: "",
        deviceName = map["deviceName"] as? String ?: "Android",
        fcmToken = map["fcmToken"] as? String,
        isPrimaryForStatus = map["isPrimaryForStatus"] as? Boolean ?: false,
        lastActiveAt = (map["lastActiveAt"] as? Number)?.toLong() ?: 0L,
        manufacturer = map["manufacturer"] as? String ?: "",
        model = map["model"] as? String ?: "",
        sdkInt = (map["sdkInt"] as? Number)?.toInt() ?: 0,
        isNothingDevice = map["isNothingDevice"] as? Boolean ?: false
    )

    fun devicesFrom(value: Any?): List<DeviceInfo> =
        (value as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.let(::deviceFromMap) } ?: emptyList()

    // --- участник ---
    fun memberToMap(member: FamilyMember): Map<String, Any?> = mapOf(
        "uid" to member.uid,
        FIELD_DISPLAY_NAME to member.displayName,
        "avatarColor" to member.avatarColorArgb,
        FIELD_ACTIVE_STATUS_DEVICE_ID to member.activeStatusDeviceId,
        FIELD_DEVICES to member.devices.map { it.toFirestoreMap() },
        "joinedAt" to member.joinedAt
    )

    fun memberFrom(doc: DocumentSnapshot): FamilyMember? {
        val data = doc.data ?: return null
        return FamilyMember(
            uid = doc.id,
            displayName = data[FIELD_DISPLAY_NAME] as? String ?: "Без имени",
            avatarColorArgb = (data["avatarColor"] as? Number)?.toLong() ?: 0xFFC68A5B,
            activeStatusDeviceId = data[FIELD_ACTIVE_STATUS_DEVICE_ID] as? String,
            devices = devicesFrom(data[FIELD_DEVICES]),
            joinedAt = (data["joinedAt"] as? Number)?.toLong() ?: 0L
        )
    }

    // --- семья ---
    fun familyToMap(family: DuoFamily): Map<String, Any?> = mapOf(
        "name" to family.name,
        FIELD_INVITE_CODE to family.inviteCode,
        "createdAt" to family.createdAt,
        "createdByUid" to family.createdByUid
    )

    fun familyFrom(doc: DocumentSnapshot): DuoFamily? {
        val data = doc.data ?: return null
        return DuoFamily(
            id = doc.id,
            name = data["name"] as? String ?: "Наша семья",
            inviteCode = data[FIELD_INVITE_CODE] as? String ?: "",
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L,
            createdByUid = data["createdByUid"] as? String ?: ""
        )
    }
}

/**
 * Топ-уровневые расширения (а не члены объекта): так их видно в других файлах
 * без «диспетчера» и не приходится писать with(FirestoreMappers) { … }.
 */
internal fun DeviceInfo.toFirestoreMap(): Map<String, Any?> = mapOf(
    "deviceId" to deviceId,
    "deviceName" to deviceName,
    "fcmToken" to fcmToken,
    "isPrimaryForStatus" to isPrimaryForStatus,
    "lastActiveAt" to lastActiveAt,
    "manufacturer" to manufacturer,
    "model" to model,
    "sdkInt" to sdkInt,
    "isNothingDevice" to isNothingDevice
)
