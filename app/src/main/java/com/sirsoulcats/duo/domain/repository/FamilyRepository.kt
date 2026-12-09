package com.sirsoulcats.duo.domain.repository

import com.sirsoulcats.duo.domain.model.Family
import com.sirsoulcats.duo.domain.model.FamilyMember
import com.sirsoulcats.duo.domain.model.FamilySource
import kotlinx.coroutines.flow.Flow

interface FamilyRepository {
    /** Realtime-подписка: при офлайне сразу отдаёт данные из локального кэша Firestore. */
    fun observeFamily(): Flow<Result<Family>>

    fun observeMembers(): Flow<Result<List<FamilyMember>>>

    suspend fun loadFamily(source: FamilySource): Result<Family>

    suspend fun refreshFamily(): Result<Family>

    /** Создаёт документ участника при первом входе, если администратор его не завёл вручную. */
    suspend fun ensureMember(uid: String, email: String): Result<FamilyMember>

    suspend fun updateFcmToken(uid: String, token: String): Result<Unit>
}
