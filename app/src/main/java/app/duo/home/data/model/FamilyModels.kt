package app.duo.home.data.model

import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude

/**
 * Документ `families/{familyId}`.
 * Хранит общую информацию о «доме» пары. Участники лежат в подколлекции `members`.
 */
data class Family(
    @DocumentId val id: String = "",
    val familyName: String = "",
    /** ISO-дата (yyyy-MM-dd) начала отношений. */
    val relationshipStartDate: String? = null,
    val inviteCode: String = "",
    val createdAt: Long = 0L,
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val memberCount: Int = 0,
    /**
     * Словарь тегов задач («Управление», бывш. П.3 «Категории и теги»): порядок, переименование, удаление.
     * `null` — не задан, значит используется базовый набор [app.duo.home.data.model.TaskTags.BASE];
     * пустой список — владелец удалил все теги. Общий на обоих участников (семейный doc).
     */
    val taskTags: List<String>? = null,
) {
    @get:Exclude
    val isComplete: Boolean get() = memberCount >= 2
}

/** Одно устройство пользователя (у парня их несколько под одним аккаунтом). */
data class DeviceInfo(
    val deviceId: String = "",
    val name: String = "",
    val fcmToken: String = "",
    /** Только с этого устройства уходят заряд батареи и ETA «Еду домой». */
    val isPrimaryForStatus: Boolean = false,
    val lastActiveAt: Long = 0L,
)

/**
 * Профиль участника. Источник правды — `users/{uid}` (нужен ещё до появления семьи),
 * зеркало — `families/{familyId}/members/{uid}` (для чтения партнёром и правил безопасности).
 */
data class Member(
    /**
     * UID пользователя. Намеренно обычное поле, а не @DocumentId: документ `users/{uid}` хранит
     * поле `uid` явно, а Firestore падает, если @DocumentId-свойство встречается и в данных документа.
     */
    val uid: String = "",
    val displayName: String = "",
    /** Как партнёр будет видеть меня в уведомлениях: «Любимый», «Солнышко». */
    val affectionateTitle: String = "",
    /** Прозвище, которое партнёр задал мне со своей стороны. */
    val customNicknameByPartner: String = "",
    val avatarBase64Webp: String = "",
    val avatarColorHex: String = "#C9825B",
    /** ISO-дата (yyyy-MM-dd). */
    val birthDate: String? = null,
    val activeStatusDeviceId: String = "",
    val devices: List<DeviceInfo> = emptyList(),
    val familyId: String = "",
    val email: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    @get:Exclude
    val isProfileComplete: Boolean get() = displayName.isNotBlank()

    @get:Exclude
    val hasFamily: Boolean get() = familyId.isNotBlank()

    @get:Exclude
    val primaryDevice: DeviceInfo?
        get() = devices.firstOrNull { it.deviceId == activeStatusDeviceId && activeStatusDeviceId.isNotBlank() }
            ?: devices.firstOrNull { it.isPrimaryForStatus }
            ?: devices.maxByOrNull { it.lastActiveAt }
}

/** `families/{familyId}/statuses/{userId}` — быстрый статус заботы. */
/**
 * «Живая записка»: рисунок от руки для экрана партнёра. Один на семью —
 * `families/{familyId}/statuses/coupleDoodle` (новый перекрывает старый).
 */
data class CoupleDoodle(
    /** WebP 400×250, ~5–10 КБ. */
    val imageBase64Webp: String = "",
    val caption: String = "",
    val authorUid: String = "",
    val createdAt: Long = 0L,
    /** Рисунок сделан в стиле Nothing (чёрный фон, точечная кисть) — чтобы партнёр увидел его таким же. */
    val nothingStyle: Boolean = false,
) {
    companion object {
        const val DOC_ID = "coupleDoodle"
        const val WIDTH = 400
        const val HEIGHT = 250
    }
}

data class PartnerStatus(
    @DocumentId val uid: String = "",
    val statusText: String = "",
    val emoji: String = "",
    /** «Еду домой»: сколько минут до дома на момент установки статуса. */
    val etaMinutes: Int? = null,
    /** «Еду домой»: ожидаемое время прибытия (epoch millis) — для обратного отсчёта у партнёра. */
    val etaArriveAt: Long? = null,
    val batteryLevel: Int? = null,
    val charging: Boolean? = null,
    /** Когда заряд последний раз опускался ниже порога (партнёру — уведомление «позвони, пока не села»). */
    val lowBatteryAt: Long = 0L,
    val batteryUpdatedAt: Long = 0L,
    val sourceDeviceName: String = "",
    val updatedAt: Long = 0L,
) {
    /** Минут до дома с учётом прошедшего времени; null — если статус не «в пути». */
    @get:Exclude
    val etaLeftMinutes: Int?
        get() = etaArriveAt?.let { ((it - System.currentTimeMillis()) / 60_000L).toInt() }
}
