package app.duo.home.ui.tasks

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoIcons
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DuoSkeleton
import app.duo.home.core.designsystem.DuoSkeletonRows
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.parseHexColor
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
import app.duo.home.data.model.Task
import java.time.LocalDate

/** Раздел «Задачи»: фильтры, теги, группы по срокам, редактор, повторы, «чья очередь», «подпихнуть». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(contentPadding: PaddingValues, viewModel: TasksViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    // Undo (P1-5): «Удалено · Отменить» — снекбар с действием отката.
    LaunchedEffect(s.undoMessage) {
        s.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) s.undoAction?.invoke()
            viewModel.consumeUndo()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.TASKS) {
        if (s.loading) {
            // Скелетон первого рендера (D1): шапка + сегмент + строки задач вместо спиннера.
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DuoSkeleton(Modifier.height(30.dp).width(150.dp))
                DuoSkeleton(Modifier.fillMaxWidth().height(48.dp))
                DuoSkeleton(Modifier.fillMaxWidth().height(32.dp))
                DuoSkeletonRows(4)
            }
            return@DuoScreenContainer
        }
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "header", contentType = "header") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DuoHeadline("Задачи", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                        val open = s.counts[TaskFilter.ALL] ?: 0
                        Text(if (open == 0) "" else "$open открытых", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton(onClick = viewModel::openTemplates) {
                            BadgedBox(badge = { if (s.templates.isNotEmpty()) Badge { Text("${s.templates.size}") } }) {
                                Icon(DuoIcons.FilledBookmarks, contentDescription = "Шаблоны задач")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        TasksMode.entries.forEachIndexed { i, m ->
                            SegmentedButton(
                                selected = s.mode == m,
                                onClick = { viewModel.setMode(m) },
                                shape = SegmentedButtonDefaults.itemShape(index = i, count = TasksMode.entries.size),
                                label = { Text(m.title, maxLines = 1) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    // Чипы «чьи задачи» — и в списке, и в календаре (там фильтруют день).
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TaskFilter.CHIPS.forEach { f ->
                            if (f == TaskFilter.PARTNER && s.partner == null) return@forEach
                            val n = s.counts[f] ?: 0
                            // П.4: единый маркер — линия 3dp в чипе; selected — тинт 12% + обводка 40%.
                            val (top, bottom) = when (f) {
                                TaskFilter.MINE -> parseHexColor(s.me?.avatarColorHex).let { it to it }
                                TaskFilter.PARTNER -> parseHexColor(s.partner?.avatarColorHex).let { it to it }
                                TaskFilter.TOGETHER -> {
                                    val mine = parseHexColor(s.me?.avatarColorHex)
                                    mine to (s.partner?.avatarColorHex?.let { parseHexColor(it) } ?: mine)
                                }
                                else -> MaterialTheme.colorScheme.outlineVariant.let { it to it }
                            }
                            FilterChip(
                                selected = s.filter == f,
                                onClick = { viewModel.setFilter(f) },
                                leadingIcon = {
                                    Box(
                                        Modifier
                                            .width(3.dp)
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(1.5.dp)),
                                    ) {
                                        Column(Modifier.fillMaxSize()) {
                                            Box(Modifier.weight(1f).fillMaxWidth().background(top))
                                            Box(Modifier.weight(1f).fillMaxWidth().background(bottom))
                                        }
                                    }
                                },
                                label = { Text(if (n > 0 && f != TaskFilter.ALL) "${f.title} · $n" else f.title, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = when (f) {
                                        TaskFilter.ALL -> MaterialTheme.colorScheme.secondaryContainer
                                        TaskFilter.TOGETHER -> DuoTheme.style.accent.copy(alpha = 0.12f)
                                        else -> top.copy(alpha = 0.12f)
                                    },
                                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = s.filter == f,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    selectedBorderColor = when (f) {
                                        TaskFilter.ALL -> MaterialTheme.colorScheme.primary
                                        TaskFilter.TOGETHER -> DuoTheme.style.accent.copy(alpha = 0.4f)
                                        else -> top.copy(alpha = 0.4f)
                                    },
                                ),
                            )
                        }
                    }
                    if (s.allTags.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            s.allTags.forEach { tag ->
                                FilterChip(selected = s.tag == tag, onClick = { viewModel.setTag(tag) }, label = { Text("#$tag", maxLines = 1) })
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                if (s.mode == TasksMode.CALENDAR) {
                    item(key = "calendar", contentType = "calendar") {
                        TasksMonthCalendar(s, viewModel)
                    }
                    item(key = "day_h", contentType = "header") {
                        val today = LocalDate.now()
                        val label = when (s.selectedDay) { today -> "Сегодня"; today.plusDays(1) -> "Завтра"; today.minusDays(1) -> "Вчера"; else -> Dates.human(Dates.toIso(s.selectedDay)) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            DuoLabel("$label · ${s.dayTasks.size}", color = DuoTheme.style.accent, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.openEditorOn(s.selectedDay) }) { Text("+ На этот день") }
                        }
                    }
                    if (s.dayTasks.isEmpty()) {
                        item(key = "day_empty", contentType = "empty") {
                            Text("На этот день задач нет. Нажмите «+», чтобы добавить — дата подставится сама.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(s.dayTasks, key = { it.id }, contentType = { "task" }) { task ->
                        TaskRow(
                            task = task,
                            me = s.me,
                            partner = s.partner,
                            onToggle = { viewModel.toggleDone(task) },
                            onClick = { viewModel.openView(task) },
                            onSubtask = { i -> viewModel.toggleSubtask(task, i) },
                        )
                    }
                } else {
                    if (s.sections.isEmpty()) {
                        item(key = "empty", contentType = "empty") {
                            val animal = DuoTheme.style.animalTheme
                            EmptyState(
                                emoji = animal?.emoji ?: "🧺",
                                title = if (s.filter == TaskFilter.DONE) "Пока ничего не сделано" else "Здесь пусто",
                                hint = when (s.filter) {
                                    TaskFilter.DONE -> "Закрытые задачи хранятся здесь две недели."
                                    TaskFilter.OVERDUE -> "Просроченных нет — красота!"
                                    else -> "Нажмите «+», чтобы добавить первую задачу. Можно назначить, задать срок, повтор и «чья очередь»."
                                },
                            )
                        }
                    }

                    s.sections.forEach { section ->
                        item(key = "h_" + section.title, contentType = "header") {
                            DuoLabel(
                                "${section.title} · ${section.tasks.size}",
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                color = if (section.title == "Просрочено") MaterialTheme.colorScheme.error else DuoTheme.style.accent,
                            )
                        }
                        items(section.tasks, key = { it.id }, contentType = { "task" }) { task ->
                            TaskRow(
                                task = task,
                                me = s.me,
                                partner = s.partner,
                                onToggle = { viewModel.toggleDone(task) },
                                onClick = { viewModel.openView(task) },
                                onSubtask = { i -> viewModel.toggleSubtask(task, i) },
                            )
                        }
                    }

                    // «Выполнено» — внизу вкладки, свёрнуто (0.8.4): бывшая вкладка стала секцией.
                    if (s.doneCount > 0) {
                        item(key = "done_toggle", contentType = "header") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.toggleShowDone() }
                                    .padding(top = 10.dp, bottom = 2.dp),
                            ) {
                                DuoLabel(
                                    "✅ Выполнено · ${s.doneCount}",
                                    modifier = Modifier.weight(1f),
                                    color = DuoTheme.style.accent,
                                )
                                Text(
                                    if (s.showDone) "▲ свернуть" else "▼ показать",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (s.showDone) {
                        s.doneSections.forEach { section ->
                            item(key = "dh_" + section.title, contentType = "header") {
                                DuoLabel(
                                    "${section.title} · ${section.tasks.size}",
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                                    color = DuoTheme.style.accent,
                                )
                            }
                            items(section.tasks, key = { "d_" + it.id }, contentType = { "task" }) { task ->
                                TaskRow(
                                    task = task,
                                    me = s.me,
                                    partner = s.partner,
                                    onToggle = { viewModel.toggleDone(task) },
                                    onClick = { viewModel.openView(task) },
                                    onSubtask = { i -> viewModel.toggleSubtask(task, i) },
                                )
                            }
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = { if (s.mode == TasksMode.CALENDAR) viewModel.openEditorOn(s.selectedDay) else viewModel.openEditor(null) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Icon(DuoIcons.FilledAdd, contentDescription = "Новая задача") }

            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    if (s.showTemplates) {
        TaskTemplatesSheet(
            templates = s.templates,
            me = s.me,
            partner = s.partner,
            onDismiss = viewModel::closeTemplates,
            onApply = viewModel::applyTemplate,
            onDelete = viewModel::deleteTemplate,
            onCreateNew = { viewModel.closeTemplates(); viewModel.openEditor(null) },
        )
    }

    s.completingTask?.let { task ->
        AlertDialog(
            onDismissRequest = viewModel::cancelComplete,
            title = { Text("Кто выполнил?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("«${task.title}»", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Назначить задачу на:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.confirmComplete(task, s.me?.uid.orEmpty()) }) { Text("Мне") }
                        s.partner?.let { p ->
                            Button(onClick = { viewModel.confirmComplete(task, p.uid) }) {
                                Text(p.customNicknameByPartner.ifBlank { p.displayName }, maxLines = 1)
                            }
                        }
                        Button(onClick = { viewModel.confirmComplete(task, "") }) { Text("Вместе") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::cancelComplete) { Text("Отмена") } },
        )
    }

    // У12 фаза 2: сначала просмотр, «Редактировать» — в редактор; после сохранения/отмены — в список.
    s.viewing?.let { task ->
        TaskViewSheet(
            task = task,
            me = s.me,
            partner = s.partner,
            onDismiss = { viewModel.openView(null) },
            onEdit = { viewModel.editFromView(task) },
        )
    }

    s.editing?.let { task ->
        TaskEditorSheet(
            task = task,
            me = s.me,
            partner = s.partner,
            fromTemplate = s.editingFromTemplate,
            suggestedTags = s.suggestedTags,
            onDismiss = viewModel::closeEditor,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
            onNudge = viewModel::nudge,
            onSaveAsTemplate = viewModel::saveAsTemplate,
        )
    }
}


/** Сетка месяца: пн–вс, точки = задачи дня (цвет — приоритет/просрочка), тап — список дня ниже. */
@Composable
private fun TasksMonthCalendar(s: TasksUiState, viewModel: TasksViewModel) {
    val today = LocalDate.now()
    val cells = remember(s.month) { TasksViewModel.monthGrid(s.month) }
    val accent = DuoTheme.style.accent
    DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.shiftMonth(-1) }) { Icon(DuoIcons.FilledKeyboardArrowLeft, contentDescription = "Предыдущий месяц") }
            Text(
                monthTitle(s.month),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            if (s.month != today.withDayOfMonth(1) || s.selectedDay != today) {
                TextButton(onClick = viewModel::goToday, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Сегодня") }
            }
            IconButton(onClick = { viewModel.shiftMonth(1) }) { Icon(DuoIcons.FilledKeyboardArrowRight, contentDescription = "Следующий месяц") }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс").forEachIndexed { i, d ->
                Text(d, style = MaterialTheme.typography.labelSmall, color = if (i >= 5) MaterialTheme.colorScheme.error.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val tasks = s.tasksByDay[day].orEmpty()
                            val selected = day == s.selectedDay
                            val isToday = day == today
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        when {
                                            selected -> accent
                                            isToday -> accent.copy(alpha = 0.15f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable { viewModel.selectDay(day) },
                            ) {
                                Text(
                                    "${day.dayOfMonth}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        selected -> Color.White
                                        day.dayOfWeek.value >= 6 -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                                    tasks.take(3).forEach { t ->
                                        val c = when {
                                            selected -> Color.White
                                            t.done -> MaterialTheme.colorScheme.outlineVariant
                                            day.isBefore(today) -> MaterialTheme.colorScheme.error
                                            t.priority >= 3 -> MaterialTheme.colorScheme.error
                                            t.priority == 2 -> Color(0xFFE8A33D)
                                            else -> accent
                                        }
                                        Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(c))
                                    }
                                    if (tasks.size > 3) Text("+", style = MaterialTheme.typography.labelSmall, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 1.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MONTHS = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
private fun monthTitle(month: LocalDate): String = "${MONTHS[month.monthValue - 1]} ${month.year}"

/**
 * П.4: единый маркер цвета пары — линия 3dp слева от карточки задачи.
 * Сплит 50/50: [top] сверху, [bottom] снизу; клип по форме карточки, поверх фона.
 */
private fun Modifier.ownerBar(top: Color, bottom: Color, corner: Dp): Modifier = this.drawWithContent {
    drawContent()
    val path = Path().apply {
        addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner.toPx())))
    }
    clipPath(path) {
        val w = 3.dp.toPx()
        val half = size.height / 2f
        drawRect(top, topLeft = Offset.Zero, size = Size(w, half))
        drawRect(bottom, topLeft = Offset(0f, half), size = Size(w, size.height - half))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskRow(
    task: Task,
    me: Member?,
    partner: Member?,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onSubtask: ((Int) -> Unit)? = null,
) {
    val today = remember { LocalDate.now() }
    val due = task.dueDate?.let { Dates.epochMillisToLocalDate(it) }
    val overdue = !task.done && due != null && due.isBefore(today)
    val assignee = when {
        task.assigneeUid.isBlank() -> null
        task.assigneeUid == me?.uid -> me
        task.assigneeUid == partner?.uid -> partner
        else -> null
    }
    // П.4: маркер-линия цвета пары (done — без маркера, анти-коллизия = один цвет/сплит).
    val markerHexes = if (task.done) {
        null
    } else {
        OwnerMarker.markerHexes(
            OwnerMarker.ownerOf(task.assigneeUid, me?.uid ?: "", partner?.uid),
            me?.avatarColorHex ?: "",
            partner?.avatarColorHex,
        )
    }
    DuoCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .then(
                if (markerHexes != null) {
                    Modifier.ownerBar(
                        top = parseHexColor(markerHexes[0]),
                        bottom = parseHexColor(markerHexes[1]),
                        corner = DuoTheme.style.cardCorner,
                    )
                } else {
                    Modifier
                },
            ),
        onClick = onClick,
        contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
            Checkbox(checked = task.done, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f).padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.priority > 0) {
                        Text(priorityFlag(task.priority), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (task.done) TextDecoration.LineThrough else null,
                        color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (task.notes.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(DuoTheme.style.accent.copy(alpha = 0.45f)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            task.notes,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (task.done) 1 else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 1.dp),
                        )
                    }
                }
                val pills = buildList<Pair<String, Boolean>> {
                    // У закрытой задачи — дата ВЫПОЛНЕНИЯ и кто закрыл (срок её уже не интересует).
                    donePill(task, today, me?.uid, partner?.uid, partner?.let { it.customNicknameByPartner.ifBlank { it.displayName } })
                        ?.let { add(it to false) }
                    if (!task.done) {
                        due?.let { add((if (task.dueTime.isNotBlank()) "${dueLabel(it, today)} ${task.dueTime}" else dueLabel(it, today)) to overdue) }
                    }
                    if (task.isRepeating) add(("↻ " + repeatLabel(task.repeatRule) + if (task.rotate) " · по очереди" else "") to false)
                    if (task.subtasks.isNotEmpty()) add("☑ ${task.subtasksDone}/${task.subtasks.size}" to false)
                    task.tags.forEach { add("#$it" to false) }
                }
                if (pills.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        pills.forEach { (text, alert) -> MetaPill(text, alert) }
                    }
                }
                task.nudgedAt?.takeIf { !task.done && Dates.now() - it < 24 * 60 * 60_000L }?.let {
                    Spacer(Modifier.height(4.dp))
                    Text("👉 подпихнул(а) ${agoShort(it)}", style = MaterialTheme.typography.labelSmall, color = DuoTheme.style.accent)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 10.dp)) {
                if (assignee != null) {
                    DuoAvatar(name = assignee.displayName, avatarBase64 = assignee.avatarBase64Webp, colorHex = assignee.avatarColorHex, size = 28.dp)
                } else {
                    Text("👫", style = MaterialTheme.typography.titleMedium)
                }
                if (task.isRepeating) {
                    Spacer(Modifier.height(4.dp))
                    Icon(DuoIcons.FilledRepeat, contentDescription = "Повторяется", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (!task.done && task.subtasks.isNotEmpty() && onSubtask != null) {
            Column(Modifier.padding(start = 44.dp, bottom = 4.dp)) {
                task.subtasks.forEachIndexed { i, st ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = st.done, onCheckedChange = { onSubtask(i) }, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            st.title + if (st.hasCycle) " ↻" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            textDecoration = if (st.done) TextDecoration.LineThrough else null,
                            color = if (st.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Маленькая «таблетка» метаданных задачи (срок, повтор, подзадачи, тег). */
@Composable
private fun MetaPill(text: String, alert: Boolean) {
    val bg = if (alert) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = if (alert) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

fun priorityFlag(p: Int): String = when (p) { 3 -> "🔴"; 2 -> "🟠"; 1 -> "🔵"; else -> "" }
fun priorityTitle(p: Int): String = when (p) { 3 -> "Высокий"; 2 -> "Средний"; 1 -> "Низкий"; else -> "Нет" }
fun repeatLabel(rule: String): String = app.duo.home.data.model.TaskRepeats.label(rule)

fun dueLabel(due: LocalDate, today: LocalDate): String = when (due) {
    today -> "сегодня"
    today.plusDays(1) -> "завтра"
    today.minusDays(1) -> "вчера"
    else -> {
        val f = java.time.format.DateTimeFormatter.ofPattern(if (due.year == today.year) "d MMM" else "d MMM yyyy", java.util.Locale("ru", "RU"))
        due.format(f).replace(".", "")
    }
}

/**
 * Чип для закрытой задачи: «✓ вчера · Нюта» — когда ВЫПОЛНЕНИЛИ и кто (дата из `doneAt`, не из срока).
 * null — не закрыта или данных нет. Существующая группировка «Выполнено» (Сегодня/Вчера/Ранее)
 * покрыта тестом `done sections split today, yesterday and earlier`.
 */
fun donePill(task: Task, today: LocalDate, myUid: String?, partnerUid: String?, partnerName: String?): String? {
    if (!task.done) return null
    val who = when {
        task.doneByUid.isBlank() -> null
        task.doneByUid == myUid -> "я"
        partnerUid != null && task.doneByUid == partnerUid -> partnerName?.takeIf { it.isNotBlank() } ?: "партнёр"
        else -> null
    }
    val day = task.doneAt?.let { Dates.epochMillisToLocalDate(it) }
    return when {
        day != null -> buildString {
            append("✓ ").append(dueLabel(day, today))
            who?.let { append(" · ").append(it) }
        }
        who != null -> "✓ $who"
        else -> null
    }
}

private fun agoShort(at: Long): String {
    val min = (Dates.now() - at) / 60_000L
    return when {
        min < 1 -> "только что"
        min < 60 -> "$min мин назад"
        else -> "${min / 60} ч назад"
    }
}
