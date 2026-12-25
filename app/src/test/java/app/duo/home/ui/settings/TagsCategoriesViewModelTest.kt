package app.duo.home.ui.settings

import app.duo.home.data.model.Expense
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.Family
import app.duo.home.data.model.FinanceSettings
import app.duo.home.data.model.KitchenSettings
import app.duo.home.data.model.Member
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskTemplate
import app.duo.home.domain.repository.DeviceRegistration
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.FinanceRepository
import app.duo.home.domain.repository.KitchenRepository
import app.duo.home.domain.repository.TaskRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.data.model.MeterReading
import app.duo.home.data.model.RecurringPayment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Б1 (фидбек 24.12.2026): операции «своих категорий» на экране «Управление» (бывш.
 * «Категории и теги»).
 *
 * Регрессия: чтение настроек шло через StateFlow-обёртку `settingsNow`, которую никто
 * не собирал (`WhileSubscribed` + только `.value`) — она всегда отдавала пустой документ,
 * и новая категория затирала старую (плюс сбрасывались тарифы/бюджет/лимиты/закреплённые).
 * Тест воспроизводит сценарий через фейки репозиториев: на старом коде падает,
 * на исправленном — накапливает категории и сохраняет остальные поля.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TagsCategoriesViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun member() = Member(uid = "u1", displayName = "Я", familyId = "f1")

    private fun vm(
        finance: FakeFinanceRepository,
        family: FakeFamilyRepository = FakeFamilyRepository(),
        tasks: FakeTaskRepository = FakeTaskRepository(),
        kitchen: FakeKitchenRepository = FakeKitchenRepository(),
    ) = TagsCategoriesViewModel(
        kitchen = kitchen,
        userRepository = FakeUserRepository(member()),
        familyRepository = family,
        tasks = tasks,
        finance = finance,
    )

    @Test
    fun `addCategory appends to existing custom categories and keeps other settings`() = runTest {
        val finance = FakeFinanceRepository(
            FinanceSettings(
                tariffs = mapOf("cold" to 50.0),
                monthlyBudget = 30_000.0,
                customCategories = listOf(ExpenseCategories.CustomCategory("Алкоголь", "🍺")),
            ),
        )
        val vm = vm(finance)
        backgroundScope.launch { vm.state.collect {} } // подписка как у экрана в UI
        advanceUntilIdle()

        vm.addCategory("Быт", "🧴")
        advanceUntilIdle()

        val saved = finance.savedSettings.single()
        assertEquals(listOf("Алкоголь", "Быт"), saved.customCategories.map { it.name })
        assertEquals(50.0, saved.tariffs["cold"]!!, 0.0)
        assertEquals(30_000.0, saved.monthlyBudget, 0.0)
        assertEquals("Категория «Быт» добавлена", vm.state.value.message)
    }

    @Test
    fun `addCategory rejects duplicate custom name without writing`() = runTest {
        val finance = FakeFinanceRepository(
            FinanceSettings(
                customCategories = listOf(ExpenseCategories.CustomCategory("Алкоголь", "🍺")),
            ),
        )
        val vm = vm(finance)
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.addCategory("алкоголь", "🍻")
        advanceUntilIdle()

        assertTrue(finance.savedSettings.isEmpty())
        assertEquals("Категория «алкоголь» уже есть", vm.state.value.message)
    }

    @Test
    fun `renameCategory keeps other categories and migrates expenses`() = runTest {
        val finance = FakeFinanceRepository(
            settings = FinanceSettings(
                tariffs = mapOf("cold" to 50.0),
                customCategories = listOf(
                    ExpenseCategories.CustomCategory("Алкоголь", "🍺"),
                    ExpenseCategories.CustomCategory("Быт", "🧴"),
                ),
            ),
            expenses = listOf(Expense(id = "e1", title = "Пиво", amount = 400.0, category = "Алкоголь")),
        )
        val vm = vm(finance)
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.openRenameCategory(ExpenseCategories.CustomCategory("Алкоголь", "🍺"))
        vm.renameCategory("Спиртное", "🍻")
        advanceUntilIdle()

        val saved = finance.savedSettings.single()
        assertEquals(listOf("Спиртное", "Быт"), saved.customCategories.map { it.name })
        assertEquals(50.0, saved.tariffs["cold"]!!, 0.0)
        assertEquals("Спиртное", finance.updatedExpenses.single().category)
        assertEquals("Категория обновлена · трат перенесено: 1", vm.state.value.message)
    }

    @Test
    fun `deleteCategory keeps other categories and settings`() = runTest {
        val finance = FakeFinanceRepository(
            FinanceSettings(
                tariffs = mapOf("cold" to 50.0),
                monthlyBudget = 30_000.0,
                customCategories = listOf(
                    ExpenseCategories.CustomCategory("Алкоголь", "🍺"),
                    ExpenseCategories.CustomCategory("Быт", "🧴"),
                ),
            ),
        )
        val vm = vm(finance)
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.openDeleteCategory(ExpenseCategories.CustomCategory("Алкоголь", "🍺"))
        vm.confirmDeleteCategory()
        advanceUntilIdle()

        val saved = finance.savedSettings.single()
        assertEquals(listOf("Быт"), saved.customCategories.map { it.name })
        assertEquals(50.0, saved.tariffs["cold"]!!, 0.0)
        assertEquals(30_000.0, saved.monthlyBudget, 0.0)
        assertNull(vm.state.value.renameCategory)
    }

    // ---------------------------------------------------------------- У5: откат удаления

    @Test
    fun `deleteTag offers undo that restores dictionary`() = runTest {
        val family = FakeFamilyRepository(taskTags = listOf("ванная", "кухня"))
        val vm = vm(FakeFinanceRepository(FinanceSettings()), family = family)
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.openDeleteTag("ванная")
        vm.confirmDeleteTag()
        advanceUntilIdle()

        assertEquals(listOf("кухня"), family.savedTags.single())
        assertNotNull(vm.state.value.undoMessage)

        vm.state.value.undoAction!!.invoke()
        advanceUntilIdle()

        assertEquals(listOf("ванная", "кухня"), family.savedTags.last())
        assertNull(vm.state.value.undoMessage)
        assertEquals("Тег восстановлен", vm.state.value.message)
    }

    @Test
    fun `deleteCategory offers undo that restores settings snapshot`() = runTest {
        val finance = FakeFinanceRepository(
            FinanceSettings(
                tariffs = mapOf("cold" to 50.0),
                customCategories = listOf(
                    ExpenseCategories.CustomCategory("Алкоголь", "🍺"),
                    ExpenseCategories.CustomCategory("Быт", "🧴"),
                ),
            ),
        )
        val vm = vm(finance)
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()

        vm.openDeleteCategory(ExpenseCategories.CustomCategory("Алкоголь", "🍺"))
        vm.confirmDeleteCategory()
        advanceUntilIdle()

        assertEquals(listOf("Быт"), finance.savedSettings.single().customCategories.map { it.name })
        assertNotNull(vm.state.value.undoMessage)

        vm.state.value.undoAction!!.invoke()
        advanceUntilIdle()

        val restored = finance.savedSettings.last()
        assertEquals(listOf("Алкоголь", "Быт"), restored.customCategories.map { it.name })
        assertEquals(50.0, restored.tariffs["cold"]!!, 0.0)
        assertNull(vm.state.value.undoMessage)
        assertEquals("Категория «Алкоголь» восстановлена", vm.state.value.message)
    }
}

