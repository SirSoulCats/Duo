package app.duo.home.data.device

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.duo.home.domain.model.DeviceInfo
import app.duo.home.domain.repository.DeviceRepository
import app.duo.home.data.firestore.FirebaseClient
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Устройства семьи в Firestore: `families/{familyId}/members/{userId}.devices`.
 *
 * Зачем отдельный слой: у одного аккаунта может быть 3–4 телефона, и все они должны
 * получать пуши, но статус («Еду домой», заряд) отправляет только один — «основной
 * телефон со мной». Здесь же хранится FCM-токен каждого устройства.
 */
@Singleton
class DeviceRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val firebase: FirebaseClient,
) : DeviceRepository {

    private val firestore: com.google.firebase.firestore.FirebaseFirestore?
        get() = firebase.firestore

    private object Keys {
        val DEVICE_ID = stringPreferencesKey("duo_device_id")
        val PRIMARY_ID = stringPreferencesKey("duo_primary_device_id")
    }

    override suspend fun deviceId(): String {
        val existing = dataStore.data.first()[Keys.DEVICE_ID]
        if (existing != null) return existing
        val fresh = UUID.randomUUID().toString()
        dataStore.edit { it[Keys.DEVICE_ID] = fresh }
        return fresh
    }

    @SuppressLint("HardwareIds")
    override fun deviceName(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        // «Nothing Phone (3a) Pro» уже содержит бренд — не дублируем.
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
    }

    override val devices: Flow<List<DeviceInfo>> = dataStore.data.map { prefs ->
        val primary = prefs[Keys.PRIMARY_ID]
        listOf(
            DeviceInfo(
                deviceId = prefs[Keys.DEVICE_ID] ?: "unknown",
                name = deviceName(),
                model = Build.MODEL,
                manufacturer = Build.MANUFACTURER,
                isPrimaryForStatus = primary == null || primary == prefs[Keys.DEVICE_ID],
                lastActiveAt = System.currentTimeMillis(),
            )
        )
    }

    override suspend fun registerCurrentDevice(familyId: String, userId: String, fcmToken: String?) {
        val id = deviceId()
        val device = mapOf(
            "deviceId" to id,
            "name" to deviceName(),
            "model" to Build.MODEL,
            "manufacturer" to Build.MANUFACTURER,
            "fcmToken" to fcmToken,
            "isPrimaryForStatus" to isPrimary(id),
            "appVersion" to appVersion(),
            "lastActiveAt" to FieldValue.serverTimestamp(),
        )
        val db = firestore ?: return
        runCatching {
            db.collection("families").document(familyId)
                .collection("members").document(userId)
                .set(mapOf("devices" to FieldValue.arrayUnion(device)), SetOptions.merge())
                .await()
        }
    }

    override suspend fun setPrimaryDevice(deviceId: String, primary: Boolean) {
        dataStore.edit { prefs ->
            if (primary) {
                prefs[Keys.PRIMARY_ID] = deviceId
            } else if (prefs[Keys.PRIMARY_ID] == deviceId) {
                prefs.remove(Keys.PRIMARY_ID)
            }
        }
    }

    override suspend fun updateFcmToken(familyId: String, userId: String, token: String) {
        val id = deviceId()
        val db = firestore ?: return
        runCatching {
            val ref = db.collection("families").document(familyId)
                .collection("members").document(userId)
            ref.set(
                mapOf("devices" to FieldValue.arrayUnion(mapOf("deviceId" to id, "fcmToken" to token))),
                SetOptions.merge(),
            ).await()
        }
    }

    override suspend fun markActive(deviceId: String) {
        dataStore.edit { it[Keys.DEVICE_ID] = deviceId }
    }

    private suspend fun isPrimary(id: String): Boolean {
        val primary = dataStore.data.first()[Keys.PRIMARY_ID] ?: return true
        return primary == id
    }

    private fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    companion object {
        /** Устройство — Nothing? Нужно и для темы по умолчанию, и для Glyph-каналов. */
        fun isNothingDevice(): Boolean =
            Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
                Build.BRAND.equals("Nothing", ignoreCase = true)

        /** Android ID как резервный идентификатор, если DataStore сбросили. */
        @SuppressLint("HardwareIds")
        fun androidId(context: Context): String =
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
    }
}
