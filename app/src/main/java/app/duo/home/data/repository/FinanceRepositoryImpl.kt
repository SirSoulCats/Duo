package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.Expense
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.MeterReading
import app.duo.home.data.model.RecurringPayment
import app.duo.home.domain.repository.FinanceRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FinanceRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : FinanceRepository {

    private fun family(familyId: String) = db.collection(FirestorePaths.FAMILIES).document(familyId)
    private fun expenses(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.EXPENSES)
    private fun recurring(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.RECURRING_PAYMENTS)
    private fun readings(familyId: String): CollectionReference = family(familyId).collection(FirestorePaths.METER_READINGS)
    private fun settings(familyId: String) = family(familyId).collection(FirestorePaths.FINANCE_SETTINGS).document("main")

    private inline fun <reified T : Any> Query.observeList(): Flow<List<T>> = callbackFlow {
        val reg = addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<T>() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override fun observeExpenses(familyId: String): Flow<List<Expense>> = expenses(familyId).observeList()

    override suspend fun addExpense(familyId: String, expense: Expense): Result<Expense> = runCatching {
        val ref = expenses(familyId).document()
        val now = Dates.now()
        val saved = expense.copy(id = ref.id, createdAt = now, updatedAt = now, date = if (expense.date > 0) expense.date else now)
        ref.set(saved).await()
        saved
    }

    override suspend fun addExpenses(familyId: String, parts: List<Expense>, replaceExpenseId: String?): Result<List<Expense>> = runCatching {
        val now = Dates.now()
        val coll = expenses(familyId)
        val saved = parts.map { e ->
            val ref = coll.document()
            e.copy(id = ref.id, createdAt = now, updatedAt = now, date = if (e.date > 0) e.date else now)
        }
        val batch = db.batch()
        if (!replaceExpenseId.isNullOrBlank()) batch.delete(coll.document(replaceExpenseId))
        saved.forEach { e -> batch.set(coll.document(e.id), e) }
        batch.commit().await()
        saved
    }

    override suspend fun updateExpense(familyId: String, expense: Expense): Result<Unit> = runCatching {
        expenses(familyId).document(expense.id).set(expense.copy(updatedAt = Dates.now())).await()
    }

    override suspend fun deleteExpense(familyId: String, expenseId: String): Result<Unit> = runCatching {
        expenses(familyId).document(expenseId).delete().await()
    }

    override fun observeRecurring(familyId: String): Flow<List<RecurringPayment>> = recurring(familyId).observeList()

    override suspend fun fetchRecurring(familyId: String): Result<List<RecurringPayment>> = runCatching {
        recurring(familyId).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<RecurringPayment>() }
    }

    override suspend fun upsertRecurring(familyId: String, payment: RecurringPayment): Result<RecurringPayment> = runCatching {
        val ref = if (payment.id.isBlank()) recurring(familyId).document() else recurring(familyId).document(payment.id)
        val now = Dates.now()
        val saved = payment.copy(id = ref.id, createdAt = if (payment.createdAt > 0) payment.createdAt else now, updatedAt = now)
        ref.set(saved).await()
        saved
    }

    override suspend fun deleteRecurring(familyId: String, paymentId: String): Result<Unit> = runCatching {
        recurring(familyId).document(paymentId).delete().await()
    }

    override fun observeReadings(familyId: String): Flow<List<MeterReading>> = readings(familyId).observeList()

    override suspend fun addReading(familyId: String, reading: MeterReading): Result<MeterReading> = runCatching {
        val ref = readings(familyId).document()
        val saved = reading.copy(id = ref.id, createdAt = Dates.now())
        ref.set(saved).await()
        saved
    }

    override suspend fun deleteReading(familyId: String, readingId: String): Result<Unit> = runCatching {
        readings(familyId).document(readingId).delete().await()
    }

    override fun observeSettings(familyId: String): Flow<FinanceSettings> = callbackFlow {
        val reg = settings(familyId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(FinanceSettings())
                return@addSnapshotListener
            }
            trySend(snapshot?.toObjectOrNull<FinanceSettings>() ?: FinanceSettings())
        }
        awaitClose { reg.remove() }
    }

    override suspend fun saveSettings(familyId: String, settings: FinanceSettings): Result<Unit> = runCatching {
        settings(familyId).set(settings.copy(updatedAt = Dates.now())).await()
    }
}