// ------------------------------------------------------------------ фейки репозиториев

private class FakeUserRepository(private val member: Member) : UserRepository {
    override fun observeMe(): Flow<Member?> = flowOf(member)
    override suspend fun getMe(): Member? = member
    override suspend fun saveProfile(member: Member): Result<Member> = error("не используется в тесте")
    override suspend fun registerCurrentDevice(): Result<DeviceRegistration> = error("не используется в тесте")
    override suspend fun setPrimaryDevice(deviceId: String): Result<Unit> = error("не используется в тесте")
    override suspend fun removeDevice(deviceId: String): Result<Unit> = error("не используется в тесте")
    override suspend fun updateFcmToken(token: String): Result<Unit> = error("не используется в тесте")
    override suspend fun setPartnerNickname(familyId: String, partnerUid: String, nickname: String): Result<Unit> =
        error("не используется в тесте")
    override suspend fun currentDeviceId(): String = error("не используется в тесте")
}

private class FakeFamilyRepository(private val taskTags: List<String>? = null) : FamilyRepository {
    val savedTags = mutableListOf<List<String>>()
    override fun observeFamily(familyId: String): Flow<Family?> = flowOf(Family(id = familyId, taskTags = taskTags))
    override fun observeMembers(familyId: String): Flow<List<app.duo.home.data.model.Member>> = flowOf(emptyList())
    override suspend fun createFamily(me: app.duo.home.data.model.Member, familyName: String): Result<Family> =
        error("не используется в тесте")
    override suspend fun findByInviteCode(code: String): Result<Family?> = error("не используется в тесте")
    override suspend fun getFamily(familyId: String): Result<Family?> = error("не используется в тесте")
    override suspend fun join(familyId: String, inviteCode: String, me: app.duo.home.data.model.Member): Result<Family> =
        error("не используется в тесте")
    override suspend fun updateFamily(familyId: String, familyName: String, relationshipStartDate: String?): Result<Unit> =
        error("не используется в тесте")
    override suspend fun saveTaskTags(familyId: String, tags: List<String>): Result<Unit> {
        savedTags += tags
        return Result.success(Unit)
    }
}

