package app.duo.home.ui.kitchen

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.util.Dates
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingItem
import app.duo.home.ui.home.DuoDatePickerDialog
import java.time.LocalDate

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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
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
            DuoPrimaryButton(
                text = "Сохранить",
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(item.copy(name = name.trim(), quantity = qty.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0, unit = unit, category = category, note = note.trim()))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun step(current: String, delta: Double): String {
    val v = ((current.replace(',', '.').toDoubleOrNull() ?: 1.0) + delta).coerceAtLeast(0.5)
    return app.duo.home.data.model.formatQuantity(v, "")
}

/** Продукт в холодильнике: название, количество, срок годности (быстрые чипы или календарь), отдел, заметка. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PantryItemSheet(
    item: PantryItem,
    onDismiss: () -> Unit,
    onSave: (PantryItem) -> Unit,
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
    var showDate by remember { mutableStateOf(false) }

    // Отдел угадываем по названию, пока пользователь не выбрал сам.
    val guessed = remember(name) { ShoppingCatalog.guessDepartment(name) }
    val effectiveCategory = category.ifBlank { guessed }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Text(if (isNew) "В холодильник" else "Продукт", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Что лежит") },
                placeholder = { Text("Сметана, курица, сыр…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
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
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = expIso == null, onClick = { expIso = null }, label = { Text("Без срока") })
                listOf(1 to "Завтра", 3 to "+3 дня", 7 to "+неделя", 14 to "+2 недели", 30 to "+месяц", 90 to "+3 месяца").forEach { (d, label) ->
                    val iso = Dates.toIso(today.plusDays(d.toLong()))
                    FilterChip(selected = expIso == iso, onClick = { expIso = iso }, label = { Text(label) })
                }
                val custom = expIso != null && listOf(1, 3, 7, 14, 30, 90).none { Dates.toIso(today.plusDays(it.toLong())) == expIso }
                FilterChip(selected = custom, onClick = { showDate = true }, label = { Text(if (custom) Dates.human(expIso) else "Дата…") })
            }
            ShoppingCatalog.defaultExpiryDays(effectiveCategory)?.let { d ->
                if (expIso == null) {
                    TextButton(onClick = { expIso = Dates.toIso(today.plusDays(d.toLong())) }) { Text("Обычно для «${effectiveCategory}» — $d дн. Поставить?") }
                }
            }

            Spacer(Modifier.height(8.dp))
            DuoLabel("Отдел")
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                ShoppingCatalog.departments.forEach { d ->
                    FilterChip(selected = effectiveCategory == d.name, onClick = { category = d.name }, label = { Text("${d.emoji} ${d.name}", maxLines = 1) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(80) },
                label = { Text("Заметка") },
                placeholder = { Text("Открыто 5 декабря, для борща…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(14.dp))
            if (!isNew) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onEaten(item) }, modifier = Modifier.weight(1f)) { Text("Съели / выкинули", maxLines = 1) }
                    OutlinedButton(onClick = { onToShopping(item) }, modifier = Modifier.weight(1f)) { Text("Кончилось → купить", maxLines = 1) }
                }
                Spacer(Modifier.height(8.dp))
            }
            DuoPrimaryButton(
                text = if (isNew) "Положить" else "Сохранить",
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        item.copy(
                            name = name.trim(),
                            quantity = qty.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0,
                            unit = unit,
                            category = effectiveCategory,
                            expiresAt = Dates.fromIso(expIso)?.let { KitchenViewModel.dayMillis(it) },
                            note = note.trim(),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showDate) {
        DuoDatePickerDialog(initial = Dates.fromIso(expIso), onDismiss = { showDate = false }) { picked ->
            picked?.let { expIso = Dates.toIso(it) }
            showDate = false
        }
    }
}

/**
 * Каталог товаров по отделам: поиск + чипы отделов + плитка товаров. Тап по товару добавляет его в список
 * (повторный тап — прибавляет количество), галочка показывает, что товар уже в списке.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CatalogSheet(inList: Set<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var department by rememberSaveable { mutableStateOf(ShoppingCatalog.departments.first().name) }
    var justAdded by remember { mutableStateOf(setOf<String>()) }
    val searching = query.trim().length >= 2
    val results = remember(query) { if (searching) ShoppingCatalog.search(query, 60) else emptyList() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp).imePadding().navigationBarsPadding()) {
            Text("Каталог", style = MaterialTheme.typography.titleLarge)
            Text(
                "${ShoppingCatalog.allProducts.size} товаров в ${ShoppingCatalog.departments.size - 1} отделах. Тап — в список, ещё тап — плюс одна штука.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                placeholder = { Text("Поиск по каталогу") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Delete, contentDescription = "Очистить") } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            if (!searching) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShoppingCatalog.departments.filter { it.name != ShoppingCatalog.OTHER }.forEach { d ->
                        FilterChip(selected = department == d.name, onClick = { department = d.name }, label = { Text("${d.emoji} ${d.name}", maxLines = 1) })
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            val products = if (searching) results else ShoppingCatalog.products(department)
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                item {
                    if (products.isEmpty()) {
                        Text(
                            if (searching) "Ничего не нашли — просто напишите «$query» в строке списка, отдел подберём сами." else "В этом отделе пока пусто.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            products.forEach { name ->
                                val added = name.lowercase() in inList || name in justAdded
                                SuggestionChip(
                                    onClick = { justAdded = justAdded + name; onAdd(name) },
                                    label = { Text(name, maxLines = 1) },
                                    icon = if (added) ({ Icon(Icons.Filled.Check, contentDescription = "В списке", modifier = Modifier.size(16.dp)) }) else null,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
