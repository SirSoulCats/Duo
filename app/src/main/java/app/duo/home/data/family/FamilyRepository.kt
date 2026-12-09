package app.duo.home.data.family

import app.duo.home.data.firebase.FirebaseProvider
import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.model.Member
import com.google.firebase.Timestamp
import com.google.firebase.firestore.SetOptions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

@Singleton
class FamilyRepository @Inject constructor(
    private val firebase: FirebaseProvider
) {

    fun observeMembers(familyId: String): Flow<List<Member>> = callbackFlow {
        val firestore = firebase.firestore
        if (firestore == null) {
            close(IllegalStateException(firebase.notConfiguredMessage))
            return@callbackFlow
        }
        val registration = firestore.collection("families")
            .document(familyId)
            .collection("members")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val members = snapshot?.documents?.map { doc ->
                    Member(
                        userId = doc.getString("userId") ?: doc.id,
                        name = doc.getString("name") ?: "Без имени",
                        avatarColor = doc.getLong("avatarColor") ?: 0L,
                        activeStatusDeviceId = doc.getString("activeStatusDeviceId"),
                        devices = parseDevices(doc.get("devices"))
                    )
                } ?: emptyList()
                trySend(members)
            }
        awaitClose { registration.remove() }
    }

    fun observeMember(familyId: String, userId: String): Flow<Member?> = callbackFlow {
        val firestore = firebase.firestore
        if (firestore == null) {
            close(IllegalStateException(firebase.notConfiguredMessage))
            return@callbackFlow
        }
        val registration = firestore.collection("families")
            .document(familyId)
            .collection("members")
            .document(userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(
                    Member(
                        userId = snapshot.getString("userId") ?: snapshot.id,
                        name = snapshot.getString("name") ?: "Без имени",
                        avatarColor = snapshot.getLong("avatarColor") ?: 0L,
                        activeStatusDeviceId = snapshot.getString("activeStatusDeviceId"),
                        devices = parseDevices(snapshot.get("devices"))
                    )
                )
            }
        awaitClose { registration.remove() }
    }

    suspend fun updateFcmToken(familyId: String, userId: String, deviceId: String, token: String) {
        val firestore = firebase.firestore ?: return
        val ref = firestore.collection("families").document(familyId)
            .collection("members").document(userId)
        val snapshot = ref.get().await()
        val devices = parseDevices(snapshot.get("devices")).map {
            if (it.deviceId == deviceId) it.copy(fcmToken = token, lastActiveAt = Timestamp.now())
            else it
        }
        ref.set(mapOf("devices" to devices), SetOptions.merge()).await()
    }

    /** Основной телефон: только с него отправляются статусы (заряд, ETA). */
    suspend fun setActiveStatusDevice(familyId: String, userId: String, deviceId: String) {
        val firestore = firebase.firestore ?: return
        val ref = firestore.collection("families").document(familyId)
            .collection("members").document(userId)
        val snapshot = ref.get().await()
        val devices = parseDevices(snapshot.get("devices")).map {
            it.copy(isPrimaryForStatus = it.deviceId == deviceId)
        }
        ref.set(
            mapOf(
                "activeStatusDeviceId" to deviceId,
                "devices" to devices
            ),
            SetOptions.merge()
        ).await()
    }

    suspend fun removeDevice(familyId: String, userId: String, deviceId: String) {
        val firestore = firebase.firestore ?: return
        val ref = firestore.collection("families").document(familyId)
            .collection("members").document(userId)
        val snapshot = ref.get().await()
        val devices = parseDevices(snapshot.get("devices")).filterNot { it.deviceId == deviceId }
        ref.set(mapOf("devices" to devices), SetOptions.merge()).await()
    }

    suspend fun updateDisplayName(familyId: String, userId: String, name: String) {
        val firestore = firebase.firestore ?: return
        firestore.collection("families").document(familyId)
            .collection("members").document(userId)
            .set(mapOf("name" to name), SetOptions.merge()).await()
    }

    private fun parseDevices(raw: Any?): List<DeviceInfo> =
        (raw as? List<*>)
            ?.mapNotNull { it as? Map<*, *> }
            ?.map { d ->
                DeviceInfo(
                    deviceId = d["deviceId"] as? String ?: "",
                    deviceName = d["deviceName"] as? String ?: "",
                    fcmToken = d["fcmToken"] as? String ?: "",
                    isPrimaryForStatus = d["isPrimaryForStatus"] as? Boolean ?: false,
                    lastActiveAt = d["lastActiveAt"] as? Timestamp
                )
            } ?: emptyList()
}
