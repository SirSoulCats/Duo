package app.duo.home.data.repository

import app.duo.home.core.util.Dates
import app.duo.home.data.firestore.FirestorePaths
import app.duo.home.data.firestore.toObjectOrNull
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskRepeats
import app.duo.home.data.model.TaskTemplate
import app.duo.home.domain.repository.TaskRepository
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaskRepositoryImpl @Inject constructor(
    private val db: FirebaseFirestore,
) : TaskRepository {

    private fun col(familyId: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(FirestorePaths.TASKS)

    private fun Query.observe(): Flow<List<Task>> = callbackFlow {
        val reg = addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            trySend(snapshot?.documents?.mapNotNull { it.toObjectOrNull<Task>() }.orEmpty())
        }
        awaitClose { reg.remove() }
    }

    override fun observeTasks(familyId: String, doneWithinDays: Int): Flow<List<Task>> {
        val open = col(familyId).whereEqualTo("done", false).observe()
        val since = Dates.now() - doneWithinDays * 24L * 60 * 60 * 1000
        val recentlyDone = col(familyId).whereGreaterThan("doneAt", since).observe()
        return combine(open, recentlyDone) { a, b -> (a + b.filter { it.done }).distinctBy { it.id } }
    }

    override suspend fun fetchOpen(familyId: String): Result<List<Task>> = runCatching {
        col(familyId).whereEqualTo("done", false).get(Source.SERVER).await().documents.mapNotNull { it.toObjectOrNull<Task>() }
    }

    override suspend fun add(familyId: String, task: Task): Result<Task> = runCatching {
        val ref = col(familyId).document()
        val now = Dates.now()
        val saved = task.copy(id = ref.id, createdAt = now, updatedAt = now)
        ref.set(saved).await()
        saved
    }

    override suspend fun update(familyId: String, task: Task): Result<Unit> = runCatching {
        col(familyId).document(task.id).set(task.copy(updatedAt = Dates.now())).await()
    }

    override suspend fun delete(familyId: String, taskId: String): Result<Unit> = runCatching {
        col(familyId).document(taskId).delete().await()
    }

    override suspend fun setDone(familyId: String, task: Task, done: Boolean, byUid: String, memberUids: List<String>, assigneeOnDone: String?): Result<Task?> = runCatching {
        val now = Dates.now()
        // Владелец выполнения: кому назначаем при закрытии (null — оставляем как было).
        val effective = if (done && assigneeOnDone != null) task.copy(assigneeUid = assigneeOnDone) else task
        val fields = mutableMapOf<String, Any?>(
            "done" to done,
            "doneByUid" to if (done) byUid else "",
            "doneAt" to if (done) now else null,
            "updatedAt" to now,
        )
        if (done && assigneeOnDone != null) fields["assigneeUid"] = assigneeOnDone
        col(familyId).document(task.id).set(fields, SetOptions.merge()).await()
        if (done && effective.isRepeating) {
            // Новый цикл — на исходном назначении (замечание 22.12 и 23.12): выбор «кто выполнил»
            // влияет только на выполненную копию; rotate продолжает очередь с ИСХОДНОГО
            // исполнителя, а не с отметившего (иначе у «вместе» цикл «съезжал» на выполнившего).
            val next = nextOccurrence(task, memberUids)
            val ref = col(familyId).document()
            val saved = next.copy(id = ref.id, createdAt = now, updatedAt = now)
            ref.set(saved).await()
            saved
        } else {
            null
        }
    }

    override suspend fun setSubtaskDone(familyId: String, task: Task, index: Int, done: Boolean, byUid: String): Result<Unit> = runCatching {
        val now = Dates.now()
        val today = LocalDate.now()
        val updated = task.subtasks.mapIndexed { i, st ->
            when {
                i != index -> st
                done -> st.copy(
                    done = true,
                    doneByUid = byUid,
                    doneAt = now,
                    cycleKey = if (st.hasCycle) TaskRepeats.cycleKeyFor(st.repeatRule, today) else st.cycleKey,
                )
                else -> st.copy(done = false, doneByUid = "", doneAt = null)
            }
        }
        col(familyId).document(task.id).set(mapOf("subtasks" to updated, "updatedAt" to now), SetOptions.merge()).await()
    }

    override suspend fun setCalendarEvent(familyId: String, taskId: String, eventId: Long?, ownerUid: String): Result<Unit> = runCatching {
        col(familyId).document(taskId).set(mapOf("calendarEventId" to eventId, "calendarOwnerUid" to ownerUid), SetOptions.merge()).await()
    }

    override suspend fun nudge(familyId: String, taskId: String, byUid: String): Result<Long> = runCatching {
        val at = Dates.now()
        col(familyId).document(taskId).set(mapOf("nudgedAt" to at, "nudgedByUid" to byUid), SetOptions.merge()).await()
        at
    }

    // ---------------- Шаблоны ----------------

    private fun templates(familyId: String): CollectionReference =
        db.collection(FirestorePaths.FAMILIES).document(familyId).collection(FirestorePaths.TASK_TEMPLATES)

    override fun observeTemplates(familyId: String): Flow<List<TaskTemplate>> = callbackFlow {
        val reg = templates(familyId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                trySend(emptyList())
                return@addSnapshotListener
            }
            val list = snapshot?.documents?.mapNotNull { it.toObjectOrNull<TaskTemplate>() }.orEmpty()
            trySend(list.sortedWith(compareByDescending<TaskTemplate> { it.useCount }.thenBy { it.title.lowercase() }))
        }
        awaitClose { reg.remove() }
    }

    override suspend fun renameTag(familyId: String, from: String, to: String): Result<Int> =
        rewriteTag(familyId, from) { if (it.equals(from, true)) to else it }

    override suspend fun removeTag(familyId: String, tag: String): Result<Int> =
        rewriteTag(familyId, tag) { t -> if (t.equals(tag, true)) null else t }

    /**
     * П.3: обходит задачи и шаблоны с данным тегом (array-contains) и переписывает `tags`
     * через [map] (null = убрать тег). Возвращает число обновлённых документов.
     */
    private suspend fun rewriteTag(familyId: String, tag: String, map: (String) -> String?): Result<Int> = runCatching {
        var updated = 0
        for (c in listOf(col(familyId), templates(familyId))) {
            c.whereArrayContains("tags", tag).get().await().documents.forEach { doc ->
                @Suppress("UNCHECKED_CAST")
                val tags = (doc["tags"] as? List<String>).orEmpty()
                val next = tags.mapNotNull { map(it) }.distinct()
                if (next != tags) {
                    doc.reference.update("tags", next).await()
                    updated++
                }
            }
        }
        updated
    }

    override suspend fun saveTemplate(familyId: String, template: TaskTemplate): Result<TaskTemplate> = runCatching {
        val doc = if (template.id.isBlank()) templates(familyId).document() else templates(familyId).document(template.id)
        val saved = template.copy(id = doc.id, createdAt = if (template.createdAt == 0L) Dates.now() else template.createdAt)
        doc.set(saved).await()
        saved
    }

    override suspend fun deleteTemplate(familyId: String, templateId: String): Result<Unit> = runCatching {
        templates(familyId).document(templateId).delete().await()
    }

    override suspend fun applyTemplate(familyId: String, template: TaskTemplate, task: Task): Result<Task> =
        add(familyId, task).onSuccess {
            runCatching { templates(familyId).document(template.id).update("useCount", FieldValue.increment(1)).await() }
        }

    companion object {
        /**
         * Следующая копия повторяющейся задачи: срок сдвигается от текущего срока (или от сегодня, если срока не было),
         * подзадачи сбрасываются, при «чья очередь» исполнитель меняется на другого участника.
         */
        fun nextOccurrence(task: Task, memberUids: List<String>, today: LocalDate = LocalDate.now()): Task {
            val base = task.dueDate?.let { Dates.epochMillisToLocalDate(it) } ?: today
            var next = TaskRepeats.nextRepeatDate(base, task.repeatRule)
            // Просроченную задачу не «догоняем» по всем пропущенным периодам — ставим следующий от сегодня.
            if (next.isBefore(today)) next = TaskRepeats.nextRepeatDate(today, task.repeatRule)
            val assignee = if (task.rotate && memberUids.size >= 2 && task.assigneeUid.isNotBlank()) {
                memberUids.firstOrNull { it != task.assigneeUid } ?: task.assigneeUid
            } else {
                task.assigneeUid
            }
            return task.copy(
                id = "",
                assigneeUid = assignee,
                dueDate = next.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                // Шаги сбрасываются под НОВЫЙ срок; у циклических сразу ключ новой эпохи.
                subtasks = task.subtasks.map {
                    it.copy(
                        done = false,
                        doneByUid = "",
                        doneAt = null,
                        cycleKey = if (it.hasCycle) TaskRepeats.cycleKeyFor(it.repeatRule, next) else it.cycleKey,
                    )
                },
                done = false,
                doneByUid = "",
                doneAt = null,
                nudgedAt = null,
                nudgedByUid = "",
            )
        }
    }
}
