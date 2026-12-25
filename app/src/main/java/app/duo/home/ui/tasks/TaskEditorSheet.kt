package app.duo.home.ui.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import app.duo.home.core.theme.DuoTheme
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.model.Subtask
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskRepeats
import app.duo.home.data.model.TaskTags
import app.duo.home.data.model.TaskTemplate
import app.duo.home.ui.home.DuoDatePickerDialog
import app.duo.home.core.designsystem.DuoSwitch
import java.time.LocalDate
import java.time.ZoneId

/**
 * У12 фаза 2: снимок черновика редактора задачи — по нему редактор определяет несохранённые правки.
 * Подзадачи участвуют целиком (название, выполненность, исполнитель, цикл), а не только title:done.
 */
fun taskDraftSnapshot(
    title: String,
    notes: String,
    assigneeUid: String,
    dueIso: String?,
    dueTime: String,
    priority: Int,
    repeatRule: String,
    rotate: Boolean,
    tags: String,
    subtasks: List<Subtask>,
    newSubtask: String,
): String = listOf(
    title, notes, assigneeUid, dueIso ?: "", dueTime, priority.toString(), repeatRule, rotate.toString(), tags,
    subtasks.joinToString("|") { "${it.title}:${it.done}:${it.assigneeUid}:${it.repeatRule}" },
    newSubtask,
).joinToString("\u0001")

@Composable
private fun TaskViewField(label: String, value: String) {
    DuoLabel(label)
    Spacer(Modifier.height(4.dp))
    Text(value, style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(12.dp))
}

