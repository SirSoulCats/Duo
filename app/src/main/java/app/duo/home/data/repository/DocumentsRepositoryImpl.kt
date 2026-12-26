package app.duo.home.data.repository

import app.duo.home.core.security.FamilyCrypto
import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.FamilyDocument
import app.duo.home.domain.repository.DocumentsRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DocumentsRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
    private val crypto: FamilyCrypto,
) : DocumentsRepository {

    private fun col(familyId: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(FirestorePaths.DOCUMENTS)

    // Проекция без pagesBase64Webp (B1): метаданные расшифровываются как обычно (поля из select старше),
    // страницы догружаются fetchDocument в просмотрщике/редакторе. Сохранять lean-объекты нельзя!
    override fun observeDocumentsLight(familyId: String): Flow<List<FamilyDocument>> = callbackFlow {
        val reg = col(familyId)
            .select(
                "title", "category", "ownerUid", "documentNumber", "issueDate",
                "expiryDate", "notes", "createdByUid", "createdAt", "updatedAt",
            )
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<FamilyDocument>() }.orEmpty())
            }
        awaitClose { reg.remove() }
    }
        // Номер/заметки расшифровываем вне main-потока (страниц в проекции нет — дешевле).
        .map { list -> list.map { decrypt(familyId, it) } }
        .flowOn(Dispatchers.Default)

    override suspend fun fetchDocument(familyId: String, documentId: String): FamilyDocument? = runCatching {
        col(familyId).document(documentId).get().await().toObjectOrNull<FamilyDocument>()
            ?.let { decrypt(familyId, it) }
    }.getOrNull()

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
        // Номер, заметки и сканы лежат в Firestore зашифрованными (ENCv1) — расшифровываем вне main-потока.
        .map { list -> list.map { decrypt(familyId, it) } }
        .flowOn(Dispatchers.Default)

    private suspend fun decrypt(familyId: String, d: FamilyDocument): FamilyDocument = d.copy(
        documentNumber = crypto.decrypt(familyId, d.documentNumber),
        notes = crypto.decrypt(familyId, d.notes),
        pagesBase64Webp = d.pagesBase64Webp.mapNotNull { crypto.decryptBase64Blob(familyId, it) },
    )

    private suspend fun encrypt(familyId: String, d: FamilyDocument): FamilyDocument = d.copy(
        documentNumber = crypto.encrypt(familyId, d.documentNumber),
        notes = crypto.encrypt(familyId, d.notes),
        pagesBase64Webp = d.pagesBase64Webp.map { crypto.encryptBase64Blob(familyId, it) },
    )

    override suspend fun fetchDocuments(familyId: String): Result<List<FamilyDocument>> = runCatching {
        col(familyId).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<FamilyDocument>() }.map { it.copy(pagesBase64Webp = emptyList()) }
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
        // В облако уходит только шифртекст (AES-256-GCM, байты страниц — без лишнего base64-роста).
        doc.set(encrypt(familyId, saved)).await()
        saved
    }

    override suspend fun delete(familyId: String, id: String): Result<Unit> = runCatching {
        col(familyId).document(id).delete().await()
    }
}
