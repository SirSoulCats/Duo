package app.duo.home.ui.house

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.util.Dates
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.Member
import app.duo.home.data.model.WikiArticle
import app.duo.home.ui.home.DuoDatePickerDialog
import kotlinx.coroutines.launch
import app.duo.home.core.designsystem.DuoSwitch
import java.time.LocalDate

// ---------------------------------------------------------------- Вики

/** Просмотр статьи: текст можно выделять и копировать целиком (пароли, номера). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiArticleSheet(article: WikiArticle, me: Member?, partner: Member?, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val author = when (article.updatedByUid) { me?.uid -> me; partner?.uid -> partner; else -> null }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text((if (article.secret) "🔒 " else "") + article.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${WikiCategories.emoji(article.category)} ${article.category.ifBlank { WikiCategories.OTHER }}" +
                            " · " + ownerLabel(article.ownerUid, me, partner) +
                            if (article.secret) " · зашифровано" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { clipboard.setText(AnnotatedString(article.content)) }, enabled = article.content.isNotBlank()) { Icon(Icons.Filled.ContentCopy, contentDescription = "Скопировать") }
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            SelectionContainer {
                Text(article.content.ifBlank { "Пока пусто — нажмите карандаш, чтобы заполнить." }, style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(16.dp))
            if (article.updatedAt > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (author != null) {
                        DuoAvatar(name = author.displayName, avatarBase64 = author.avatarBase64Webp, colorHex = author.avatarColorHex, size = 20.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        "Обновлено ${Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(article.updatedAt)))}" + (author?.let { " · ${it.customNicknameByPartner.ifBlank { it.displayName }}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Подпись «кому относится» статьи (замечание 23.12). */
