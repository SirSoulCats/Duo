package app.duo.home.ui.kitchen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.util.Dates
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockDepartment
import app.duo.home.data.model.StockKind
import app.duo.home.ui.home.DuoDatePickerDialog
import java.time.LocalDate

// ---------------------------------------------------------------------------------------------
// У12 фаза 1: карточки просмотра запасов и закупок. Тап по строке открывает просмотр (только чтение),
// кнопка «Редактировать» — существующий редактор; после «Сохранить»/«Отменить» — обратно в список.

// ---------------------------------------------------------------------------------------------

private fun departmentLabel(category: String): String {
    val d = ShoppingCatalog.department(category)
    return "${d.emoji} ${d.name}"
}

@Composable
private fun ViewField(label: String, value: String) {
    DuoLabel(label)
    Spacer(Modifier.height(4.dp))
    Text(value, style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(12.dp))
}

/** Просмотр позиции списка покупок (У12 фаза 1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingViewSheet(item: ShoppingItem, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.name.ifBlank { "Позиция" }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            ViewField("Количество", item.quantityLabel)
            if (item.category.isNotBlank()) ViewField("Отдел", departmentLabel(item.category))
            item.expiryDays?.let { ViewField("Срок", "$it дн. от покупки") }
            if (item.checked) ViewField("Статус", "Куплено ✓")
            if (item.note.isNotBlank()) ViewField("Заметка", item.note)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Просмотр позиции запасов (У12 фаза 1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantryViewSheet(item: PantryItem, department: StockDepartment, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { LocalDate.now() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${ShoppingCatalog.emojiFor(item.name, item.category)} ${item.name.ifBlank { "Позиция" }}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text("${department.emoji} ${department.title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            ViewField("Количество", app.duo.home.data.model.formatQuantity(item.quantity, item.unit))
            if (item.purpose.isNotBlank()) ViewField("От чего", item.purpose)
            item.expiresOn?.let { ViewField("Срок годности", KitchenViewModel.expiryLabel(it, today)) }
            if (item.category.isNotBlank()) ViewField("Отдел", departmentLabel(item.category))
            if (item.note.isNotBlank()) ViewField("Заметка", item.note)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Количество / единицы / отдел / заметка позиции списка покупок. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShoppingItemSheet(item: ShoppingItem, onDismiss: () -> Unit, onSave: (ShoppingItem) -> Unit, onDelete: (ShoppingItem) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by rememberSaveable(item.id) { mutableStateOf(item.name) }
    var qty by rememberSaveable(item.id) { mutableStateOf(app.duo.home.data.model.formatQuantity(item.quantity, "")) }
    var unit by rememberSaveable(item.id) { mutableStateOf(item.unit) }
    var category by rememberSaveable(item.id) { mutableStateOf(item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }) }
    var note by rememberSaveable(item.id) { mutableStateOf(item.note) }

    // У12 фаза 1: несохранённые правки — подтверждение перед закрытием (кнопка, свайп или назад).
    val initialCategory = item.category.ifBlank { ShoppingCatalog.guessDepartment(item.name) }
    val editedItem = item.copy(name = name.trim(), quantity = ShoppingInput.editorQuantity(qty), unit = unit, category = category, note = note.trim())
    val dirty = ShoppingInput.shoppingDirty(item.copy(category = initialCategory), editedItem)
    var confirmDiscard by rememberSaveable(item.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requestDismiss() {
        if (dirty) {
            confirmDiscard = true
            scope.launch { sheetState.show() }
        } else onDismiss()
    }

    ModalBottomSheet(onDismissRequest = { requestDismiss() }, sheetState = sheetState) {
        // Стабильная высота (как у CatalogSheet): иначе высота плашки = высота контента,
        // и при клавиатуре/подсказках якорь Expanded съезжает — плашка «сворачивается» (У11).
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Позиция", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { onDelete(item) }) { Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { qty = step(qty, -1.0) }) { Text("−") }
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(7) },
                    label = { Text("Кол-во") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                OutlinedButton(onClick = { qty = step(qty, +1.0) }) { Text("+") }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ShoppingCatalog.units.forEach { u -> FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) }) }
            }
            Spacer(Modifier.height(12.dp))
            DuoLabel("Отдел")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                ShoppingCatalog.departments.forEach { d ->
                    FilterChip(selected = category == d.name, onClick = { category = d.name }, label = { Text("${d.emoji} ${d.name}", maxLines = 1) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(80) },
                label = { Text("Заметка") },
                placeholder = { Text("Например: 3,2 %, без лактозы, тот самый бренд") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = { requestDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            Spacer(Modifier.height(8.dp))
            DuoPrimaryButton(
                text = "Сохранить",
                enabled = name.isNotBlank(),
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
}

private fun step(current: String, delta: Double): String {
    val v = ((current.replace(',', '.').toDoubleOrNull() ?: 1.0) + delta).coerceAtLeast(0.5)
    return app.duo.home.data.model.formatQuantity(v, "")
}

/** Позиция запасов: название, количество, срок годности (быстрые чипы или календарь), отдел, заметка; для аптечки — ещё «от чего». */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PantryItemSheet(
    item: PantryItem,
    departments: List<StockDepartment>,
    initialDepartmentId: String,
    onDismiss: () -> Unit,
    onSave: (PantryItem, String) -> Unit,
    onEaten: (PantryItem) -> Unit,
    onToShopping: (PantryItem) -> Unit,
) {
    val isNew = item.id.isBlank()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { LocalDate.now() }
    var name by rememberSaveable(item.id) { mutableStateOf(item.name) }
    var qty by rememberSaveable(item.id) { mutableStateOf(app.duo.home.data.model.formatQuantity(item.quantity, "")) }
    var unit by rememberSaveable(item.id) { mutableStateOf(item.unit) }
    var category by rememberSaveable(item.id) { mutableStateOf(item.category) }
    var expIso by rememberSaveable(item.id) { mutableStateOf(item.expiresOn?.let { Dates.toIso(it) }) }
    var note by rememberSaveable(item.id) { mutableStateOf(item.note) }
    var purpose by rememberSaveable(item.id) { mutableStateOf(item.purpose) }
    var showDate by remember { mutableStateOf(false) }
    // Ф3: отдел запасов позиции — выбор в редакторе; смена отдела переносит документ между коллекциями.
    var departmentId by rememberSaveable(item.id) { mutableStateOf(initialDepartmentId) }
    val department = departments.firstOrNull { it.id == departmentId } ?: departments.first()
    val kind: StockKind? = department.builtinKind

    // Отдел каталога угадываем по названию, пока пользователь не выбрал сам;
    // для встроенных отделов показываем только подходящие разделу, для своих — все.
    val kindDepartments = remember(kind) {
        if (kind == null) ShoppingCatalog.departments
        else ShoppingCatalog.departments.filter { it.stock == kind || it.name == ShoppingCatalog.OTHER }
    }
    val guessed = remember(name, kind) {
        ShoppingCatalog.guessDepartment(name).takeIf { g -> kindDepartments.any { it.name == g } }
            ?: kindDepartments.first().name
    }
    val effectiveCategory = category.takeIf { c -> c.isNotBlank() && kindDepartments.any { it.name == c } } ?: guessed
    val nameHints = remember(name, kind) {
        if (name.trim().length < 2) emptyList()
        else ShoppingCatalog.searchIndexed(name, 8).filter { (kind == null || ShoppingCatalog.stockFor(it.department) == kind) && !it.name.equals(name.trim(), true) }.map { it.name }
    }

    // У12 фаза 1: несохранённые правки — подтверждение перед закрытием (кнопка, свайп или назад).
    val initialCategory = item.category.ifBlank {
        ShoppingCatalog.guessDepartment(item.name).takeIf { g -> kindDepartments.any { it.name == g } } ?: kindDepartments.first().name
    }
    val editedItem = item.copy(
        name = name.trim(),
        quantity = ShoppingInput.editorQuantity(qty),
        unit = unit,
        category = effectiveCategory,
        expiresAt = Dates.fromIso(expIso)?.let { KitchenViewModel.dayMillis(it) },
        note = note.trim(),
        purpose = purpose.trim(),
    )
    val dirty = ShoppingInput.pantryDirty(item.copy(category = initialCategory), editedItem) || departmentId != initialDepartmentId
    var confirmDiscard by rememberSaveable(item.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requestDismiss() {
        if (dirty) {
            confirmDiscard = true
            scope.launch { sheetState.show() }
        } else onDismiss()
    }

    ModalBottomSheet(onDismissRequest = { requestDismiss() }, sheetState = sheetState) {
        // Стабильная высота (как у CatalogSheet): иначе высота плашки = высота контента,
        // и при клавиатуре/подсказках якорь Expanded съезжает — плашка «сворачивается» (У11).
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Text(
                when {
                    !isNew -> "Позиция"
                    kind == StockKind.FOOD -> "В продукты"
                    kind == StockKind.CHEMISTRY -> "В бытовую химию"
                    kind == StockKind.MEDICINE -> "В аптечку"
                    else -> "В отдел «${department.title}»"
                },
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            // Ф3: выбор раздела запасов (при сохранении смена отдела переносит позицию).
            DuoLabel("Раздел запасов")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                departments.forEach { d ->
                    FilterChip(
                        selected = departmentId == d.id,
                        onClick = { departmentId = d.id },
                        label = { Text("${d.emoji} ${d.title}", maxLines = 1) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Что лежит") },
                placeholder = {
                    Text(
                        when (kind) {
                            StockKind.FOOD -> "Сметана, курица, сыр…"
                            StockKind.CHEMISTRY -> "Порошок, губки, мешки для мусора…"
                            StockKind.MEDICINE -> "Нурофен, пластырь, активированный уголь…"
                            null -> "Название позиции…"
                        },
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            if (nameHints.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    nameHints.forEach { h -> SuggestionChip(onClick = { name = h }, label = { Text(h, maxLines = 1) }) }
                }
            }
            if (kind == StockKind.MEDICINE) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it.take(60) },
                    label = { Text("От чего") },
                    placeholder = { Text("От головы, при простуде, от аллергии…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MED_PURPOSES.forEach { p -> FilterChip(selected = purpose.equals(p, true), onClick = { purpose = p }, label = { Text(p) }) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(7) },
                    label = { Text("Кол-во") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(110.dp),
                )
                Spacer(Modifier.width(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShoppingCatalog.units.forEach { u -> FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) }) }
                }
            }

            Spacer(Modifier.height(12.dp))
            DuoLabel("Срок годности")
            Spacer(Modifier.height(4.dp))
            val quick = if (kind == StockKind.MEDICINE) listOf(90 to "+3 месяца", 180 to "+полгода", 365 to "+год", 730 to "+2 года", 1095 to "+3 года")
            else listOf(1 to "Завтра", 3 to "+3 дня", 7 to "+неделя", 14 to "+2 недели", 30 to "+месяц", 90 to "+3 месяца")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = expIso == null, onClick = { expIso = null }, label = { Text("Без срока") })
                quick.forEach { (d, label) ->
                    val iso = Dates.toIso(today.plusDays(d.toLong()))
                    FilterChip(selected = expIso == iso, onClick = { expIso = iso }, label = { Text(label) })
                }
                val custom = expIso != null && quick.none { Dates.toIso(today.plusDays(it.first.toLong())) == expIso }
                FilterChip(selected = custom, onClick = { showDate = true }, label = { Text(if (custom) Dates.human(expIso) else "Дата…") })
            }
            ShoppingCatalog.defaultExpiryDays(effectiveCategory)?.let { d ->
                if (expIso == null && kind == StockKind.FOOD) {
                    TextButton(onClick = { expIso = Dates.toIso(today.plusDays(d.toLong())) }) { Text("Обычно для «${effectiveCategory}» — $d дн. Поставить?") }
                }
            }

            Spacer(Modifier.height(8.dp))
            DuoLabel("Отдел")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                kindDepartments.forEach { d ->
                    FilterChip(selected = effectiveCategory == d.name, onClick = { category = d.name }, label = { Text("${d.emoji} ${d.name}", maxLines = 1) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(80) },
                label = { Text("Заметка") },
                placeholder = {
                    Text(
                        when (kind) {
                            StockKind.FOOD -> "Открыто 5 декабря, для борща…"
                            StockKind.CHEMISTRY -> "Под раковиной, осталось полпачки…"
                            StockKind.MEDICINE -> "Дозировка 200 мг, по 1 таблетке после еды…"
                            null -> "Где лежит, сколько осталось…"
                        },
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            if (!isNew) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onEaten(item) }, modifier = Modifier.weight(1f)) {
                        Text(if (kind == StockKind.FOOD) "Съели / выкинули" else "Убрать", maxLines = 1)
                    }
                    OutlinedButton(onClick = { onToShopping(item) }, modifier = Modifier.weight(1f)) { Text("Кончилось → купить", maxLines = 1) }
                }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(onClick = { requestDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            Spacer(Modifier.height(8.dp))
            DuoPrimaryButton(
                text = if (isNew) (if (kind == StockKind.MEDICINE) "В аптечку" else "Положить") else "Сохранить",
                enabled = name.isNotBlank(),
                onClick = { onSave(editedItem, departmentId) },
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
        DuoDatePickerDialog(initial = Dates.fromIso(expIso), onDismiss = { showDate = false }) { picked ->
            picked?.let { expIso = Dates.toIso(it) }
            showDate = false
        }
    }
}

/** Быстрые подсказки «от чего» для аптечки. */
private val MED_PURPOSES = listOf("От головы", "От температуры", "При простуде", "От кашля", "От горла", "От насморка", "От аллергии", "От живота", "От давления", "Первая помощь", "Витамины")

/**
 * Каталог товаров (~5000 позиций, 20 отделов). Для товара, которого нет в списке, — `[+]`;
 * для уже добавленного — живой степпер `[−] 400 г [+]`, привязанный к shoppingItems: минус до нуля удаляет,
 * тап по числу — диалог ручного количества («400 г», «1,5 кг»). Поиск считается в фоне с debounce 150 мс.
 */
@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun CatalogSheet(
    openByNorm: Map<String, ShoppingItem>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onInc: (ShoppingItem) -> Unit,
    onDec: (ShoppingItem) -> Unit,
    onSetQty: (ShoppingItem, String) -> Boolean,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var department by rememberSaveable { mutableStateOf(ShoppingCatalog.departments.first().name) }
    var qtyFor by remember { mutableStateOf<ShoppingItem?>(null) }
    val searching = query.trim().isNotEmpty()
    // Поиск по индексу ~5000 товаров — вне главного потока и не чаще раза в 150 мс.
    var results by remember { mutableStateOf<List<ShoppingCatalog.Indexed>>(emptyList()) }
    LaunchedEffect(Unit) {
        snapshotFlow { query.trim() }
            .debounce(150L)
            .distinctUntilChanged()
            .collect { q -> results = if (q.isEmpty()) emptyList() else withContext(Dispatchers.Default) { ShoppingCatalog.searchIndexed(q, 120) } }
    }
    val browse = remember(department) { ShoppingCatalog.products(department).map { ShoppingCatalog.Indexed(it, department, ShoppingCatalog.norm(it), emptyList()) } }
    val shown = if (searching) results else browse
    val inListCount = openByNorm.size
    // «Назад» из поиска — обратно к отделам каталога, а не закрытие всего листа.
    BackHandler(enabled = searching) { query = "" }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Каталог", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(
                    "${ShoppingCatalog.allProducts.size} товаров" + if (inListCount > 0) " · в списке $inListCount" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                placeholder = { Text("Что ищем? Начните печатать…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Очистить") } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            if (!searching) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShoppingCatalog.departments.forEach { d ->
                        FilterChip(selected = department == d.name, onClick = { department = d.name }, label = { Text("${d.emoji} ${d.name}", maxLines = 1) })
                    }
                }
                Spacer(Modifier.height(6.dp))
            } else {
                Text(
                    if (results.isEmpty()) "Ничего похожего" else "Нашли ${results.size}${if (results.size >= 120) "+" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (searching && query.trim().length >= 2) {
                    item(key = "custom", contentType = "custom") {
                        val custom = query.trim().replaceFirstChar { it.uppercase() }
                        val exact = results.any { it.name.equals(custom, true) }
                        if (!exact) {
                            CatalogRow(
                                emoji = "➕", name = "Добавить «$custom»",
                                hint = "Отдел: ${ShoppingCatalog.guessDepartment(custom)}",
                                inList = openByNorm[ShoppingCatalog.norm(custom)],
                                onAdd = { onAdd(custom) }, onInc = onInc, onDec = onDec, onQty = { qtyFor = it },
                            )
                        }
                    }
                }
                items(shown, key = { it.department + "|" + it.norm }, contentType = { "product" }) { p ->
                    CatalogRow(
                        emoji = ShoppingCatalog.emojiFor(p.name, p.department),
                        name = p.name,
                        hint = if (searching) "${ShoppingCatalog.department(p.department).emoji} ${p.department}" else null,
                        inList = openByNorm[p.norm],
                        onAdd = { onAdd(p.name) }, onInc = onInc, onDec = onDec, onQty = { qtyFor = it },
                    )
                }
                item(contentType = "spacer") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    qtyFor?.let { item ->
        var text by remember(item.id) { mutableStateOf(app.duo.home.data.model.formatQuantity(item.quantity, item.unit)) }
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { qtyFor = null },
            title = { Text(item.name) },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(16); error = false },
                        label = { Text("Количество") },
                        placeholder = { Text("400 г · 2 · 1,5 кг") },
                        isError = error,
                        supportingText = { Text(if (error) "Не поняли: напишите число и единицу, например «400 г»" else "Единицы: шт, кг, г, л, мл, уп, пач, бут, банка, пучок") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("1 шт", "2 шт", "200 г", "400 г", "500 г", "1 кг", "1 л", "1 уп").forEach { preset ->
                            SuggestionChip(onClick = { text = preset; error = false }, label = { Text(preset) })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { if (onSetQty(item, text)) qtyFor = null else error = true }) { Text("Готово") } },
            dismissButton = { TextButton(onClick = { qtyFor = null }) { Text("Отмена") } },
        )
    }
}

/** Строка каталога: `[+]`, если товара нет в списке, иначе степпер `[−] qty [+]` (тап по числу — ручной ввод). */
@Composable
private fun CatalogRow(
    emoji: String,
    name: String,
    hint: String?,
    inList: ShoppingItem?,
    onAdd: () -> Unit,
    onInc: (ShoppingItem) -> Unit,
    onDec: (ShoppingItem) -> Unit,
    onQty: (ShoppingItem) -> Unit,
) {
    val accent = DuoTheme.style.accent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { if (inList == null) onAdd() else onInc(inList) }.padding(vertical = 6.dp, horizontal = 4.dp),
    ) {
        Text(emoji, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(32.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (inList != null) accent else MaterialTheme.colorScheme.onSurface)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (inList == null) {
            IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, contentDescription = "Добавить", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.12f)),
            ) {
                IconButton(onClick = { onDec(inList) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Remove, contentDescription = "Меньше", tint = accent, modifier = Modifier.size(18.dp)) }
                Text(
                    inList.quantityLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    maxLines = 1,
                    modifier = Modifier.clickable { onQty(inList) }.padding(horizontal = 4.dp),
                )
                IconButton(onClick = { onInc(inList) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Add, contentDescription = "Больше", tint = accent, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}
