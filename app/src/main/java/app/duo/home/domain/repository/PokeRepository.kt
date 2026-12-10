package app.duo.home.domain.repository

import app.duo.home.data.model.Poke
import kotlinx.coroutines.flow.Flow

/** «Тыки» между партнёрами. */
interface PokeRepository {
    suspend fun send(familyId: String, poke: Poke): Result<Poke>

    /** Свежие тыки семьи (новее [sinceMillis]); адресата фильтрует вызывающий. */
    fun observeRecent(familyId: String, sinceMillis: Long): Flow<List<Poke>>

    /** Разовая выборка с сервера (для фоновой проверки, когда слушателей нет). */
    suspend fun fetchRecent(familyId: String, sinceMillis: Long): Result<List<Poke>>
}
