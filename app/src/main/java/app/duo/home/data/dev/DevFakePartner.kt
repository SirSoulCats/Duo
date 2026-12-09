package app.duo.home.data.dev

import app.duo.home.core.util.Dates
import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.DevModePreferences

/**
 * Виртуальная «тестовая половинка» для проверки функций с одного телефона.
 *
 * Живёт только в памяти/настройках этого устройства: в Firestore ничего не создаётся
 * (правила безопасности не позволяют заводить чужой `members/{uid}`), поэтому включение/выключение
 * безопасно и не ломает настоящее сопряжение — как только партнёр присоединится по-настоящему,
 * подмена автоматически отключается (в семье уже двое).
 */
object DevFakePartner {
    const val UID = "dev-partner"
    const val DEVICE_ID = "dev-partner-phone"
    const val NAME = "Алиса (тест)"

    fun isFake(uid: String?): Boolean = uid == UID

    fun member(familyId: String, dev: DevModePreferences.State): Member = Member(
        uid = UID,
        displayName = NAME,
        customNicknameByPartner = dev.fakePartnerNickname,
        avatarColorHex = "#D96C8A",
        birthDate = "1999-03-08",
        activeStatusDeviceId = DEVICE_ID,
        devices = listOf(
            DeviceInfo(deviceId = DEVICE_ID, name = "Тестовый телефон", isPrimaryForStatus = true, lastActiveAt = Dates.now()),
        ),
        familyId = familyId,
        email = "test-partner@duo.local",
        createdAt = 0L,
        updatedAt = Dates.now(),
    )

    /** Статус тестовой половинки для карточки «Партнёр» на дашборде. */
    fun status(): app.duo.home.data.model.PartnerStatus = app.duo.home.data.model.PartnerStatus(
        uid = UID,
        statusText = "Дома, пью чай",
        emoji = "☕",
        batteryLevel = 73,
        sourceDeviceName = "Тестовый телефон",
        updatedAt = Dates.now() - 12 * 60_000L,
    )

    /** Семья «как будто с двумя участниками». Настоящую полную семью не трогаем. */
    fun patchFamily(family: Family?, enabled: Boolean): Family? {
        if (!enabled || family == null || family.memberCount >= 2) return family
        return family.copy(memberUids = family.memberUids + UID, memberCount = 2)
    }

    /** Добавляем тестовую половинку и «её» прозвище для меня. Если партнёр уже настоящий — ничего не меняем. */
    fun patchMembers(familyId: String, members: List<Member>, dev: DevModePreferences.State, myUid: String?): List<Member> {
        if (!dev.fakePartner) return members
        val realPartnerExists = members.any { it.uid != myUid && it.uid != UID }
        if (realPartnerExists) return members
        val withNickname = members.map { m ->
            if (m.uid == myUid && dev.myNicknameFromFake.isNotBlank()) m.copy(customNicknameByPartner = dev.myNicknameFromFake) else m
        }
        return withNickname.filter { it.uid != UID } + member(familyId, dev)
    }
}
