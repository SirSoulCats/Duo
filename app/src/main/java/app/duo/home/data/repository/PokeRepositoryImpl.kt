package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.Poke
import app.duo.home.domain.repository.PokeRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PokeRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : PokeRepository {

    private fun col(familyId: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(FirestorePaths.POKES)

    override suspend fun send(familyId: String, poke: Poke): Result<Poke> = runCatching {
        val ref = col(familyId).document()
        val saved = poke.copy(id = ref.id, createdAt = Dates.now())
        ref.set(saved).await()
        saved
    }

    override fun observeRecent(familyId: String, sinceMillis: Long): Flow<List<Poke>> = callbackFlow {
        val reg = col(familyId).whereGreaterThan("createdAt", sinceMillis).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<Poke>() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override suspend fun fetchRecent(familyId: String, sinceMillis: Long): Result<List<Poke>> = runCatching {
        col(familyId).whereGreaterThan("createdAt", sinceMillis).get(Source.SERVER).await()
            .documents.mapNotNull { it.toObjectOrNull<Poke>() }
    }
}
