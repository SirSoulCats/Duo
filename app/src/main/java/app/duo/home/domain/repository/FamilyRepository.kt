package app.duo.home.domain.repository

import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import kotlinx.coroutines.flow.Flow

/**
 * Семья пары.
 *
 * v0.8.3 (**изоляция семей**): чтение списка чужих домов (`discoverOpenFamilies`) удалено —
 * присоединиться к семье можно только по коду приглашения или QR-коду.
 */
interface FamilyRepository {
    fun observeFamily(familyId: String): Flow<Family?>
    fun observeMembers(familyId: String): Flow<List<Member>>

    suspend fun createFamily(me: Member, familyName: String): Result<Family>
    suspend fun findByInviteCode(code: String): Result<Family?>
    suspend fun getFamily(familyId: String): Result<Family?>
    suspend fun join(familyId: String, inviteCode: String, me: Member): Result<Family>
    suspend fun updateFamily(familyId: String, familyName: String, relationshipStartDate: String?): Result<Unit>

    /** П.3: сохранить словарь тегов задач (порядок/переименование/удаление), семейный doc. */
    suspend fun saveTaskTags(familyId: String, tags: List<String>): Result<Unit>
}
