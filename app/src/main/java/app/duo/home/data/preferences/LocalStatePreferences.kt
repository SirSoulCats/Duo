package app.duo.home.data.preferences

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.duo.home.core.security.SecureKeyStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.deviceDataStore: DataStore<Preferences> by preferencesDataStore(name = "device_identity")

/**
 * Локальное состояние конкретного устройства: его идентификатор, флаги «уже показывали».
 * Этот DataStore исключён из бэкапа, чтобы deviceId не переехал на другой телефон.
 */
@Singleton
class LocalStatePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val DEVICE_ID = stringPreferencesKey("device_id")
        val CELEBRATED_FAMILY_ID = stringPreferencesKey("celebrated_family_id")
        val NEW_DEVICE_DIALOG_SHOWN_FOR_UID = stringPreferencesKey("new_device_dialog_uid")
        val ONBOARDING_INTRO_SEEN = booleanPreferencesKey("onboarding_intro_seen")
        val LAST_CLIPBOARD_HASH = stringPreferencesKey("last_clipboard_hash")
        val CALENDAR_LOG = booleanPreferencesKey("calendar_log_enabled")
        val PROMO_FROM_SMS = booleanPreferencesKey("promo_from_sms")
        val PROMO_FROM_NOTIFICATIONS = booleanPreferencesKey("promo_from_notifications")
        val PARCEL_FROM_NOTIFICATIONS = booleanPreferencesKey("parcel_from_notifications")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val SEEN_NOTIFICATIONS = stringSetPreferencesKey("seen_notifications")
        val DOCUMENTS_LOCK = booleanPreferencesKey("documents_biometric_lock")
        val PANTRY_SORT = stringPreferencesKey("pantry_sort")
        val COACH_MARKS_PENDING = booleanPreferencesKey("coach_marks_pending")
    }

    /** Стабильный идентификатор устройства: ANDROID_ID, а при его отсутствии — сгенерированный UUID. */
    suspend fun deviceId(): String {
        val existing = context.deviceDataStore.data.map { it[Keys.DEVICE_ID] }.first()
        if (!existing.isNullOrBlank()) return existing
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        val id = androidId?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" } ?: UUID.randomUUID().toString()
        context.deviceDataStore.edit { it[Keys.DEVICE_ID] = id }
        return id
    }

    /** Человекочитаемое имя устройства: «Nothing A059P» → «Nothing Phone (3a) Pro» система не отдаёт, берём бренд + модель. */
    fun deviceName(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        return if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model".trim()
    }

    val celebratedFamilyId: Flow<String?> = context.deviceDataStore.data.map { it[Keys.CELEBRATED_FAMILY_ID] }
    suspend fun markCelebrated(familyId: String) {
        context.deviceDataStore.edit { it[Keys.CELEBRATED_FAMILY_ID] = familyId }
    }

    suspend fun newDeviceDialogShownFor(): String? =
        context.deviceDataStore.data.map { it[Keys.NEW_DEVICE_DIALOG_SHOWN_FOR_UID] }.first()

    suspend fun markNewDeviceDialogShown(uid: String) {
        context.deviceDataStore.edit { it[Keys.NEW_DEVICE_DIALOG_SHOWN_FOR_UID] = uid }
    }

    /** Хэш последнего содержимого буфера, которое уже предлагали сохранить (чтобы не предлагать повторно). */
    suspend fun lastClipboardHash(): String? = context.deviceDataStore.data.map { it[Keys.LAST_CLIPBOARD_HASH] }.first()
    suspend fun markClipboardHandled(hash: String) {
        context.deviceDataStore.edit { it[Keys.LAST_CLIPBOARD_HASH] = hash }
    }

    /** Записывать выполненные задачи в личный календарь. Настройка на устройство. */
    val calendarLogEnabled: Flow<Boolean> = context.deviceDataStore.data.map { it[Keys.CALENDAR_LOG] ?: false }
    suspend fun setCalendarLogEnabled(enabled: Boolean) {
        context.deviceDataStore.edit { it[Keys.CALENDAR_LOG] = enabled }
    }

    /** Собирать промокоды из входящих СМС. Настройка на устройство. */
    val promoFromSms: Flow<Boolean> = context.deviceDataStore.data.map { it[Keys.PROMO_FROM_SMS] ?: false }
    suspend fun setPromoFromSms(enabled: Boolean) {
        context.deviceDataStore.edit { it[Keys.PROMO_FROM_SMS] = enabled }
    }

    /**
     * Собирать промокоды из пушей других приложений (слушатель уведомлений).
     * Default true = поведение до появления тумблера (25.12.2026): раньше отключить сбор
     * из приложения было нельзя — только отозвав доступ слушателя в системных настройках.
     */
    val promoFromNotifications: Flow<Boolean> =
        context.deviceDataStore.data.map { it[Keys.PROMO_FROM_NOTIFICATIONS] ?: true }
    suspend fun setPromoFromNotifications(enabled: Boolean) {
        context.deviceDataStore.edit { it[Keys.PROMO_FROM_NOTIFICATIONS] = enabled }
    }

    /**
     * Собирать посылки из пушей (только известные сервисы доставки —
     * [app.duo.home.core.parcel.ParcelApps]). Default true, как и у промокодов.
     */
    val parcelFromNotifications: Flow<Boolean> =
        context.deviceDataStore.data.map { it[Keys.PARCEL_FROM_NOTIFICATIONS] ?: true }
    suspend fun setParcelFromNotifications(enabled: Boolean) {
        context.deviceDataStore.edit { it[Keys.PARCEL_FROM_NOTIFICATIONS] = enabled }
    }

    /** Ключ Gemini API для ИИ-функций: сортировщик ссылок, умный голосовой ввод. Только на устройстве. */
    /**
     * Ключ Gemini: с аудита 23.12 (§5.4) хранится зашифрованным ([SecureKeyStore], `enc:v1:`),
     * легаси-плейнтекст читается как есть до разовой миграции [migrateGeminiKeyIfPlain].
     */
    val geminiApiKey: Flow<String> = context.deviceDataStore.data.map { prefs ->
        val raw = prefs[Keys.GEMINI_API_KEY] ?: ""
        when {
            raw.isEmpty() -> ""
            SecureKeyStore.isEncrypted(raw) -> SecureKeyStore.decrypt(raw) ?: ""
            else -> raw
        }
    }

    suspend fun setGeminiApiKey(key: String) {
        val trimmed = key.trim()
        // Пустое значение = очистка (шифровать нечего), остальное — всегда enc:v1:.
        val stored = if (trimmed.isEmpty()) "" else SecureKeyStore.encrypt(trimmed)
        context.deviceDataStore.edit { it[Keys.GEMINI_API_KEY] = stored }
    }

    /** Разовая миграция (AUDIT §5.4): легаси-ключ AIza… открытым текстом → enc:v1:. */
    suspend fun migrateGeminiKeyIfPlain() {
        val raw = context.deviceDataStore.data.map { it[Keys.GEMINI_API_KEY] ?: "" }.first()
        if (raw.isEmpty() || SecureKeyStore.isEncrypted(raw)) return
        if (!SecureKeyStore.looksLikeGeminiKey(raw)) return
        context.deviceDataStore.edit { it[Keys.GEMINI_API_KEY] = SecureKeyStore.encrypt(raw) }
    }

    /** Сортировка «Запасов» (По сроку / По названию / По отделу) — настройка на устройство. */
    val pantrySort: Flow<String?> = context.deviceDataStore.data.map { it[Keys.PANTRY_SORT] }
    suspend fun setPantrySort(value: String) {
        context.deviceDataStore.edit { it[Keys.PANTRY_SORT] = value }
    }

    /**
     * Ключи уже показанных уведомлений («тыки», «подпихи», напоминания о платежах) — чтобы один и тот же
     * сигнал не приходил дважды ни из foreground-слушателя, ни из фоновой проверки. Храним последние
     * [SEEN_LIMIT] ключей с отметкой времени; отмечаем ТОЛЬКО после успешного показа.
     */
    suspend fun isNotificationSeen(key: String): Boolean =
        context.deviceDataStore.data.map { it[Keys.SEEN_NOTIFICATIONS].orEmpty() }.first().any { it.substringAfter('|') == key }

    suspend fun markNotificationSeen(key: String) {
        context.deviceDataStore.edit { prefs ->
            val now = System.currentTimeMillis()
            val kept = prefs[Keys.SEEN_NOTIFICATIONS].orEmpty()
                .filter { it.substringAfter('|') != key }
                .sortedByDescending { it.substringBefore('|').toLongOrNull() ?: 0L }
                .take(SEEN_LIMIT - 1)
            prefs[Keys.SEEN_NOTIFICATIONS] = (kept + "$now|$key").toSet()
        }
    }

    /**
     * «🔒 Вход в Документы по отпечатку / Face Unlock». `null` — пользователь не трогал тумблер:
     * тогда сейф включён, если на устройстве настроена биометрия или блокировка экрана.
     */
    val documentsLock: Flow<Boolean?> = context.deviceDataStore.data.map { it[Keys.DOCUMENTS_LOCK] }
    suspend fun setDocumentsLock(enabled: Boolean) {
        context.deviceDataStore.edit { it[Keys.DOCUMENTS_LOCK] = enabled }
    }

    /**
     * P2-7 «Coach marks»: после сопряжения пары показать точечный тур по главному экрану.
     * Флаг ставится в момент закрытия конфетти и гасится, когда тур дошёл до конца.
     */
    val coachMarksPending: Flow<Boolean> = context.deviceDataStore.data.map { it[Keys.COACH_MARKS_PENDING] ?: false }
    suspend fun setCoachMarksPending(pending: Boolean) {
        context.deviceDataStore.edit { it[Keys.COACH_MARKS_PENDING] = pending }
    }

    val introSeen: Flow<Boolean> = context.deviceDataStore.data.map { it[Keys.ONBOARDING_INTRO_SEEN] ?: false }
    suspend fun markIntroSeen() {
        context.deviceDataStore.edit { it[Keys.ONBOARDING_INTRO_SEEN] = true }
    }

    /**
     * Данные, принадлежащие АККАУНТУ, а не устройству: чистим при выходе / смене
     * аккаунта (решение владельца Q6, 12.12.2026). Идентификатор устройства,
     * онбординг, календарь и биометрическая блокировка — настройки устройства, остаются.
     */
    suspend fun clearAccountScopedState() {
        context.deviceDataStore.edit { prefs ->
            prefs.remove(Keys.CELEBRATED_FAMILY_ID)
            prefs.remove(Keys.NEW_DEVICE_DIALOG_SHOWN_FOR_UID)
            prefs.remove(Keys.LAST_CLIPBOARD_HASH)
            prefs.remove(Keys.SEEN_NOTIFICATIONS)
        }
    }

    private companion object {
        const val SEEN_LIMIT = 300
    }
}