private fun ownerLabel(ownerUid: String, me: Member?, partner: Member?): String = when {
    ownerUid.isBlank() -> "общая"
    ownerUid == me?.uid -> "моя"
    ownerUid == partner?.uid -> "партнёра"
    else -> "личная"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WikiEditorSheet(
    initial: WikiArticle,
    me: Member?,
    partner: Member?,
    onDismiss: () -> Unit,
    onSave: (WikiArticle) -> Unit,
    onDelete: (WikiArticle) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable(initial.id) { mutableStateOf(initial.title) }
    var category by rememberSaveable(initial.id) { mutableStateOf(initial.category.ifBlank { WikiCategories.OTHER }) }
    var content by rememberSaveable(initial.id) { mutableStateOf(initial.content) }
    var secret by rememberSaveable(initial.id) { mutableStateOf(initial.secret) }
    var ownerUid by rememberSaveable(initial.id) { mutableStateOf(initial.ownerUid) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (initial.id.isBlank()) "Новая статья" else "Статья", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (initial.id.isNotBlank()) IconButton(onClick = { onDelete(initial) }) { Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(80) }, label = { Text("Название") },
                placeholder = { Text("Размеры одежды, Wi-Fi дома, Где лежит…") },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            DuoLabel("Раздел")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                // «Дом»/«Питомцы» убраны из вики (замечание 23.12); у уже открытых статей
                // тех разделов их категория сохраняется, но новую выбрать нельзя.
                WikiCategories.all
                    .filterNot { (it == WikiCategories.HOME || it == WikiCategories.PETS) && it != category }
                    .forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text("${WikiCategories.emoji(c)} $c") }) }
            }
            Spacer(Modifier.height(10.dp))
            DuoLabel("Кому относится")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                buildList {
                    add("" to "Общая")
                    me?.uid?.let { add(it to "Моя") }
                    partner?.uid?.let { add(it to "Партнёра") }
                }.forEach { (uid, label) ->
                    FilterChip(selected = ownerUid == uid, onClick = { ownerUid = uid }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = content, onValueChange = { content = it.take(8000) }, label = { Text("Текст") },
                placeholder = { Text("Обувь 42 / 38, куртка L / S…\nМожно списком — по строке на пункт.") },
                minLines = 5, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { secret = !secret }) {
                Column(Modifier.weight(1f)) {
                    Text("🔒 Секретная статья", style = MaterialTheme.typography.bodyLarge)
                    Text("Пароли, PIN-коды, коды домофона: текст хранится в облаке зашифрованным (AES-256-GCM), прочитать его можно только с ваших двух телефонов.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DuoSwitch(checked = secret, onCheckedChange = { secret = it })
            }
            Spacer(Modifier.height(14.dp))
            DuoPrimaryButton(
                text = "Сохранить", enabled = title.isNotBlank(),
                onClick = { onSave(initial.copy(title = title, category = category, content = content, secret = secret, ownerUid = ownerUid)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// У12 фаза 4: карточки просмотра дома. Тап по строке открывает просмотр (только чтение),
// кнопка «Редактировать» — существующий редактор; после «Сохранить»/«Отменить» — обратно в список.

// ---------------------------------------------------------------------------------------------

/** У12 фаза 4: есть ли несохранённые правки дела по дому (редактор собрал [edited] так же, как для сохранения). */
fun maintenanceDirty(initial: MaintenanceItem, edited: MaintenanceItem): Boolean =
    edited.title != initial.title ||
        edited.intervalDays != initial.intervalDays ||
        edited.lastDoneAt != initial.lastDoneAt ||
        edited.nextDueAt != initial.nextDueAt ||
        edited.note != initial.note

/** У12 фаза 4: есть ли несохранённые правки важной даты. */
fun dateDirty(initial: ImportantDate, edited: ImportantDate): Boolean =
    edited.title != initial.title ||
        edited.date != initial.date ||
        edited.kind != initial.kind ||
        edited.repeatYearly != initial.repeatYearly ||
        edited.remindDaysBefore != initial.remindDaysBefore ||
        edited.note != initial.note

@Composable
private fun HouseViewField(label: String, value: String) {
    DuoLabel(label)
    Spacer(Modifier.height(4.dp))
    Text(value, style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(12.dp))
}

/** Просмотр дела по дому (У12 фаза 4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenanceViewSheet(item: MaintenanceItem, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title.ifBlank { "Дело по дому" }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            HouseViewField("Как часто", HouseViewModel.intervalLabel(item.intervalDays))
            HouseViewField(
                "Последний раз",
                if (item.lastDoneAt > 0) Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(item.lastDoneAt))) else "Не отмечено",
            )
            item.nextDueOn?.let { HouseViewField("Следующий раз", Dates.human(Dates.toIso(it))) }
            if (item.note.isNotBlank()) HouseViewField("Заметка", item.note)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Просмотр важной даты (У12 фаза 4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateViewSheet(d: ImportantDate, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val kind = DateKind.of(d.kind)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${kind.emoji} ${d.title.ifBlank { "Дата" }}", style = MaterialTheme.typography.titleLarge)
                    Text(kind.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            if (d.date.isNotBlank()) HouseViewField("Дата", Dates.human(d.date))
            HouseViewField("Повтор", if (d.repeatYearly) "Каждый год" else "Один раз")
            HouseViewField(
                "Напомнить",
                when (d.remindDaysBefore) {
                    0 -> "в день"
                    1 -> "за день"
                    3 -> "за 3 дня"
                    7 -> "за неделю"
                    14 -> "за 2 недели"
                    30 -> "за месяц"
                    else -> "за ${d.remindDaysBefore} дн."
                },
            )
            if (d.note.isNotBlank()) HouseViewField("Заметка", d.note)
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------------------------------------------------------------- ТО дома

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenanceEditorSheet(initial: MaintenanceItem, onDismiss: () -> Unit, onSave: (MaintenanceItem) -> Unit, onDelete: (MaintenanceItem) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isNew = initial.id.isBlank()
    var title by rememberSaveable(initial.id) { mutableStateOf(initial.title) }
    var interval by rememberSaveable(initial.id) { mutableStateOf(initial.intervalDays.toString()) }
    var note by rememberSaveable(initial.id) { mutableStateOf(initial.note) }
    var lastIso by rememberSaveable(initial.id) { mutableStateOf(initial.lastDoneAt.takeIf { it > 0 }?.let { Dates.toIso(Dates.epochMillisToLocalDate(it)) }) }
    var showDate by remember { mutableStateOf(false) }
    val quick = listOf(7 to "неделя", 14 to "2 недели", 30 to "месяц", 60 to "2 месяца", 90 to "3 месяца", 180 to "полгода", 365 to "год")
    val days = interval.toIntOrNull()?.coerceAtLeast(1) ?: 30

    // У12 фаза 4: несохранённые правки — подтверждение перед закрытием (кнопка, свайп или назад).
    val editedItem = run {
        val last = Dates.fromIso(lastIso)?.let { app.duo.home.ui.kitchen.KitchenViewModel.dayMillis(it) } ?: 0L
        val changedSchedule = last != initial.lastDoneAt || days != initial.intervalDays
        initial.copy(
            title = title, intervalDays = days, note = note,
            lastDoneAt = last,
            // Пересчитать срок, если поменяли интервал или дату последнего раза; иначе репозиторий оставит прежний.
            nextDueAt = if (changedSchedule) 0L else initial.nextDueAt,
        )
    }
    val initialEdited = remember(initial.id) { editedItem }
    val dirty = maintenanceDirty(initialEdited, editedItem)
    var confirmDiscard by rememberSaveable(initial.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requestDismiss() {
        if (dirty) {
            confirmDiscard = true
            scope.launch { sheetState.show() }
        } else onDismiss()
    }

    ModalBottomSheet(onDismissRequest = { requestDismiss() }, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "Новое дело по дому" else "Дело по дому", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (!isNew) IconButton(onClick = { onDelete(initial) }) { Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(80) }, label = { Text("Что делаем") },
                placeholder = { Text("Поменять фильтр для воды") },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            DuoLabel("Как часто")
            Spacer(Modifier.height(4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                quick.forEach { (d, label) -> FilterChip(selected = days == d, onClick = { interval = d.toString() }, label = { Text(label) }) }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = interval, onValueChange = { interval = it.filter { c -> c.isDigit() }.take(4) }, label = { Text("Дней") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(110.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(HouseViewModel.intervalLabel(days), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            DuoLabel("Когда делали в последний раз")
            Spacer(Modifier.height(4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val today = LocalDate.now()
                FilterChip(selected = lastIso == null, onClick = { lastIso = null }, label = { Text("Сегодня / не помню") })
                listOf(7 to "неделю назад", 30 to "месяц назад", 90 to "3 месяца назад").forEach { (d, label) ->
                    val iso = Dates.toIso(today.minusDays(d.toLong()))
                    FilterChip(selected = lastIso == iso, onClick = { lastIso = iso }, label = { Text(label) })
                }
                val custom = lastIso != null && listOf(7, 30, 90).none { Dates.toIso(today.minusDays(it.toLong())) == lastIso }
                FilterChip(selected = custom, onClick = { showDate = true }, label = { Text(if (custom) Dates.human(lastIso) else "Дата…") })
            }
            lastIso?.let { iso ->
                Dates.fromIso(iso)?.let { d ->
                    Text(
                        "Следующий раз: ${Dates.human(Dates.toIso(d.plusDays(days.toLong())))}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note, onValueChange = { note = it.take(120) }, label = { Text("Заметка") },
                placeholder = { Text("Модель фильтра, где купить, как снять…") },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = { requestDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            Spacer(Modifier.height(8.dp))
            DuoPrimaryButton(
                text = if (isNew) "Добавить" else "Сохранить", enabled = title.isNotBlank(),
                onClick = { onSave(editedItem) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Изменения не сохранены") },
            text = { Text("Отменить внесённые изменения?") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDismiss() }) { Text("Отменить изменения", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Продолжить редактирование") } },
        )
    }

    if (showDate) {
        DuoDatePickerDialog(initial = Dates.fromIso(lastIso), onDismiss = { showDate = false }) { picked ->
            picked?.let { lastIso = Dates.toIso(it) }
            showDate = false
        }
    }
}

// ---------------------------------------------------------------- Даты

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DateEditorSheet(initial: ImportantDate, onDismiss: () -> Unit, onSave: (ImportantDate) -> Unit, onDelete: (ImportantDate) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isNew = initial.id.isBlank()
    var title by rememberSaveable(initial.id) { mutableStateOf(initial.title) }
    var iso by rememberSaveable(initial.id) { mutableStateOf(initial.date) }
    var kind by rememberSaveable(initial.id) { mutableStateOf(DateKind.of(initial.kind)) }
    var yearly by rememberSaveable(initial.id) { mutableStateOf(initial.repeatYearly) }
    var remind by rememberSaveable(initial.id) { mutableStateOf(initial.remindDaysBefore) }
    var note by rememberSaveable(initial.id) { mutableStateOf(initial.note) }
    var showDate by remember { mutableStateOf(false) }

    // У12 фаза 4: несохранённые правки — подтверждение перед закрытием (кнопка, свайп или назад).
    val editedItem = initial.copy(title = title, date = iso, kind = kind.id, repeatYearly = yearly, remindDaysBefore = remind, note = note)
    val initialEdited = remember(initial.id) { editedItem }
    val dirty = dateDirty(initialEdited, editedItem)
    var confirmDiscard by rememberSaveable(initial.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requestDismiss() {
        if (dirty) {
            confirmDiscard = true
            scope.launch { sheetState.show() }
        } else onDismiss()
    }

    ModalBottomSheet(onDismissRequest = { requestDismiss() }, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "Новая дата" else "Дата", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (!isNew) IconButton(onClick = { onDelete(initial) }) { Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(80) }, label = { Text("Что за дата") },
                placeholder = { Text("День рождения мамы, отпуск, срок паспорта…") },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            DuoLabel("Тип")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                DateKind.entries.forEach { k ->
                    FilterChip(
                        selected = kind == k,
                        onClick = {
                            kind = k
                            // Отсчёты и сроки документов — обычно разовые.
                            yearly = k != DateKind.COUNTDOWN && k != DateKind.DOCUMENT
                        },
                        label = { Text("${k.emoji} ${k.title}") },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { showDate = true }) { Text("📅 ${Dates.human(iso)}") }
                Spacer(Modifier.weight(1f))
                Text("Каждый год", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(6.dp))
                DuoSwitch(checked = yearly, onCheckedChange = { yearly = it })
            }
            Spacer(Modifier.height(10.dp))
            DuoLabel("Напомнить заранее")
            Spacer(Modifier.height(4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "в день", 1 to "за день", 3 to "за 3 дня", 7 to "за неделю", 14 to "за 2 недели", 30 to "за месяц").forEach { (d, label) ->
                    FilterChip(selected = remind == d, onClick = { remind = d }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note, onValueChange = { note = it.take(120) }, label = { Text("Заметка") },
                placeholder = { Text("Идеи подарка, где отмечаем…") },
                singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = { requestDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            Spacer(Modifier.height(8.dp))
            DuoPrimaryButton(
                text = if (isNew) "Добавить" else "Сохранить", enabled = title.isNotBlank() && Dates.fromIso(iso) != null,
                onClick = { onSave(editedItem) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Изменения не сохранены") },
            text = { Text("Отменить внесённые изменения?") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDismiss() }) { Text("Отменить изменения", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Продолжить редактирование") } },
        )
    }

    if (showDate) {
        DuoDatePickerDialog(initial = Dates.fromIso(iso), onDismiss = { showDate = false }) { picked ->
            picked?.let { iso = Dates.toIso(it) }
            showDate = false
        }
    }
}
