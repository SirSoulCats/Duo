package app.duo.home.ui.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.Switch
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
import app.duo.home.data.dev.DevFakePartner
import app.duo.home.data.model.Task
import app.duo.home.data.model.TaskTags
import app.duo.home.data.model.TaskTemplate
import app.duo.home.ui.home.DuoDatePickerDialog
import java.time.LocalDate
import java.time.ZoneId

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
    onNudgeAsPartner: ((Task) -> Unit)? = null,
    onSaveAsTemplate: ((Task) -> Unit)? = null,
) {
    val isNew = task.id.isBlank()
    val fakePartner = partner != null && DevFakePartner.isFake(partner.uid)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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

    val today = remember { LocalDate.now() }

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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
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
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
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
                    FilterChip(selected = repeat == rule, onClick = { repeat = rule }, label = { Text(label, maxLines = 1) })
                }
            }
            if (repeat != "none" && partner != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Чья очередь", style = MaterialTheme.typography.bodyLarge)
                        Text("После выполнения следующий повтор достаётся другому", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = rotate, onCheckedChange = { rotate = it; if (it && assignee.isBlank()) assignee = me?.uid.orEmpty() })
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
                val visibleTags = if (showAllTags) suggestedTags else suggestedTags.take(14)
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
                    if (suggestedTags.size > 14) {
                        TextButton(onClick = { showAllTags = !showAllTags }) { Text(if (showAllTags) "Свернуть" else "Ещё ${suggestedTags.size - 14}…") }
                    }
                }
            }

            // --- Подзадачи ---
            Spacer(Modifier.height(10.dp))
            DuoLabel("Подзадачи" + if (subtasks.isNotEmpty()) " · ${subtasks.count { it.done }}/${subtasks.size}" else "")
            subtasks.forEachIndexed { i, st ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(checked = st.done, onCheckedChange = { c -> subtasks = subtasks.mapIndexed { j, x -> if (j == i) x.copy(done = c) else x } })
                    Text(st.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { subtasks = subtasks.filterIndexed { j, _ -> j != i } }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Убрать", modifier = Modifier.size(16.dp))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newSubtask,
                    onValueChange = { newSubtask = it.take(80) },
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
            if (!isNew && fakePartner && onNudgeAsPartner != null && task.assigneeUid == me?.uid && !task.done) {
                OutlinedButton(onClick = { onNudgeAsPartner(task) }, modifier = Modifier.fillMaxWidth()) {
                    Text("🧪 Пусть ${partner!!.displayName} подпихнёт меня", maxLines = 1)
                }
                Text(
                    "Тест уведомления на одном телефоне: придёт так же, как от настоящего партнёра.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }
            if (onSaveAsTemplate != null) {
                TextButton(onClick = { onSaveAsTemplate(build()) }, enabled = title.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Сохранить как шаблон")
                }
            }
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
