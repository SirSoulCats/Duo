package app.duo.home.domain.repository

import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import kotlinx.coroutines.flow.Flow

/** Семья, у которой пока один участник: показываем карточку «Присоединиться в 1 клик». */
data class OpenFamily(val family: Family, val founder: Member?)

interface FamilyRepository {
    fun observeFamily(familyId: String): Flow<Family?>
    fun observeMembers(familyId: String): Flow<List<Member>>

    suspend fun createFamily(me: Member, familyName: String): Result<Family>
    suspend fun discoverOpenFamilies(excludeUid: String): Result<List<OpenFamily>>
    suspend fun findByInviteCode(code: String): Result<Family?>
    suspend fun getFamily(familyId: String): Result<Family?>
    suspend fun join(familyId: String, inviteCode: String, me: Member): Result<Family>
    suspend fun updateFamily(familyId: String, familyName: String, relationshipStartDate: String?): Result<Unit>
}
