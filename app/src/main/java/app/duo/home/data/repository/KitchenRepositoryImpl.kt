package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.KitchenSettings
import app.duo.home.domain.repository.KitchenRepository
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Ф3: настройки кухни (`kitchenSettings/main`) — по образцу FinanceRepositoryImpl. */
@Singleton
class KitchenRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : KitchenRepository {

    private fun settings(familyId: String): DocumentReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.KITCHEN_SETTINGS).document("main")

    override fun observeSettings(familyId: String): Flow<KitchenSettings> = callbackFlow {
        val reg = settings(familyId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(KitchenSettings())
                return@addSnapshotListener
            }
            trySend(snapshot?.toObjectOrNull<KitchenSettings>() ?: KitchenSettings())
        }
        awaitClose { reg.remove() }
    }

    override suspend fun saveSettings(familyId: String, settings: KitchenSettings): Result<Unit> = runCatching {
        settings(familyId).set(settings.copy(updatedAt = Dates.now())).await()
    }

    override suspend fun pantryCollectionNotEmpty(familyId: String, collection: String): Result<Boolean> = runCatching {
        val snap = db.collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(collection).limit(1).get().await()
        !snap.isEmpty
    }
}
