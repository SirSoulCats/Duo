package app.duo.home.domain.repository

import app.duo.home.data.model.FamilyDocument
import kotlinx.coroutines.flow.Flow

/** Семейный архив документов: `families/{familyId}/documents/{docId}`. */
interface DocumentsRepository {
    fun observeDocuments(familyId: String): Flow<List<FamilyDocument>>
    suspend fun save(familyId: String, document: FamilyDocument, byUid: String): Result<FamilyDocument>
    suspend fun delete(familyId: String, id: String): Result<Unit>
}
