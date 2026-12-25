package app.duo.home.domain.repository

import app.duo.home.data.model.Expense
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.MeterReading
import app.duo.home.data.model.RecurringPayment
import kotlinx.coroutines.flow.Flow

interface FinanceRepository {
    /** Все траты семьи (долгов в паре нет — только кто и сколько платил). */
    fun observeExpenses(familyId: String): Flow<List<Expense>>
    suspend fun addExpense(familyId: String, expense: Expense): Result<Expense>

    /**
     * Ф1 «Разделить чек»: несколько трат одной операцией (WriteBatch, всё или ничего).
     * Если задан [replaceExpenseId] — исходный документ удаляется тем же батчем
     * (разделение уже записанной траты заменяет её частями атомарно).
     */
    suspend fun addExpenses(familyId: String, expenses: List<Expense>, replaceExpenseId: String? = null): Result<List<Expense>> {
        // Запасная реализация для фейков/прочих вызовов; прод-реализация — батч в FinanceRepositoryImpl.
        if (!replaceExpenseId.isNullOrBlank()) deleteExpense(familyId, replaceExpenseId).getOrElse { return Result.failure(it) }
        val saved = mutableListOf<Expense>()
        for (e in expenses) {
            addExpense(familyId, e).fold(onSuccess = { saved += it }, onFailure = { return Result.failure(it) })
        }
        return Result.success(saved)
    }
    suspend fun updateExpense(familyId: String, expense: Expense): Result<Unit>
    suspend fun deleteExpense(familyId: String, expenseId: String): Result<Unit>

    fun observeRecurring(familyId: String): Flow<List<RecurringPayment>>

    /** Разовая выборка регулярных платежей с сервера (фоновые напоминания). */
    suspend fun fetchRecurring(familyId: String): Result<List<RecurringPayment>>
    suspend fun upsertRecurring(familyId: String, payment: RecurringPayment): Result<RecurringPayment>
    suspend fun deleteRecurring(familyId: String, paymentId: String): Result<Unit>

    fun observeReadings(familyId: String): Flow<List<MeterReading>>
    suspend fun addReading(familyId: String, reading: MeterReading): Result<MeterReading>
    suspend fun deleteReading(familyId: String, readingId: String): Result<Unit>

    fun observeSettings(familyId: String): Flow<FinanceSettings>
    suspend fun saveSettings(familyId: String, settings: FinanceSettings): Result<Unit>
}
