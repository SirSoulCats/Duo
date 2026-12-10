package app.duo.home.ui.kitchen

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.util.Dates
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockKind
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

/** Позиция запасов: название, количество, срок годности (быстрые чипы или календарь), отдел, заметка; для аптечки — ещё «от чего». */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PantryItemSheet(
    item: PantryItem,
    kind: StockKind = StockKind.FOOD,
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
    var purpose by rememberSaveable(item.id) { mutableStateOf(item.purpose) }
    var showDate by remember { mutableStateOf(false) }

    // Отдел угадываем по названию, пока пользователь не выбрал сам; отделы показываем только подходящие разделу.
    val kindDepartments = remember(kind) { ShoppingCatalog.departments.filter { it.stock == kind || it.name == ShoppingCatalog.OTHER } }
    val guessed = remember(name, kind) {
        ShoppingCatalog.guessDepartment(name).takeIf { g -> kindDepartments.any { it.name == g } }
            ?: kindDepartments.first().name
    }
    val effectiveCategory = category.ifBlank { guessed }
    val nameHints = remember(name, kind) {
        if (name.trim().length < 2) emptyList()
        else ShoppingCatalog.searchIndexed(name, 8).filter { ShoppingCatalog.stockFor(it.department) == kind && !it.name.equals(name.trim(), true) }.map { it.name }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).imePadding().navigationBarsPadding()) {
            Text(
                when {
                    !isNew -> "Позиция"
                    kind == StockKind.FOOD -> "В продукты"
                    kind == StockKind.HOUSEHOLD -> "В бытовую химию"
                    else -> "В аптечку"
                },
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Что лежит") },
                placeholder = {
                    Text(
                        when (kind) {
                            StockKind.FOOD -> "Сметана, курица, сыр…"
                            StockKind.HOUSEHOLD -> "Порошок, губки, мешки для мусора…"
                            StockKind.MEDS -> "Нурофен, пластырь, активированный уголь…"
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
            if (kind == StockKind.MEDS) {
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
            val quick = if (kind == StockKind.MEDS) listOf(90 to "+3 месяца", 180 to "+полгода", 365 to "+год", 730 to "+2 года", 1095 to "+3 года")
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
                            StockKind.HOUSEHOLD -> "Под раковиной, осталось полпачки…"
                            StockKind.MEDS -> "Дозировка 200 мг, по 1 таблетке после еды…"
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
            DuoPrimaryButton(
                text = if (isNew) (if (kind == StockKind.MEDS) "В аптечку" else "Положить") else "Сохранить",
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
                            purpose = purpose.trim(),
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

/** Быстрые подсказки «от чего» для аптечки. */
private val MED_PURPOSES = listOf("От головы", "От температуры", "При простуде", "От кашля", "От горла", "От насморка", "От аллергии", "От живота", "От давления", "Первая помощь", "Витамины")

/**
 * Каталог товаров по отделам: мгновенный поиск по всем ~5000 позициям (уже с первой буквы), чипы отделов,
 * список товаров с иконками. Тап по товару добавляет его в список (повторный тап — прибавляет количество),
 * галочка показывает, что товар уже в списке.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogSheet(inList: Set<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var department by rememberSaveable { mutableStateOf(ShoppingCatalog.departments.first().name) }
    var justAdded by remember { mutableStateOf(mapOf<String, Int>()) }
    val searching = query.trim().isNotEmpty()
    // Поиск синхронный и дешёвый (индекс в памяти), поэтому результаты обновляются на каждую букву без задержки.
    val results = remember(query) { if (searching) ShoppingCatalog.searchIndexed(query, 120) else emptyList() }
    val browse = remember(department) { ShoppingCatalog.products(department).map { ShoppingCatalog.Indexed(it, department, ShoppingCatalog.norm(it), emptyList()) } }
    val shown = if (searching) results else browse

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Каталог", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(
                    "${ShoppingCatalog.allProducts.size} товаров",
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
                    item(key = "custom") {
                        val custom = query.trim().replaceFirstChar { it.uppercase() }
                        val exact = results.any { it.name.equals(custom, true) }
                        if (!exact) {
                            CatalogRow(
                                emoji = "➕", name = "Добавить «$custom»",
                                hint = "Отдел: ${ShoppingCatalog.guessDepartment(custom)}",
                                added = custom.lowercase() in inList, count = justAdded[custom.lowercase()] ?: 0,
                                onClick = { justAdded = justAdded + (custom.lowercase() to (justAdded[custom.lowercase()] ?: 0) + 1); onAdd(custom) },
                            )
                        }
                    }
                }
                items(shown, key = { it.department + "|" + it.norm }) { p ->
                    CatalogRow(
                        emoji = ShoppingCatalog.emojiFor(p.name, p.department),
                        name = p.name,
                        hint = if (searching) "${ShoppingCatalog.department(p.department).emoji} ${p.department}" else null,
                        added = p.norm in inList, count = justAdded[p.norm] ?: 0,
                        onClick = { justAdded = justAdded + (p.norm to (justAdded[p.norm] ?: 0) + 1); onAdd(p.name) },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun CatalogRow(emoji: String, name: String, hint: String?, added: Boolean, count: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        Text(emoji, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(32.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        when {
            count > 1 -> Text("+$count", style = MaterialTheme.typography.labelLarge, color = DuoTheme.style.accent)
            added || count == 1 -> Icon(Icons.Filled.Check, contentDescription = "В списке", tint = DuoTheme.style.accent, modifier = Modifier.size(20.dp))
            else -> Icon(Icons.Filled.Add, contentDescription = "Добавить", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}
