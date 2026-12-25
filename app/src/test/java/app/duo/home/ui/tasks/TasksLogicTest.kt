package app.duo.home.ui.tasks

import app.duo.home.data.model.Subtask
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskRepeats
import app.duo.home.data.model.TaskTags
import app.duo.home.data.model.TaskTemplate
import app.duo.home.data.repository.TaskRepositoryImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TasksLogicTest {

    private val today = LocalDate.of(2026, 12, 9) // среда
    private val me = "uid-me"
    private val partner = "uid-partner"
    private val members = listOf(me, partner)

    private fun millis(d: LocalDate): Long = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun date(t: Task): LocalDate? = t.dueDate?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }

    // ---------- nextOccurrence ----------

    @Test
    fun `daily repeat moves due by one day and keeps assignee without rotation`() {
        val t = Task(id = "1", title = "Полить цветы", assigneeUid = me, repeatRule = "daily", dueDate = millis(today))
        val next = TaskRepositoryImpl.nextOccurrence(t, members, today)
        assertEquals(today.plusDays(1), date(next))
        assertEquals(me, next.assigneeUid)
        assertEquals("", next.id)
        assertFalse(next.done)
    }

    @Test
    fun `rotation hands the next occurrence to the other partner`() {
        val t = Task(id = "1", title = "Мусор", assigneeUid = me, repeatRule = "weekly", rotate = true, dueDate = millis(today))
        val next = TaskRepositoryImpl.nextOccurrence(t, members, today)
        assertEquals(partner, next.assigneeUid)
        assertEquals(today.plusWeeks(1), date(next))
        // и обратно
        val afterNext = TaskRepositoryImpl.nextOccurrence(next.copy(id = "2"), members, today)
        assertEquals(me, afterNext.assigneeUid)
    }

    @Test
    fun `rotation is ignored for together tasks and single member`() {
        val together = Task(id = "1", assigneeUid = "", repeatRule = "daily", rotate = true, dueDate = millis(today))
        assertEquals("", TaskRepositoryImpl.nextOccurrence(together, members, today).assigneeUid)

        val solo = Task(id = "2", assigneeUid = me, repeatRule = "daily", rotate = true, dueDate = millis(today))
        assertEquals(me, TaskRepositoryImpl.nextOccurrence(solo, listOf(me), today).assigneeUid)
    }

    @Test
    fun `overdue repeat re-bases from today instead of catching up`() {
        val t = Task(id = "1", assigneeUid = me, repeatRule = "daily", dueDate = millis(today.minusDays(10)))
        assertEquals(today.plusDays(1), date(TaskRepositoryImpl.nextOccurrence(t, members, today)))

        val w = t.copy(repeatRule = "weekly", dueDate = millis(today.minusDays(20)))
        assertEquals(today.plusWeeks(1), date(TaskRepositoryImpl.nextOccurrence(w, members, today)))
    }

    @Test
    fun `monthly repeat without due date starts from today and resets subtasks and nudges`() {
        val t = Task(
            id = "1", assigneeUid = me, repeatRule = "monthly", dueDate = null,
            subtasks = listOf(Subtask("а", true), Subtask("б", false)),
            nudgedAt = 123L, nudgedByUid = partner, doneByUid = me, doneAt = 5L,
        )
        val next = TaskRepositoryImpl.nextOccurrence(t, members, today)
        assertEquals(today.plusMonths(1), date(next))
        assertTrue(next.subtasks.none { it.done })
        assertEquals(2, next.subtasks.size)
        assertNull(next.nudgedAt)
        assertEquals("", next.nudgedByUid)
        assertNull(next.doneAt)
    }

    // ---------- filters ----------

    @Test
    fun `filters match by assignee, date and done state`() {
        val mine = Task(assigneeUid = me, dueDate = millis(today))
        val theirs = Task(assigneeUid = partner, dueDate = millis(today.minusDays(1)))
        val together = Task(assigneeUid = "", dueDate = millis(today.plusDays(3)))
        val done = Task(assigneeUid = me, done = true, doneAt = 1L)

        fun m(t: Task, f: TaskFilter) = TasksViewModel.matches(t, f, me, partner, today)

        assertTrue(m(mine, TaskFilter.ALL)); assertFalse(m(done, TaskFilter.ALL))
        assertTrue(m(mine, TaskFilter.MINE)); assertFalse(m(theirs, TaskFilter.MINE))
        assertTrue(m(theirs, TaskFilter.PARTNER)); assertFalse(m(together, TaskFilter.PARTNER))
        assertTrue(m(together, TaskFilter.TOGETHER))
        assertTrue(m(mine, TaskFilter.TODAY)); assertTrue(m(theirs, TaskFilter.TODAY)); assertFalse(m(together, TaskFilter.TODAY))
        assertTrue(m(theirs, TaskFilter.OVERDUE)); assertFalse(m(mine, TaskFilter.OVERDUE))
        assertTrue(m(done, TaskFilter.DONE)); assertFalse(m(mine, TaskFilter.DONE))
    }

    @Test
    fun `partner filter is empty when there is no partner`() {
        val t = Task(assigneeUid = partner)
        assertFalse(TasksViewModel.matches(t, TaskFilter.PARTNER, me, null, today))
    }

    @Test
    fun `together tasks inherit filter ownership from subtasks`() {
        // Замечание 23.12: основная «вместе», но у шагов есть исполнители —
        // фильтры «моё/партнёра» смотрят на подзадачи.
        val withSteps = Task(
            assigneeUid = "",
            subtasks = listOf(Subtask("а", assigneeUid = me), Subtask("б", assigneeUid = partner)),
        )
        val noSteps = Task(assigneeUid = "")
        fun m(t: Task, f: TaskFilter) = TasksViewModel.matches(t, f, me, partner, today)

        assertTrue(m(withSteps, TaskFilter.MINE))
        assertTrue(m(withSteps, TaskFilter.PARTNER))
        assertTrue(m(withSteps, TaskFilter.TOGETHER))
        assertFalse(m(noSteps, TaskFilter.MINE))
        assertFalse(m(noSteps, TaskFilter.PARTNER))
        assertTrue(m(noSteps, TaskFilter.TOGETHER))

        // Назначена конкретно — подзадачи чужого исполнителя задачу не перетягивают.
        val hers = Task(assigneeUid = partner, subtasks = listOf(Subtask("а", assigneeUid = me)))
        assertTrue(m(hers, TaskFilter.PARTNER))
        assertFalse(m(hers, TaskFilter.MINE))
        assertFalse(m(hers, TaskFilter.TOGETHER))

        // Та же логика действует и для закрытых задач (секция «Выполнено»).
        assertTrue(TasksViewModel.matchesScope(withSteps.copy(done = true), TaskFilter.MINE, me, partner))
        assertTrue(TasksViewModel.matchesScope(withSteps.copy(done = true), TaskFilter.PARTNER, me, partner))
        assertFalse(TasksViewModel.matchesScope(noSteps.copy(done = true), TaskFilter.MINE, me, partner))
    }

    // ---------- sections ----------

    @Test
    fun `open sections are grouped and ordered by urgency`() {
        val list = listOf(
            Task(title = "later", dueDate = millis(today.plusDays(30)), createdAt = 1),
            Task(title = "none", createdAt = 2),
            Task(title = "today-low", dueDate = millis(today), priority = 1, createdAt = 3),
            Task(title = "today-high", dueDate = millis(today), priority = 3, createdAt = 4),
            Task(title = "overdue", dueDate = millis(today.minusDays(2)), createdAt = 5),
            Task(title = "tomorrow", dueDate = millis(today.plusDays(1)), createdAt = 6),
            Task(title = "week", dueDate = millis(today.plusDays(4)), createdAt = 7), // воскресенье 13.12
        )
        val sections = TasksViewModel.openSections(list, today)
        assertEquals(listOf("Просрочено", "Сегодня", "Завтра", "На этой неделе", "Позже", "Без срока"), sections.map { it.title })
        // внутри «Сегодня» — сначала высокий приоритет
        assertEquals(listOf("today-high", "today-low"), sections[1].tasks.map { it.title })
        assertEquals(listOf("week"), sections[3].tasks.map { it.title })
    }

    @Test
    fun `done sections split today, yesterday and earlier`() {
        val list = listOf(
            Task(title = "old", done = true, doneAt = millis(today.minusDays(5)) + 1000),
            Task(title = "t", done = true, doneAt = millis(today) + 1000),
            Task(title = "y", done = true, doneAt = millis(today.minusDays(1)) + 1000),
        )
        val sections = TasksViewModel.doneSections(list, today)
        assertEquals(listOf("Сегодня", "Вчера", "Ранее"), sections.map { it.title })
    }

    @Test
    fun `done pill shows completion date and who closed it, not the due date`() {
        val partnerName = "Нюта"
        // срок был 3 дня назад, закрыли вчера партнёром → чип про ВЫПОЛНЕНИЕ
        val closedByPartner = Task(
            done = true, doneAt = millis(today.minusDays(1)) + 1000, doneByUid = partner,
            dueDate = millis(today.minusDays(3)),
        )
        assertEquals("✓ вчера · Нюта", donePill(closedByPartner, today, me, partner, partnerName))
        // закрыто мной сегодня
        val mine = Task(done = true, doneAt = millis(today) + 1000, doneByUid = me)
        assertEquals("✓ сегодня · я", donePill(mine, today, me, partner, partnerName))
        // старые записи без doneAt — только кто
        assertEquals("✓ я", donePill(Task(done = true, doneByUid = me), today, me, partner, partnerName))
        // без данных о ком — только дата
        assertEquals("✓ 5 дек", donePill(Task(done = true, doneAt = millis(today.minusDays(4)) + 1000), today, me, partner, partnerName))
        // у открытой задачи чипа нет
        assertNull(donePill(Task(title = "открыта"), today, me, partner, partnerName))
    }

    @Test
    fun `scope filter applies to closed tasks too`() {
        val mineDone = Task(done = true, assigneeUid = me, doneAt = millis(today))
        val herDone = Task(done = true, assigneeUid = partner, doneAt = millis(today))
        val togetherDone = Task(done = true, assigneeUid = "", doneAt = millis(today))
        assertTrue(TasksViewModel.matchesScope(mineDone, TaskFilter.MINE, me, partner))
        assertFalse(TasksViewModel.matchesScope(herDone, TaskFilter.MINE, me, partner))
        assertTrue(TasksViewModel.matchesScope(herDone, TaskFilter.PARTNER, me, partner))
        assertTrue(TasksViewModel.matchesScope(togetherDone, TaskFilter.TOGETHER, me, partner))
        assertTrue(TasksViewModel.matchesScope(mineDone, TaskFilter.ALL, me, partner))
        assertFalse(TasksViewModel.matchesScope(Task(assigneeUid = me), TaskFilter.PARTNER, me, partner))
    }

    @Test
    fun `task helpers`() {
        assertTrue(Task(repeatRule = "weekly").isRepeating)
        assertFalse(Task(repeatRule = "none").isRepeating)
        assertEquals(1, Task(subtasks = listOf(Subtask("a", true), Subtask("b"))).subtasksDone)
    }

    // ---------- циклы подзадач и пользовательские повторы ----------

    @Test
    fun `subtask cycles reset independently of the parent task`() {
        val stale = Subtask(
            title = "кухня", done = true, repeatRule = "daily",
            cycleKey = TaskRepeats.cycleKeyFor("daily", today.minusDays(1)),
            doneByUid = partner, doneAt = millis(today.minusDays(1)),
        )
        val plain = Subtask(title = "ванная", done = true)
        // вчера ≠ сегодня → циклический шаг сброшен, обычный не тронут (родитель не участвует)
        val reset = TaskRepeats.resetCycles(listOf(stale, plain), today)
        assertFalse(reset[0].done)
        assertEquals("", reset[0].doneByUid)
        assertNull(reset[0].doneAt)
        assertEquals(TaskRepeats.cycleKeyFor("daily", today), reset[0].cycleKey)
        assertTrue(reset[1].done)
        // в ту же эпоху цикла — не сбрасываем
        val fresh = stale.copy(cycleKey = TaskRepeats.cycleKeyFor("daily", today))
        assertTrue(TaskRepeats.resetCycles(listOf(fresh), today)[0].done)
        // недельный цикл: ключ — понедельник, вторник и воскресенье одной недели
        assertEquals(
            TaskRepeats.cycleKeyFor("weekly", LocalDate.of(2026, 12, 7)),
            TaskRepeats.cycleKeyFor("weekly", LocalDate.of(2026, 12, 13)),
        )
        assertTrue(TaskRepeats.resetCycles(emptyList(), today).isEmpty())
    }

    @Test
    fun `custom repeat rules move the due date and label themselves`() {
        assertEquals(today.plusDays(7), date(TaskRepositoryImpl.nextOccurrence(Task(id = "1", repeatRule = "every:7d", dueDate = millis(today)), members, today)))
        assertEquals(today.plusWeeks(2), TaskRepeats.nextRepeatDate(today, "every:2w"))
        assertEquals(today.plusMonths(3), TaskRepeats.nextRepeatDate(today, "every:3m"))
        // 9.12.2026 — среда; days:1,3 → ближайший понедельник 14.12
        assertEquals(LocalDate.of(2026, 12, 14), TaskRepeats.nextRepeatDate(LocalDate.of(2026, 12, 9), "days:1,3"))
        // просроченный «каждые 2 дня» не догоняет пропущенные — следующий от сегодня
        assertEquals(today.plusDays(2), date(TaskRepositoryImpl.nextOccurrence(Task(id = "1", repeatRule = "every:2d", dueDate = millis(today.minusDays(9))), members, today)))
        assertEquals("каждые 7 дн.", repeatLabel("every:7d"))
        assertEquals("каждую неделю", repeatLabel("every:1w"))
        assertEquals("пн, ср", repeatLabel("days:1,3"))
        assertEquals("ежедневно", repeatLabel("daily"))
        assertEquals("", repeatLabel("none"))
    }

    // ---------- шаблоны и теги ----------

    @Test
    fun `template keeps everything except due date and resets subtasks`() {
        val src = Task(
            id = "t1", title = "Генеральная уборка", notes = "с окнами", assigneeUid = partner, dueDate = millis(today), dueTime = "18:00",
            repeatRule = "monthly", rotate = true, priority = 2, tags = listOf("дом", "уборка"),
            subtasks = listOf(Subtask("кухня", true), Subtask("ванная", false)), done = true, doneAt = 1L,
        )
        val tpl = TaskTemplate.from(src, me)
        assertEquals("", tpl.id)
        assertEquals(me, tpl.createdByUid)
        assertEquals(partner, tpl.defaultAssigneeUid)
        assertEquals("monthly", tpl.repeatRule)
        assertTrue(tpl.rotate)
        assertTrue(tpl.subtasks.none { it.done })

        val task = tpl.toTask(assigneeUid = me, dueDate = millis(today.plusDays(2)), createdByUid = me)
        assertEquals("", task.id)
        assertEquals("Генеральная уборка", task.title)
        assertEquals(me, task.assigneeUid)
        assertEquals(today.plusDays(2), date(task))
        assertEquals("", task.dueTime)
        assertFalse(task.done)
        assertNull(task.doneAt)
        assertEquals(listOf("дом", "уборка"), task.tags)
    }

    @Test
    fun `together task gives template without default assignee`() {
        assertNull(TaskTemplate.from(Task(title = "x", assigneeUid = ""), me).defaultAssigneeUid)
    }

    @Test
    fun `base tags are plenty, unique and lowercase`() {
        assertTrue(TaskTags.BASE.size >= 40)
        assertEquals(TaskTags.BASE.size, TaskTags.BASE.distinct().size)
        assertTrue(TaskTags.BASE.all { it == it.lowercase() && it.isNotBlank() && ' ' !in it })
    }

    // ---------- 0.8.1: календарь ----------

    @Test
    fun `month grid starts on monday and covers whole month`() {
        val grid = TasksViewModel.monthGrid(LocalDate.of(2026, 12, 1)) // 1 декабря 2026 — вторник
        assertEquals(0, grid.size % 7)
        assertNull(grid[0])
        assertEquals(LocalDate.of(2026, 12, 1), grid[1])
        assertEquals(31, grid.count { it != null })
        assertEquals(LocalDate.of(2026, 12, 31), grid.last { it != null })
        val feb = TasksViewModel.monthGrid(LocalDate.of(2027, 2, 15)) // 1 февраля 2027 — понедельник
        assertEquals(LocalDate.of(2027, 2, 1), feb[0])
        assertEquals(28, feb.size)
    }

    @Test
    fun `tasks by day and day list sort open first`() {
        val all = listOf(
            Task(id = "a", title = "A", dueDate = millis(today), priority = 1),
            Task(id = "b", title = "B", dueDate = millis(today), priority = 3),
            Task(id = "c", title = "C", dueDate = millis(today), done = true, priority = 3),
            Task(id = "d", title = "D", dueDate = millis(today.plusDays(1))),
            Task(id = "e", title = "E", dueDate = millis(today.plusMonths(1))),
            Task(id = "f", title = "F", dueDate = null),
        )
        val byDay = TasksViewModel.byDay(all, today.withDayOfMonth(1))
        assertEquals(setOf(today, today.plusDays(1)), byDay.keys)
        assertEquals(3, byDay[today]?.size)
        assertEquals(listOf("b", "a", "c"), TasksViewModel.tasksOn(all, today).map { it.id })
        assertTrue(TasksViewModel.tasksOn(all, today.plusDays(5)).isEmpty())
    }

    // ---------- У12 фаза 2: снимок черновика редактора ----------

    @Test
    fun `task draft snapshot is stable for identical editor state`() {
        fun snap(
            title: String = "Купить корм",
            subtasks: List<Subtask> = listOf(Subtask(title = "Открыть"), Subtask(title = "Насыпать", done = true)),
            newSubtask: String = "",
        ) = taskDraftSnapshot(
            title = title, notes = "", assigneeUid = "uid-me", dueIso = null, dueTime = "",
            priority = 0, repeatRule = "none", rotate = false, tags = "", subtasks = subtasks, newSubtask = newSubtask,
        )
        assertEquals(snap(), snap())
        // Любое изменение полей редактора — другой снимок (dirty).
        assertFalse(snap() == snap(title = "Другой корм"))
        assertFalse(snap() == snap(newSubtask = "ещё шаг"))
        // Подзадачи участвуют целиком: исполнитель и цикл шага тоже правки.
        assertFalse(snap() == snap(subtasks = listOf(Subtask(title = "Открыть", assigneeUid = "uid-partner"), Subtask(title = "Насыпать", done = true))))
        assertFalse(snap() == snap(subtasks = listOf(Subtask(title = "Открыть", repeatRule = "daily"), Subtask(title = "Насыпать", done = true))))
        assertFalse(snap() == snap(subtasks = listOf(Subtask(title = "Открыть"), Subtask(title = "Насыпать"))))
    }
}
