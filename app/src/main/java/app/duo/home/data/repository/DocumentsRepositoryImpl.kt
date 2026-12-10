package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.FamilyDocument
import app.duo.home.domain.repository.DocumentsRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DocumentsRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : DocumentsRepository {

    private fun col(familyId: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(FirestorePaths.DOCUMENTS)

    override fun observeDocuments(familyId: String): Flow<List<FamilyDocument>> = callbackFlow {
        val reg = col(familyId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<FamilyDocument>() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override suspend fun save(familyId: String, document: FamilyDocument, byUid: String): Result<FamilyDocument> = runCatching {
        val now = Dates.now()
        val doc = if (document.id.isBlank()) col(familyId).document() else col(familyId).document(document.id)
        val saved = document.copy(
            id = doc.id,
            title = document.title.trim(),
            documentNumber = document.documentNumber.trim(),
            notes = document.notes.trim(),
            updatedAt = now,
            createdAt = if (document.createdAt == 0L) now else document.createdAt,
            createdByUid = document.createdByUid.ifBlank { byUid },
        )
        // Документ Firestore ≤ 1 МиБ: страницы WebP ≤ 1024 px при q80 — обычно 60–150 КБ, поэтому до ~6 страниц на документ.
        doc.set(saved).await()
        saved
    }

    override suspend fun delete(familyId: String, id: String): Result<Unit> = runCatching {
        col(familyId).document(id).delete().await()
    }
}