private class FakeTaskRepository : TaskRepository {
    override fun observeTasks(familyId: String, doneWithinDays: Int): Flow<List<Task>> = flowOf(emptyList())
    override fun observeTemplates(familyId: String): Flow<List<TaskTemplate>> = flowOf(emptyList())
    override suspend fun fetchOpen(familyId: String): Result<List<Task>> = error("не используется в тесте")
    override suspend fun add(familyId: String, task: Task): Result<Task> = error("не используется в тесте")
    override suspend fun update(familyId: String, task: Task): Result<Unit> = error("не используется в тесте")
    override suspend fun delete(familyId: String, taskId: String): Result<Unit> = error("не используется в тесте")
    override suspend fun setDone(
        familyId: String,
        task: Task,
        done: Boolean,
        byUid: String,
        memberUids: List<String>,
        assigneeOnDone: String?,
    ): Result<Task?> = error("не используется в тесте")
    override suspend fun setSubtaskDone(familyId: String, task: Task, index: Int, done: Boolean, byUid: String): Result<Unit> =
        error("не используется в тесте")
    override suspend fun setCalendarEvent(familyId: String, taskId: String, eventId: Long?, ownerUid: String): Result<Unit> =
        error("не используется в тесте")
    override suspend fun nudge(familyId: String, taskId: String, byUid: String): Result<Long> =
        error("не используется в тесте")
    override suspend fun saveTemplate(familyId: String, template: TaskTemplate): Result<TaskTemplate> =
        error("не используется в тесте")
    override suspend fun deleteTemplate(familyId: String, templateId: String): Result<Unit> =
        error("не используется в тесте")
    override suspend fun applyTemplate(familyId: String, template: TaskTemplate, task: Task): Result<Task> =
        error("не используется в тесте")
    override suspend fun renameTag(familyId: String, from: String, to: String): Result<Int> =
        error("не используется в тесте")
    override suspend fun removeTag(familyId: String, tag: String): Result<Int> = Result.success(1)
}

private class FakeFinanceRepository(
    settings: FinanceSettings,
    expenses: List<Expense> = emptyList(),
) : FinanceRepository {
    val settingsState = MutableStateFlow(settings)
    val expensesState = MutableStateFlow(expenses)
    val savedSettings = mutableListOf<FinanceSettings>()
    val updatedExpenses = mutableListOf<Expense>()

    override fun observeSettings(familyId: String): Flow<FinanceSettings> = settingsState
    override suspend fun saveSettings(familyId: String, settings: FinanceSettings): Result<Unit> {
        savedSettings += settings
        settingsState.value = settings // эхо Firestore: следующее чтение видит запись
        return Result.success(Unit)
    }

    override fun observeExpenses(familyId: String): Flow<List<Expense>> = expensesState
    override suspend fun updateExpense(familyId: String, expense: Expense): Result<Unit> {
        updatedExpenses += expense
        expensesState.value = expensesState.value.map { if (it.id == expense.id) expense else it }
        return Result.success(Unit)
    }

    override suspend fun addExpense(familyId: String, expense: Expense): Result<Expense> = error("не используется в тесте")
    override suspend fun deleteExpense(familyId: String, expenseId: String): Result<Unit> = error("не используется в тесте")
    override fun observeRecurring(familyId: String): Flow<List<RecurringPayment>> = flowOf(emptyList())
    override suspend fun fetchRecurring(familyId: String): Result<List<RecurringPayment>> = error("не используется в тесте")
    override suspend fun upsertRecurring(familyId: String, payment: RecurringPayment): Result<RecurringPayment> =
        error("не используется в тесте")
    override suspend fun deleteRecurring(familyId: String, paymentId: String): Result<Unit> =
        error("не используется в тесте")
    override fun observeReadings(familyId: String): Flow<List<MeterReading>> = flowOf(emptyList())
    override suspend fun addReading(familyId: String, reading: MeterReading): Result<MeterReading> =
        error("не используется в тесте")
    override suspend fun deleteReading(familyId: String, readingId: String): Result<Unit> =
        error("не используется в тесте")
}

private class FakeKitchenRepository(
    settings: KitchenSettings = KitchenSettings(),
    /** Коллекции отделов, которые «непустые» (для проверки запрета удаления Ф3). */
    private val notEmptyCollections: Set<String> = emptySet(),
) : KitchenRepository {
    val settingsState = MutableStateFlow(settings)
    val savedSettings = mutableListOf<KitchenSettings>()

    override fun observeSettings(familyId: String): Flow<KitchenSettings> = settingsState
    override suspend fun saveSettings(familyId: String, settings: KitchenSettings): Result<Unit> {
        savedSettings += settings
        settingsState.value = settings // эхо Firestore
        return Result.success(Unit)
    }

    override suspend fun pantryCollectionNotEmpty(familyId: String, collection: String): Result<Boolean> =
        Result.success(collection in notEmptyCollections)
}