/** Просмотр задачи (У12 фаза 2): только чтение; кнопка «Редактировать» — в редактор. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskViewSheet(task: Task, me: Member?, partner: Member?, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { LocalDate.now() }
    val ownerLabel = when {
        task.assigneeUid.isBlank() -> "Вместе"
        task.assigneeUid == me?.uid -> "Я"
        partner != null && task.assigneeUid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
        else -> "Вместе"
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(task.title.ifBlank { "Задача" }, style = MaterialTheme.typography.titleLarge)
                    val subtitle = listOfNotNull(
                        ownerLabel,
                        priorityTitle(task.priority).takeIf { it != "Нет" },
                        "Выполнено".takeIf { task.done },
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            if (task.done && (task.doneByUid.isNotBlank() || task.doneAt != null)) {
                val who = when {
                    task.doneByUid == me?.uid -> "я"
                    partner != null && task.doneByUid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
                    else -> null
                }
                val whenText = task.doneAt?.let { Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(it))) }
                val doneLabel = listOfNotNull(who, whenText).joinToString(" · ")
                if (doneLabel.isNotBlank()) TaskViewField("Выполнено", doneLabel)
            }
            task.dueDate?.let { ms ->
                val due = Dates.epochMillisToLocalDate(ms)
                val label = dueLabel(due, today) + if (task.dueTime.isNotBlank()) " · в ${task.dueTime}" else ""
                TaskViewField("Срок", label)
            }
            if (task.isRepeating) {
                TaskViewField("Повтор", TaskRepeats.label(task.repeatRule))
                if (task.rotate) {
                    Text(
                        "Чья очередь: после выполнения следующий повтор — другому",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (task.tags.isNotEmpty()) TaskViewField("Теги", task.tags.joinToString(" ") { "#$it" })
            if (task.notes.isNotBlank()) {
                DuoLabel("Заметка")
                Spacer(Modifier.height(4.dp))
                SelectionContainer { Text(task.notes, style = MaterialTheme.typography.bodyLarge) }
                Spacer(Modifier.height(12.dp))
            }
            if (task.subtasks.isNotEmpty()) {
                DuoLabel("Подзадачи · ${task.subtasksDone}/${task.subtasks.size}")
                Spacer(Modifier.height(6.dp))
                task.subtasks.forEach { st ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(if (st.done) "✓ " else "○ ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            st.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (st.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    val meta = listOfNotNull(
                        when {
                            st.assigneeUid.isBlank() -> "вместе"
                            st.assigneeUid == me?.uid -> "Я"
                            partner != null && st.assigneeUid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
                            else -> null
                        },
                        TaskRepeats.label(st.repeatRule).takeIf { st.hasCycle },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 22.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Редактор задачи (создание и правка) в нижнем листе. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorSheet(
    task: Task,
    me: Member?,
    partner: Member?,
    onDismiss: () -> Unit,
    onSave: (Task) -> Unit,
    onDelete: (Task) -> Unit,
    onNudge: (Task) -> Unit,
    fromTemplate: TaskTemplate? = null,
    suggestedTags: List<String> = TaskTags.BASE,
    onSaveAsTemplate: ((Task) -> Unit)? = null,
) {
    val isNew = task.id.isBlank()
    // Запрет свайпа «вниз» и закрытия по тапу вне листа (замечание 22.12):
    // редактор не должен закрываться случайно и терять черновик.
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden },
    )
    val tasksVm: TasksViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    var voiceError by remember { mutableStateOf<String?>(null) }

    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var notes by rememberSaveable(task.id) { mutableStateOf(task.notes) }
    var assignee by rememberSaveable(task.id) { mutableStateOf(task.assigneeUid) }
    var dueIso by rememberSaveable(task.id) { mutableStateOf(task.dueDate?.let { Dates.toIso(Dates.epochMillisToLocalDate(it)) }) }
    var dueTime by rememberSaveable(task.id) { mutableStateOf(task.dueTime) }
    var priority by rememberSaveable(task.id) { mutableStateOf(task.priority) }
    var repeat by rememberSaveable(task.id) { mutableStateOf(task.repeatRule) }
    var rotate by rememberSaveable(task.id) { mutableStateOf(task.rotate) }
    var tags by rememberSaveable(task.id) { mutableStateOf(task.tags.joinToString(" ")) }
    var subtasks by remember(task.id) { mutableStateOf(task.subtasks) }
    var newSubtask by rememberSaveable(task.id) { mutableStateOf("") }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Маска дней недели для days: (бит d = 1 shl d, 1 = пн … 7 = вс).
    var daysMask by rememberSaveable(task.id) {
        mutableStateOf(
            if (task.repeatRule.startsWith("days:")) {
                TaskRepeats.parseDays(task.repeatRule).fold(0) { acc, d -> acc or (1 shl d) }
            } else {
                (1 shl 1) or (1 shl 3) // пн + ср по умолчанию
            },
        )
    }

    val today = remember { LocalDate.now() }
    // «Свой…» — производный режим от самого правила: пока repeat = every:/days:, блок настройки открыт.
    val customRepeat = repeat.startsWith("every:") || repeat.startsWith("days:")
    val curEvery: Pair<Int, String> = if (repeat.startsWith("every:")) TaskRepeats.parseEvery(repeat) else 3 to "d"
    fun daysRule(mask: Int): String? {
        val days = (1..7).filter { mask and (1 shl it) != 0 }
        return if (days.isEmpty()) null else days.joinToString(",", prefix = "days:")
    }

    // Черновик: сверяем состояние до закрытия, чтобы не потерять правки (замечание 22.12).
    fun draftSnapshot(): String = taskDraftSnapshot(title, notes, assignee, dueIso, dueTime, priority, repeat, rotate, tags, subtasks, newSubtask)

    val initialSnapshot = remember(task.id) { draftSnapshot() }
    val dirty = draftSnapshot() != initialSnapshot
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }

    /** Закрытие: при несохранённом черновике — подтверждение, иначе — закрытие. */
    fun requestClose() {
        if (dirty) confirmDiscard = true else onDismiss()
    }

    fun build(): Task = task.copy(
        title = title.trim(),
        notes = notes.trim(),
        assigneeUid = assignee,
        dueDate = Dates.fromIso(dueIso)?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
        dueTime = if (dueIso == null) "" else dueTime,
        priority = priority,
        repeatRule = repeat,
        rotate = rotate && repeat != "none" && partner != null,
        tags = tags.split(" ", ",", "#").map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct(),
        subtasks = subtasks.filter { it.title.isNotBlank() },
    )

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Закрыть без сохранения?") },
            text = { Text("Черновик не сохранится — введённые правки пропадут.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDismiss() }) { Text("Закрыть") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Продолжить") }
            },
        )
    }

    ModalBottomSheet(onDismissRequest = { requestClose() }, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                // У12 фаза 2: стабильная высота, как в У11/фазе 1 — иначе плашка «сворачивается» при вводе.
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (isNew) "Новая задача" else "Задача", style = MaterialTheme.typography.titleLarge)
                    if (fromTemplate != null) {
                        Text("Из шаблона «${fromTemplate.title}» — выберите срок и исполнителя", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!isNew) {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error) }
                }
            }
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(140) },
                label = { Text("Что нужно сделать?") },
                placeholder = { Text("Купить корм коту") },
                singleLine = true,
                trailingIcon = {
                    app.duo.home.core.voice.VoiceMicIcon(
                        onText = { raw ->
                            title = raw.take(140)
                            tasksVm.polishVoice(raw) { polished, due ->
                                title = polished.take(140)
                                if (due != null) dueIso = due
                            }
                        },
                        onError = { voiceError = it },
                    )
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            if (voiceError != null) {
                Text(voiceError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(500) },
                label = { Text("Заметка (необязательно)") },
                minLines = 1,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            // --- Кто делает ---
            Spacer(Modifier.height(14.dp))
            DuoLabel("Кто делает")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = assignee == me?.uid, onClick = { assignee = me?.uid.orEmpty() }, label = { Text("Я") })
                if (partner != null) {
                    FilterChip(selected = assignee == partner.uid, onClick = { assignee = partner.uid }, label = { Text(partner.customNicknameByPartner.ifBlank { partner.displayName }, maxLines = 1) })
                }
                FilterChip(selected = assignee.isBlank(), onClick = { assignee = "" }, label = { Text("Вместе") })
            }

            // --- Срок ---
            Spacer(Modifier.height(14.dp))
            DuoLabel("Срок")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(selected = dueIso == null, onClick = { dueIso = null }, label = { Text("Без срока") })
                FilterChip(selected = dueIso == Dates.toIso(today), onClick = { dueIso = Dates.toIso(today) }, label = { Text("Сегодня") })
                FilterChip(selected = dueIso == Dates.toIso(today.plusDays(1)), onClick = { dueIso = Dates.toIso(today.plusDays(1)) }, label = { Text("Завтра") })
                val custom = dueIso != null && dueIso != Dates.toIso(today) && dueIso != Dates.toIso(today.plusDays(1))
                FilterChip(selected = custom, onClick = { showDate = true }, label = { Text(if (custom) dueLabel(Dates.fromIso(dueIso)!!, today) else "Выбрать…", maxLines = 1) })
            }
            if (dueIso != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { showTime = true }) { Text(if (dueTime.isBlank()) "Добавить время" else "В $dueTime", maxLines = 1) }
                    if (dueTime.isNotBlank()) {
                        IconButton(onClick = { dueTime = "" }) { Icon(Icons.Filled.Close, contentDescription = "Убрать время") }
                    }
                }
            }

            // --- Приоритет ---
            Spacer(Modifier.height(14.dp))
            DuoLabel("Приоритет")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                (0..3).forEach { p ->
                    FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(listOfNotNull(priorityFlag(p).takeIf { it.isNotBlank() }, priorityTitle(p)).joinToString(" ")) })
                }
            }

            // --- Повтор и очередь ---
            Spacer(Modifier.height(14.dp))
            DuoLabel("Повтор")
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("none" to "Нет", "daily" to "Каждый день", "weekly" to "Каждую неделю", "monthly" to "Каждый месяц").forEach { (rule, label) ->
                    FilterChip(
                        selected = repeat == rule,
                        onClick = { repeat = rule },
                        label = { Text(label, maxLines = 1) },
                    )
                }
                FilterChip(
                    selected = customRepeat,
                    onClick = { if (!customRepeat) repeat = "every:${curEvery.first}d" },
                    label = { Text("Свой…", maxLines = 1) },
                )
            }
            if (customRepeat) {
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    Text("Каждые", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { repeat = "every:${(curEvery.first - 1).coerceAtLeast(1)}${curEvery.second}" }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("−") }
                    Text("${curEvery.first}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { repeat = "every:${(curEvery.first + 1).coerceAtMost(90)}${curEvery.second}" }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+") }
                    listOf("d" to "дн.", "w" to "нед.", "m" to "мес.").forEach { (u, l) ->
                        FilterChip(
                            selected = repeat.startsWith("every:") && curEvery.second == u,
                            onClick = { repeat = "every:${curEvery.first}$u" },
                            label = { Text(l, maxLines = 1) },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    val onDays = repeat.startsWith("days:")
                    FilterChip(
                        selected = onDays,
                        onClick = {
                            if (onDays) repeat = "every:${curEvery.first}d"
                            else daysRule(daysMask)?.let { repeat = it }
                        },
                        label = { Text("По дням недели", maxLines = 1) },
                    )
                    if (onDays) {
                        listOf(1 to "Пн", 2 to "Вт", 3 to "Ср", 4 to "Чт", 5 to "Пт", 6 to "Сб", 7 to "Вс").forEach { (d, l) ->
                            val bit = 1 shl d
                            FilterChip(
                                selected = daysMask and bit != 0,
                                onClick = {
                                    val next = daysMask xor bit
                                    daysMask = next
                                    daysRule(next)?.let { r -> repeat = r }
                                },
                                label = { Text(l, maxLines = 1) },
                            )
                        }
                    }
                }
            }
            if (repeat != "none" && partner != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Чья очередь", style = MaterialTheme.typography.bodyLarge)
                        Text("После выполнения следующий повтор достаётся другому", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DuoSwitch(checked = rotate, onCheckedChange = { rotate = it; if (it && assignee.isBlank()) assignee = me?.uid.orEmpty() })
                }
            }

            // --- Теги ---
            Spacer(Modifier.height(14.dp))
            // Текущий недописанный тег — всё после последнего разделителя; по нему подбираем подсказки.
            val typing = tags.takeLastWhile { it != ' ' && it != ',' && it != '#' }.trim().lowercase()
            val committedTags = remember(tags) {
                tags.dropLast(typing.length).split(" ", ",", "#").map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
            }
            val allTags = remember(tags) { (committedTags + listOfNotNull(typing.takeIf { it.isNotBlank() })).toSet() }
            fun completeTag(t: String) {
                tags = (committedTags + t).joinToString(" ") + " "
            }
            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it.take(120) },
                label = { Text("Теги") },
                placeholder = { Text("дом кот покупки") },
                supportingText = {
                    Text(
                        if (typing.isNotBlank()) "Подсказки по «$typing» — нажмите, чтобы дописать"
                        else "Через пробел; # не нужен. Начните писать — подскажем похожие",
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (typing.isNotBlank()) completeTag(typing) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            var showAllTags by rememberSaveable { mutableStateOf(false) }
            val matches: List<String> = remember(typing, suggestedTags, allTags) {
                if (typing.isBlank()) emptyList()
                else {
                    val starts = suggestedTags.filter { it.startsWith(typing) && it != typing }
                    val contains = suggestedTags.filter { typing.length >= 2 && !it.startsWith(typing) && it.contains(typing) }
                    (starts + contains).filter { it !in committedTags }.take(12)
                }
            }
            if (typing.isNotBlank()) {
                if (matches.isEmpty()) {
                    Text(
                        "Новый тег «$typing» — пробел или «Готово» добавит его",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        matches.forEach { t ->
                            FilterChip(
                                selected = false,
                                onClick = { completeTag(t) },
                                label = {
                                    val i = t.indexOf(typing)
                                    if (i >= 0) {
                                        Text(
                                            buildAnnotatedString {
                                                append("#")
                                                append(t.substring(0, i))
                                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = DuoTheme.style.accent)) { append(t.substring(i, i + typing.length)) }
                                                append(t.substring(i + typing.length))
                                            },
                                        )
                                    } else {
                                        Text("#$t")
                                    }
                                },
                            )
                        }
                    }
                }
            } else {
                // Последние 5 использованных тегов; остальные — за иконкой-книжкой (замечание 22.12).
                val recent = suggestedTags.take(5)
                val visibleTags = (recent + committedTags).distinct()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    visibleTags.forEach { t ->
                        val on = t in allTags
                        FilterChip(
                            selected = on,
                            onClick = {
                                tags = if (on) (allTags - t).joinToString(" ") else (allTags + t).joinToString(" ") + " "
                            },
                            label = { Text("#$t") },
                        )
                    }
                }
                if (suggestedTags.size > 5) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Показаны последние ${recent.size} из ${suggestedTags.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(onClick = { showAllTags = true }) {
                            Icon(Icons.Filled.MenuBook, contentDescription = "Все теги")
                        }
                    }
                }
            }

            // --- Все теги: полный список за иконкой-книжкой (замечание 22.12). ---
            if (showAllTags) {
                AlertDialog(
                    onDismissRequest = { showAllTags = false },
                    title = { Text("Все теги") },
                    text = {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            suggestedTags.forEach { t ->
                                val on = t in allTags
                                FilterChip(
                                    selected = on,
                                    onClick = {
                                        tags = if (on) (allTags - t).joinToString(" ") else (allTags + t).joinToString(" ") + " "
                                    },
                                    label = { Text("#$t") },
                                )
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { showAllTags = false }) { Text("Готово") }
                    },
                )
            }

            // --- Подзадачи ---
            Spacer(Modifier.height(10.dp))
            DuoLabel("Подзадачи" + if (subtasks.isNotEmpty()) " · ${subtasks.count { it.done }}/${subtasks.size}" else "")
            subtasks.forEachIndexed { i, st ->
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = st.done,
                            onCheckedChange = { c ->
                                subtasks = subtasks.mapIndexed { j, x -> if (j == i) x.copy(done = c) else x }
                                // Последний шаг в расширенном экране закрывает задачу тем же потоком,
                                // что и в списке: «Кто выполнил?» (если включён тумблер) и запуск цикла
                                // (замечание 23.12 — раньше цикл не стартовал).
                                if (c && !isNew && !task.done && subtasks.isNotEmpty() && subtasks.all { it.done }) {
                                    tasksVm.completeFromEditor(build())
                                }
                            },
                        )
                        Text(st.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2)
                        IconButton(onClick = { subtasks = subtasks.filterIndexed { j, _ -> j != i } }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Убрать", modifier = Modifier.size(16.dp))
                        }
                    }
                    // Кто делает шаг и его цикл — независимо от родительской задачи.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 44.dp).horizontalScroll(rememberScrollState()),
                    ) {
                        val assigneeLabel = when {
                            st.assigneeUid.isBlank() -> "вместе"
                            st.assigneeUid == me?.uid -> "Я"
                            partner != null && st.assigneeUid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
                            else -> "вместе"
                        }
                        FilterChip(
                            selected = false,
                            onClick = {
                                val next = when {
                                    st.assigneeUid.isBlank() -> me?.uid.orEmpty()
                                    st.assigneeUid == me?.uid && partner != null -> partner.uid
                                    else -> ""
                                }
                                subtasks = subtasks.mapIndexed { j, x -> if (j == i) x.copy(assigneeUid = next) else x }
                            },
                            label = { Text("👤 $assigneeLabel", maxLines = 1) },
                        )
                        val cycleLabel = if (st.repeatRule == "none" || st.repeatRule.isBlank()) "цикла нет" else TaskRepeats.label(st.repeatRule)
                        FilterChip(
                            selected = st.hasCycle,
                            onClick = {
                                val next = when (st.repeatRule) {
                                    "none", "" -> "daily"
                                    "daily" -> "weekly"
                                    "weekly" -> "monthly"
                                    else -> "none"
                                }
                                subtasks = subtasks.mapIndexed { j, x ->
                                    if (j == i) x.copy(repeatRule = next, cycleKey = if (next == "none") "" else x.cycleKey) else x
                                }
                            },
                            label = { Text("↻ $cycleLabel", maxLines = 1) },
                        )
                        if (st.done && st.doneByUid.isNotBlank()) {
                            val who = when {
                                st.doneByUid == me?.uid -> "я"
                                partner != null && st.doneByUid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
                                else -> null
                            }
                            val day = st.doneAt?.let { Dates.epochMillisToLocalDate(it) }
                            val whenText = day?.let { dueLabel(it, today) }
                            val meta = listOfNotNull(whenText, who).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text("✓ $meta", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newSubtask,
                    onValueChange = { newSubtask = it.take(80) },
                    label = { Text("Новый шаг") },
                    placeholder = { Text("Добавить шаг…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (newSubtask.isNotBlank()) { subtasks = subtasks + Subtask(newSubtask.trim()); newSubtask = "" }
                    }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = { if (newSubtask.isNotBlank()) { subtasks = subtasks + Subtask(newSubtask.trim()); newSubtask = "" } }) {
                    Icon(Icons.Filled.Add, contentDescription = "Добавить подзадачу")
                }
            }

            // --- Действия ---
            Spacer(Modifier.height(16.dp))
            if (!isNew && partner != null && task.assigneeUid == partner.uid && !task.done) {
                OutlinedButton(onClick = { onNudge(task) }, modifier = Modifier.fillMaxWidth()) {
                    Text("👉 Подпихнуть ${partner.customNicknameByPartner.ifBlank { partner.displayName }}", maxLines = 1)
                }
                Spacer(Modifier.height(8.dp))
            }
            if (onSaveAsTemplate != null) {
                TextButton(onClick = { onSaveAsTemplate(build()) }, enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Сохранить как шаблон")
                }
            }
            OutlinedButton(onClick = { requestClose() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            Spacer(Modifier.height(8.dp))
            DuoPrimaryButton(
                text = if (isNew) "Добавить задачу" else "Сохранить",
                onClick = { onSave(build()) },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showDate) {
        DuoDatePickerDialog(initial = Dates.fromIso(dueIso), onDismiss = { showDate = false }) { picked ->
            picked?.let { dueIso = Dates.toIso(it) }
            showDate = false
        }
    }
    if (showTime) {
        val parts = dueTime.split(":").mapNotNull { it.toIntOrNull() }
        val tp = rememberTimePickerState(initialHour = parts.getOrElse(0) { 18 }, initialMinute = parts.getOrElse(1) { 0 }, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("Время") },
            text = { TimePicker(state = tp) },
            confirmButton = { TextButton(onClick = { dueTime = "%02d:%02d".format(tp.hour, tp.minute); showTime = false }) { Text("Готово") } },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Отмена") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить задачу?") },
            text = { Text("«${task.title}» исчезнет у обоих.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(task) }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}
