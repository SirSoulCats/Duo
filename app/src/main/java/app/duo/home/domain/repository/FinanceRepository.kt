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
