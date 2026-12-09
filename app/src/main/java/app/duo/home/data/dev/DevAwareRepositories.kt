package app.duo.home.data.dev

import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.DevModePreferences
import app.duo.home.data.repository.FamilyRepositoryImpl
import app.duo.home.data.repository.UserRepositoryImpl
import app.duo.home.domain.repository.DeviceRegistration
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.OpenFamily
import app.duo.home.domain.repository.UserRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Декоратор [FamilyRepository]: при включённой «тестовой половинке» подмешивает её в семью и список участников.
 * Все записи идут в настоящий репозиторий без изменений.
 */
@Singleton
class DevAwareFamilyRepository @Inject constructor(
    private val impl: FamilyRepositoryImpl,
    private val dev: DevModePreferences,
    private val auth: FirebaseAuth,
) : FamilyRepository {

    override fun observeFamily(familyId: String): Flow<Family?> =
        combine(impl.observeFamily(familyId), dev.state) { family, d -> DevFakePartner.patchFamily(family, d.fakePartner) }

    override fun observeMembers(familyId: String): Flow<List<Member>> =
        combine(impl.observeMembers(familyId), dev.state) { members, d ->
            DevFakePartner.patchMembers(familyId, members, d, auth.currentUser?.uid)
        }

    override suspend fun createFamily(me: Member, familyName: String) = impl.createFamily(me, familyName)
    override suspend fun discoverOpenFamilies(excludeUid: String): Result<List<OpenFamily>> = impl.discoverOpenFamilies(excludeUid)
    override suspend fun findByInviteCode(code: String): Result<Family?> = impl.findByInviteCode(code)
    override suspend fun getFamily(familyId: String): Result<Family?> = impl.getFamily(familyId)
    override suspend fun join(familyId: String, inviteCode: String, me: Member): Result<Family> = impl.join(familyId, inviteCode, me)
    override suspend fun updateFamily(familyId: String, familyName: String, relationshipStartDate: String?): Result<Unit> =
        impl.updateFamily(familyId, familyName, relationshipStartDate)
}

/** Декоратор [UserRepository]: прозвище для тестовой половинки сохраняем локально, а не в Firestore. */
@Singleton
class DevAwareUserRepository @Inject constructor(
    private val impl: UserRepositoryImpl,
    private val dev: DevModePreferences,
) : UserRepository {
    override fun observeMe(): Flow<Member?> = impl.observeMe()
    override suspend fun getMe(): Member? = impl.getMe()
    override suspend fun saveProfile(member: Member): Result<Member> = impl.saveProfile(member)
    override suspend fun registerCurrentDevice(): Result<DeviceRegistration> = impl.registerCurrentDevice()
    override suspend fun setPrimaryDevice(deviceId: String): Result<Unit> = impl.setPrimaryDevice(deviceId)
    override suspend fun removeDevice(deviceId: String): Result<Unit> = impl.removeDevice(deviceId)
    override suspend fun updateFcmToken(token: String): Result<Unit> = impl.updateFcmToken(token)
    override suspend fun currentDeviceId(): String = impl.currentDeviceId()

    override suspend fun setPartnerNickname(familyId: String, partnerUid: String, nickname: String): Result<Unit> =
        if (DevFakePartner.isFake(partnerUid)) runCatching { dev.setFakePartnerNickname(nickname) }
        else impl.setPartnerNickname(familyId, partnerUid, nickname)
}
