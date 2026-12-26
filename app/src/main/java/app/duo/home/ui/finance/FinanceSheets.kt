package app.duo.home.ui.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.duo.home.core.ai.VoiceExpenseParser
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.util.Dates
import app.duo.home.core.voice.VoiceMicIcon
import app.duo.home.data.model.Expense
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.MeterType
import app.duo.home.data.model.RecurringPayment
import app.duo.home.domain.usecase.FinanceMath
import app.duo.home.domain.usecase.RecurringStatus
import app.duo.home.ui.home.DuoDatePickerDialog
import kotlinx.coroutines.launch
import app.duo.home.core.designsystem.DuoSwitch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import app.duo.home.core.designsystem.DuoIcons
import kotlin.math.roundToLong

private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))

private fun amountText(kopecks: Long): String =
    if (kopecks <= 0) "" else app.duo.home.core.util.Money.csvAmount(kopecks).trimEnd('0').trimEnd('.').replace('.', ',')

// ---------------------------------------------------------------------------------------------
// У12 фаза 3: карточки просмотра финансов. Тап по строке открывает просмотр (только чтение),
// кнопка «Редактировать» — существующий редактор; после «Сохранить»/«Отменить» — обратно в список.

// ---------------------------------------------------------------------------------------------

@Composable
private fun FinanceViewField(label: String, value: String) {
    DuoLabel(label)
    Spacer(Modifier.height(4.dp))
    Text(value, style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(12.dp))
}

/** Просмотр траты (У12 фаза 3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseViewSheet(e: Expense, s: FinanceUiState, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${e.emoji} ${e.title.ifBlank { e.category.ifBlank { "Трата" } }}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val subtitle = listOfNotNull(
                        e.category.takeIf { it.isNotBlank() && it != e.title },
                        "🧾 из чека".takeIf { e.receiptFnQrRaw.isNotBlank() },
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onEdit) { Icon(DuoIcons.FilledEdit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            FinanceViewField("Сумма", FinanceMath.moneyExactK(e.amountK))
            if (e.paidByUid.isNotBlank()) FinanceViewField("Кто платил", s.name(e.paidByUid))
            if (e.date > 0) FinanceViewField("Дата", Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(e.date))))
            if (e.category.isNotBlank()) FinanceViewField("Категория", "${ExpenseCategories.emojiFor(e.category)} ${e.category}" + e.subcategory.takeIf { it.isNotBlank() }?.let { " › $it" }.orEmpty())
            if (e.note.isNotBlank()) FinanceViewField("Заметка", e.note)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Просмотр регулярного платежа (У12 фаза 3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringViewSheet(r: RecurringPayment, s: FinanceUiState, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${ExpenseCategories.emojiFor(r.category)} ${r.title.ifBlank { "Регулярный платёж" }}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (!r.active) {
                        Text("Неактивен", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onEdit) { Icon(DuoIcons.FilledEdit, contentDescription = "Редактировать") }
            }
            Spacer(Modifier.height(12.dp))
            FinanceViewField("Сумма", if (r.amountK > 0) FinanceMath.moneyExactK(r.amountK) else "Разная")
            FinanceViewField("День оплаты", "Ежемесячно, ${r.dayOfMonth} числа")
            if (r.category.isNotBlank()) FinanceViewField("Категория", "${ExpenseCategories.emojiFor(r.category)} ${r.category}")
            if (r.lastPaidPeriod.isNotBlank()) {
                val who = r.lastPaidByUid.takeIf { it.isNotBlank() }?.let { s.name(it) }
                FinanceViewField("Последняя оплата", listOfNotNull("период ${r.lastPaidPeriod}", who).joinToString(" · "))
            }
            if (r.note.isNotBlank()) FinanceViewField("Заметка", r.note)
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------------------------------------------------------------- Трата

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseEditorSheet(initial: Expense, s: FinanceUiState, viewModel: FinanceViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable(initial.id, initial.receiptFnQrRaw) { mutableStateOf(initial.title.takeIf { it != "Чек" }.orEmpty()) }
    var amount by rememberSaveable(initial.id, initial.receiptFnQrRaw) { mutableStateOf(amountText(initial.amountK)) }
    var category by rememberSaveable(initial.id) { mutableStateOf(initial.category) }
    var categoryTouched by rememberSaveable(initial.id) { mutableStateOf(initial.category.isNotBlank() && initial.id.isNotBlank()) }
    // Ф2: подкатегория (обязательна при наличии подкатегорий у категории — см. effectiveSubcategory ниже).
    var subcategory by rememberSaveable(initial.id) { mutableStateOf(initial.subcategory) }
    var subcategoryTouched by rememberSaveable(initial.id) { mutableStateOf(initial.subcategory.isNotBlank() && initial.id.isNotBlank()) }
    var paidBy by rememberSaveable(initial.id) { mutableStateOf(initial.paidByUid.ifBlank { s.me?.uid.orEmpty() }) }
    var date by rememberSaveable(initial.id, initial.receiptFnQrRaw) { mutableStateOf(Dates.toIso(Dates.epochMillisToLocalDate(if (initial.date > 0) initial.date else Dates.now()))) }
    var note by rememberSaveable(initial.id) { mutableStateOf(initial.note) }
    var showPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var categoryQuery by rememberSaveable { mutableStateOf("") }
    var showAddCategory by remember { mutableStateOf(false) }
    var showCalc by remember { mutableStateOf(false) }

    // Ф1 «Разделить чек»: режим разделения — при создании и при редактировании (решение владельца: все траты).
    var splitMode by remember(initial.id, initial.receiptFnQrRaw) { mutableStateOf(false) }
    var splitCategories by remember(initial.id, initial.receiptFnQrRaw) { mutableStateOf(listOf("", "")) }
    var splitSubcategories by remember(initial.id, initial.receiptFnQrRaw) { mutableStateOf(listOf("", "")) }
    var splitAmounts by remember(initial.id, initial.receiptFnQrRaw) { mutableStateOf(listOf("", "")) }
    var splitPickIndex by remember { mutableStateOf<Int?>(null) }

    // Категория подсказывается по названию, пока пользователь не выбрали её вручную.
    // Ф2: угадывается пара (родитель, подкатегория) — guessPair по ключевым словам подкатегорий.
    val guessedPair = remember(title, s.settings) { ExpenseCategories.guessPair(title, s.settings) }
    val effectiveCategory = when {
        categoryTouched -> category
        title.isNotBlank() && guessedPair.first != "Другое" -> guessedPair.first
        else -> category.ifBlank { guessedPair.first }
    }
    // Ф2: обязательная подкатегория — ручной выбор → текущая трата → угаданная → первая эффективная.
    val subsOfEffective = ExpenseCategories.subcategoriesOf(effectiveCategory, s.settings)
    val effectiveSubcategory = when {
        subsOfEffective.isEmpty() -> ""
        subcategoryTouched && subsOfEffective.any { it.name == subcategory } -> subcategory
        initial.id.isNotBlank() && initial.category == effectiveCategory && initial.subcategory.isNotBlank() -> initial.subcategory
        guessedPair.first == effectiveCategory && guessedPair.second.isNotBlank() -> guessedPair.second
        else -> subsOfEffective.first().name
    }
    val parsedAmount: Long? = app.duo.home.core.util.Money.parseRublesToKopecks(amount)?.takeIf { it > 0 }
    val partnerName = s.partner?.let { s.name(it.uid) } ?: "партнёр"
    val payerIsMe = paidBy == s.me?.uid

    // У12 фаза 3: несохранённые правки — подтверждение перед закрытием (кнопка, свайп или назад).
    val editedItem = run {
        val d = Dates.fromIso(date) ?: LocalDate.now()
        val millis = if (d == LocalDate.now() && initial.date > 0 && Dates.epochMillisToLocalDate(initial.date) == d) initial.date else if (d == LocalDate.now()) Dates.now() else FinanceMath.startOfDayMillis(d).plusHoursNoon()
        initial.copy(
            title = title.ifBlank { effectiveCategory.ifBlank { "Трата" } },
            amountKopecks = parsedAmount ?: 0L,
            amount = (parsedAmount ?: 0L) / 100.0,
            category = effectiveCategory,
            subcategory = effectiveSubcategory,
            paidByUid = paidBy,
            date = millis,
            note = note.trim(),
        )
    }
    val initialEdited = remember(initial.id, initial.receiptFnQrRaw) { editedItem }

    // Ф1: включение разделения подставляет первой части уже выбранную категорию.
    // Ф2: у первой части — и выбранная подкатегория.
    fun setSplitMode(on: Boolean) {
        splitMode = on
        if (on && splitCategories.firstOrNull().isNullOrBlank()) {
            splitCategories = splitCategories.mapIndexed { i, c -> if (i == 0) effectiveCategory else c }
            splitSubcategories = splitSubcategories.mapIndexed { i, c -> if (i == 0) effectiveSubcategory else c }
        }
    }
    val splitEnteredTexts = splitAmounts.dropLast(1)
    val splitEntered = splitEnteredTexts.map { app.duo.home.core.util.Money.parseRublesToKopecks(it)?.takeIf { v -> v > 0 } }
    val splitResolved: List<Long>? = if (splitMode && parsedAmount != null && splitEntered.none { it == null }) {
        FinanceMath.splitAmounts(parsedAmount, splitEntered.filterNotNull())
    } else null
    // Ф2: у части подкатегория обязательна, если у её категории есть подкатегории.
    val splitSubsValid = splitCategories.indices.all { i ->
        val cat = splitCategories[i]
        cat.isBlank() || ExpenseCategories.subcategoriesOf(cat, s.settings).isEmpty() || splitSubcategories.getOrNull(i).orEmpty().isNotBlank()
    }
    val splitValid = splitResolved != null && splitCategories.all { it.isNotBlank() } && splitSubsValid
    val splitSignature = if (splitMode) splitCategories.joinToString("|") + "#" + splitSubcategories.joinToString("|") + "#" + splitAmounts.joinToString("|") else ""
    val dirty = FinanceMath.expenseDirty(initialEdited, editedItem) || splitSignature.isNotEmpty()
    var confirmDiscard by rememberSaveable(initial.id, initial.receiptFnQrRaw) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requestDismiss() {
        if (dirty) {
            confirmDiscard = true
            scope.launch { sheetState.show() }
        } else viewModel.closeEditor()
    }

    ModalBottomSheet(onDismissRequest = { requestDismiss() }, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (initial.id.isBlank()) "Новая трата" else "Трата", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (initial.receiptFnQrRaw.isNotBlank()) Text("🧾 из чека", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ' ' } },
                label = { Text("Сумма, ₽") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                trailingIcon = {
                    IconButton(onClick = { showCalc = true }) {
                        Icon(DuoIcons.FilledCalculate, contentDescription = "Калькулятор")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                isError = amount.isNotBlank() && parsedAmount == null,
            )
            if (splitMode) {
                OutlinedButton(onClick = { setSplitMode(false) }, modifier = Modifier.fillMaxWidth()) { Text("Отменить разделение") }
            } else {
                TextButton(onClick = { setSplitMode(true) }, modifier = Modifier.fillMaxWidth()) { Text("✂ Разделить чек") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Что купили") },
                    placeholder = { Text(if (effectiveCategory.isNotBlank()) "${ExpenseCategories.emojiFor(effectiveCategory)} $effectiveCategory" else "Пятёрочка, кофе, такси…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                // PR-6: диктовка траты — сразу сырой разбор (без ключа), затем Gemini уточняет.
                VoiceMicIcon(
                    onText = { raw ->
                        val plain = VoiceExpenseParser.plain(raw)
                        if (plain.amountKopecks > 0) amount = amountText(plain.amountKopecks)
                        if (plain.title.isNotBlank()) title = plain.title
                        viewModel.polishExpenseVoice(raw) { p ->
                            title = p.title
                            if (p.amountKopecks > 0) amount = amountText(p.amountKopecks)
                            p.category?.let { category = it; categoryTouched = true }
                            p.dateIso?.let { date = it }
                        }
                    },
                    onError = { viewModel.notify(it) },
                )
            }
            if (splitMode) {
                DuoLabel("Части чека")
                splitCategories.forEachIndexed { i, cat ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { splitPickIndex = i }, modifier = Modifier.weight(1f)) {
                            Text(if (cat.isBlank()) "Категория" else "${ExpenseCategories.emojiFor(cat)} $cat" + splitSubcategories.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { " › $it" }.orEmpty(), maxLines = 1)
                        }
                        if (i < splitCategories.lastIndex) {
                            OutlinedTextField(
                                value = splitAmounts[i],
                                onValueChange = { v ->
                                    splitAmounts = splitAmounts.mapIndexed { j, old -> if (j == i) v.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ' ' } else old }
                                },
                                label = { Text("Сумма") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Text(
                                if (splitResolved != null) "Остаток ${FinanceMath.moneyExactK(splitResolved.last())}" else "Остаток —",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (splitCategories.size > 2) {
                            IconButton(onClick = {
                                splitCategories = splitCategories.filterIndexed { j, _ -> j != i }
                                splitSubcategories = splitSubcategories.filterIndexed { j, _ -> j != i }
                                splitAmounts = splitAmounts.filterIndexed { j, _ -> j != i }
                            }) { Icon(DuoIcons.FilledClose, contentDescription = "Убрать часть") }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        splitCategories = splitCategories + ""
                        splitSubcategories = splitSubcategories + ""
                        splitAmounts = splitAmounts + ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("+ Часть") }
                if (splitResolved == null) {
                    Text(
                        "Укажите суммы частей меньше итога — последняя получит остаток",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
            DuoLabel("Категория")
            OutlinedTextField(
                value = categoryQuery,
                onValueChange = { categoryQuery = it },
                singleLine = true,
                placeholder = { Text("Поиск категории") },
                leadingIcon = { Icon(DuoIcons.FilledSearch, contentDescription = null) },
                trailingIcon = {
                    if (categoryQuery.isNotEmpty()) {
                        IconButton(onClick = { categoryQuery = "" }) { Icon(DuoIcons.FilledClose, contentDescription = "Очистить") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val query = categoryQuery.trim()
                ExpenseCategories.allWith(s.settings)
                    .filter { c -> query.isEmpty() || c.name.contains(query, ignoreCase = true) }
                    .forEach { c ->
                        FilterChip(
                            selected = effectiveCategory == c.name,
                            onClick = { category = c.name; categoryTouched = true; subcategoryTouched = false },
                            label = { Text("${c.emoji} ${c.name}", maxLines = 1) },
                        )
                    }
                FilterChip(
                    selected = false,
                    onClick = { showAddCategory = true },
                    label = { Text(if (query.isNotEmpty()) "＋ «$query»" else "＋ Своя категория", maxLines = 1) },
                )
            }
            // Ф2: подкатегория обязательна — ряд чипсов виден всегда, когда у категории есть подкатегории.
            if (subsOfEffective.isNotEmpty()) {
                DuoLabel("Подкатегория")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    subsOfEffective.forEach { sub ->
                        FilterChip(
                            selected = effectiveSubcategory == sub.name,
                            onClick = { subcategory = sub.name; subcategoryTouched = true },
                            label = { Text(sub.name, maxLines = 1) },
                        )
                    }
                }
            }
            }
            if (s.partner != null) {
                DuoLabel("Кто платил")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = payerIsMe, onClick = { paidBy = s.me?.uid.orEmpty() }, label = { Text("Я") })
                    FilterChip(selected = !payerIsMe, onClick = { paidBy = s.partner.uid }, label = { Text(partnerName) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Дата", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { showPicker = true }) { Text(Dates.fromIso(date)?.format(dateFmt) ?: "сегодня") }
            }
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Заметка") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            DuoPrimaryButton(
                text = if (splitMode) "Записать части (${splitCategories.size})" else if (initial.id.isBlank()) "Записать" else "Сохранить",
                enabled = if (splitMode) splitValid else parsedAmount != null && (subsOfEffective.isEmpty() || effectiveSubcategory.isNotBlank()),
                onClick = {
                    if (splitMode) {
                        val resolved = splitResolved.orEmpty()
                        val parts = splitCategories.mapIndexed { i, cat ->
                            val partK = resolved.getOrElse(i) { 0L }
                            editedItem.copy(category = cat, subcategory = splitSubcategories.getOrElse(i) { "" }, amountKopecks = partK, amount = partK / 100.0)
                        }
                        viewModel.saveSplitExpenses(parts, if (initial.id.isNotBlank()) initial.id else null)
                    } else viewModel.saveExpense(editedItem)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { requestDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // PR-6: закрепить как быструю трату (pinned) — появится над списком, один тап = запись.
                if (!splitMode) TextButton(onClick = {
                    viewModel.pinExpense(
                        initial.copy(
                            title = title.ifBlank { effectiveCategory },
                            amountKopecks = parsedAmount ?: 0L,
                            amount = (parsedAmount ?: 0L) / 100.0,
                            category = effectiveCategory,
                            subcategory = effectiveSubcategory,
                        ),
                    )
                }) { Text("📌 Закрепить") }
                if (initial.id.isNotBlank()) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Изменения не сохранены") },
            text = { Text("Отменить внесённые изменения?") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; viewModel.closeEditor() }) { Text("Отменить изменения", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Продолжить редактирование") } },
        )
    }

    if (showPicker) {
        DuoDatePickerDialog(initial = Dates.fromIso(date), onDismiss = { showPicker = false }) { picked -> picked?.let { date = Dates.toIso(it) }; showPicker = false }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить трату?") },
            text = { Text("«${initial.title}» на ${FinanceMath.moneyExactK(initial.amountK)} исчезнет из списка и баланса.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.deleteExpense(initial) }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
    splitPickIndex?.let { idx ->
        // Ф2: двухуровневый выбор части — сначала родитель, затем (если есть) подкатегория.
        var pickedParent by remember(idx) { mutableStateOf<String?>(null) }
        fun pickPart(parent: String, sub: String) {
            splitCategories = splitCategories.mapIndexed { j, old -> if (j == idx) parent else old }
            splitSubcategories = splitSubcategories.mapIndexed { j, old -> if (j == idx) sub else old }
            splitPickIndex = null
        }
        AlertDialog(
            onDismissRequest = { splitPickIndex = null },
            title = { Text(if (pickedParent == null) "Категория части" else "Подкатегория части") },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    val parent = pickedParent
                    if (parent == null) {
                        ExpenseCategories.allWith(s.settings).forEach { c ->
                            TextButton(
                                onClick = {
                                    val subs = ExpenseCategories.subcategoriesOf(c.name, s.settings)
                                    if (subs.isEmpty()) pickPart(c.name, "") else pickedParent = c.name
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.fillMaxWidth()) { Text("${c.emoji} ${c.name}") }
                            }
                        }
                    } else {
                        TextButton(onClick = { pickedParent = null }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth()) { Text("‹ Категории") }
                        }
                        ExpenseCategories.subcategoriesOf(parent, s.settings).forEach { sub ->
                            TextButton(
                                onClick = { pickPart(parent, sub.name) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.fillMaxWidth()) { Text(sub.name) }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { splitPickIndex = null }) { Text("Отмена") } },
        )
    }

    if (showCalc) {
        CalcDialog(
            onResult = { amount = it; showCalc = false },
            onDismiss = { showCalc = false },
        )
    }
    if (showAddCategory) {
        AddCategoryDialog(
            prefill = categoryQuery.trim(),
            onAdd = { name, emoji ->
                viewModel.addCustomCategory(name, emoji)
                category = name
                categoryTouched = true
                categoryQuery = ""
                showAddCategory = false
            },
            onDismiss = { showAddCategory = false },
        )
    }
}

// ---------------------------------------------------------------- Калькулятор и своя категория

/** Мини-калькулятор: «150+30×2» → готовая сумма в поле траты. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalcDialog(onResult: (String) -> Unit, onDismiss: () -> Unit) {
    var expr by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val keys = listOf(
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "−"),
        listOf("0", ",", "+", "⌫"),
        listOf("C", "(", ")", "."),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Калькулятор") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = expr,
                    onValueChange = { expr = it.filter { c -> c.isDigit() || c in "+-*/()., " }; error = null },
                    singleLine = true,
                    label = { Text("Сумма или выражение") },
                    placeholder = { Text("150+30") },
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                keys.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { key ->
                            Button(
                                onClick = {
                                    when (key) {
                                        "C" -> { expr = ""; error = null }
                                        "⌫" -> expr = expr.dropLast(1)
                                        else -> expr += when (key) {
                                            "÷" -> "/"
                                            "×" -> "*"
                                            "−" -> "-"
                                            else -> key
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) { Text(key, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val v = FinanceMath.evalExpression(expr)
                    when {
                        v == null -> error = "Не получилось посчитать — проверьте выражение"
                        v <= 0.0 -> error = "Сумма должна быть больше нуля"
                        else -> onResult(FinanceMath.formatReading(v).replace('.', ','))
                    }
                },
            ) { Text("Вставить сумму") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Своя категория трат: имя + эмодзи, сохраняется в настройки семьи. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddCategoryDialog(prefill: String, onAdd: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(prefill) }
    var emoji by rememberSaveable { mutableStateOf("💸") }
    val emojis = listOf("🛒", "☕", "🏠", "💡", "📶", "🔁", "🚌", "💊", "💅", "👕", "🎬", "🎁", "🐾", "✈️", "📚", "📱", "🎮", "🛠️", "🍀", "💸")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Своя категория") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DuoLabel("Эмодзи")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    emojis.forEach { e ->
                        FilterChip(selected = emoji == e, onClick = { emoji = e }, label = { Text(e) })
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onAdd(name.trim(), emoji) }) { Text("Добавить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Чтобы трата «за прошлую дату» попадала в полдень, а не в полночь (стабильно внутри дня в любых зонах). */
private fun Long.plusHoursNoon(): Long = this + 12L * 60 * 60 * 1000

// ---------------------------------------------------------------- Регулярный платёж

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecurringEditorSheet(initial: RecurringPayment, s: FinanceUiState, viewModel: FinanceViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable(initial.id) { mutableStateOf(initial.title) }
    var amount by rememberSaveable(initial.id) { mutableStateOf(amountText(initial.amountK)) }
    var day by rememberSaveable(initial.id) { mutableStateOf(initial.dayOfMonth.toString()) }
    var category by rememberSaveable(initial.id) { mutableStateOf(initial.category) }
    var active by rememberSaveable(initial.id) { mutableStateOf(initial.active) }
    var note by rememberSaveable(initial.id) { mutableStateOf(initial.note) }
    val dayInt = day.toIntOrNull()
    val suggestions = listOf("Квартплата" to 10, "Интернет" to 1, "Электричество" to 10, "Аренда" to 5, "Мобильная связь" to 1, "Подписки" to 15)

    // У12 фаза 3: несохранённые правки — подтверждение перед закрытием (кнопка, свайп или назад).
    val amountKopecksEdit = app.duo.home.core.util.Money.parseRublesToKopecks(amount)?.takeIf { it > 0 } ?: 0L
    val editedItem = initial.copy(
        title = title, amountKopecks = amountKopecksEdit, amount = amountKopecksEdit / 100.0, dayOfMonth = dayInt ?: 1,
        category = category.ifBlank { "ЖКХ" }, active = active, note = note.trim(),
    )
    val initialEdited = remember(initial.id) { editedItem }
    val dirty = FinanceMath.recurringDirty(initialEdited, editedItem)
    var confirmDiscard by rememberSaveable(initial.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun requestDismiss() {
        if (dirty) {
            confirmDiscard = true
            scope.launch { sheetState.show() }
        } else viewModel.closeRecurring()
    }

    ModalBottomSheet(onDismissRequest = { requestDismiss() }, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (initial.id.isBlank()) "Регулярный платёж" else initial.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (initial.id.isBlank()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    suggestions.forEach { (t, d) ->
                        FilterChip(selected = title == t, onClick = { title = t; day = d.toString(); category = ExpenseCategories.guess(t).ifBlank { "ЖКХ" } }, label = { Text(t, maxLines = 1) })
                    }
                }
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it }, label = { Text("Сумма, ₽") }, placeholder = { Text("разная") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = day, onValueChange = { day = it.filter(Char::isDigit).take(2) }, label = { Text("Число") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(110.dp),
                    isError = dayInt == null || dayInt !in 1..31,
                )
            }
            DuoLabel("Категория")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ExpenseCategories.allWith(s.settings).forEach { c -> FilterChip(selected = category == c.name, onClick = { category = c.name }, label = { Text("${c.emoji} ${c.name}", maxLines = 1) }) }
            }
            Text("Напомним за 5, 3, 2 дня и за день до срока, а также в день оплаты.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Активен", style = MaterialTheme.typography.bodyMedium)
                    Text("Неактивные не показываются и не напоминают", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DuoSwitch(checked = active, onCheckedChange = { active = it })
            }
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Заметка (лицевой счёт, ссылка)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { requestDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
            DuoPrimaryButton(
                text = "Сохранить",
                enabled = title.isNotBlank() && dayInt != null && dayInt in 1..31,
                onClick = { viewModel.saveRecurring(editedItem) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (initial.id.isNotBlank()) {
                TextButton(onClick = { viewModel.deleteRecurring(initial) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Удалить платёж", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Изменения не сохранены") },
            text = { Text("Отменить внесённые изменения?") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; viewModel.closeRecurring() }) { Text("Отменить изменения", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Продолжить редактирование") } },
        )
    }
}

@Composable
fun PayDialog(st: RecurringStatus, s: FinanceUiState, viewModel: FinanceViewModel) {
    val r = st.payment
    var amount by rememberSaveable(r.id) { mutableStateOf(amountText(r.amountK)) }
    var paidBy by rememberSaveable(r.id) { mutableStateOf(s.me?.uid.orEmpty()) }
    val parsed: Long? = app.duo.home.core.util.Money.parseRublesToKopecks(amount)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = viewModel::closePay,
        title = { Text("${r.title} — оплачен") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it }, label = { Text("Сумма, ₽") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                if (s.partner != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Платил(а):", style = MaterialTheme.typography.bodyMedium)
                        FilterChip(selected = paidBy == s.me?.uid, onClick = { paidBy = s.me?.uid.orEmpty() }, label = { Text("Я") })
                        FilterChip(selected = paidBy == s.partner.uid, onClick = { paidBy = s.partner.uid }, label = { Text(s.name(s.partner.uid)) })
                    }
                }
                Text("Запишем трату за ${st.period} в категорию «${r.category}» и отметим, кто платил.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { parsed?.let { viewModel.pay(st, it, paidBy) } }, enabled = parsed != null) { Text("Оплачено") } },
        dismissButton = { TextButton(onClick = viewModel::closePay) { Text("Отмена") } },
    )
}

// ---------------------------------------------------------------- Счётчики

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReadingDialog(initialType: MeterType, s: FinanceUiState, viewModel: FinanceViewModel) {
    var type by rememberSaveable { mutableStateOf(initialType.id) }
    val t = MeterType.of(type) ?: initialType
    var value by rememberSaveable(type) { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(Dates.toIso(LocalDate.now())) }
    var showPicker by remember { mutableStateOf(false) }
    val parsed = value.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it >= 0 }
    val last = FinanceMath.lastReading(s.readings, t)
    AlertDialog(
        onDismissRequest = viewModel::closeReading,
        title = { Text("Показание") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    s.meterTypes.forEach { mt -> FilterChip(selected = type == mt.id, onClick = { type = mt.id }, label = { Text("${mt.emoji} ${mt.short}", maxLines = 1) }) }
                }
                OutlinedTextField(
                    value = value, onValueChange = { value = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, label = { Text("${t.title}, ${t.unit}") },
                    placeholder = { Text(last?.let { "прошлое: ${FinanceMath.formatReading(it.value)}" } ?: "цифры со счётчика") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                if (last != null && parsed != null && parsed >= last.value) {
                    val d = parsed - last.value
                    Text("Расход ${FinanceMath.formatReading(d)} ${t.unit} ≈ ${FinanceMath.moneyK((d * s.tariffK(t)).roundToLong())}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Дата", modifier = Modifier.weight(1f))
                    TextButton(onClick = { showPicker = true }) { Text(Dates.fromIso(date)?.format(dateFmt) ?: "сегодня") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { parsed?.let { viewModel.addReading(t, it, Dates.fromIso(date) ?: LocalDate.now()) } }, enabled = parsed != null) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = viewModel::closeReading) { Text("Отмена") } },
    )
    if (showPicker) {
        DuoDatePickerDialog(initial = Dates.fromIso(date), onDismiss = { showPicker = false }) { picked -> picked?.let { date = Dates.toIso(it) }; showPicker = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TariffsSheet(s: FinanceUiState, viewModel: FinanceViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selected = remember { mutableStateOf(s.meterTypes.map { it.id }.toSet()) }
    val tariffs = remember { mutableStateOf(MeterType.entries.associate { it.id to amountText(s.tariffK(it)) }) }
    var budget by rememberSaveable { mutableStateOf(amountText(s.settings.monthlyBudgetK)) }
    ModalBottomSheet(onDismissRequest = viewModel::closeTariffs, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Счётчики и тарифы", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            DuoLabel("Какие счётчики есть дома")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MeterType.entries.forEach { mt ->
                    val on = mt.id in selected.value
                    FilterChip(selected = on, onClick = { selected.value = if (on) selected.value - mt.id else selected.value + mt.id }, label = { Text("${mt.emoji} ${mt.short}", maxLines = 1) })
                }
            }
            DuoLabel("Тариф, ₽ за единицу")
            MeterType.entries.filter { it.id in selected.value }.forEach { mt ->
                OutlinedTextField(
                    value = tariffs.value[mt.id].orEmpty(),
                    onValueChange = { v -> tariffs.value = tariffs.value + (mt.id to v) },
                    label = { Text("${mt.emoji} ${mt.title} (₽/${mt.unit})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(4.dp))
            DuoLabel("Бюджет на месяц")
            OutlinedTextField(
                value = budget, onValueChange = { budget = it }, label = { Text("₽ в месяц (0 — не следить)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::closeTariffs, modifier = Modifier.weight(1f)) { Text("Отмена") }
                DuoPrimaryButton(
                    text = "Сохранить",
                    enabled = selected.value.isNotEmpty(),
                    onClick = {
                        viewModel.saveSettings(
                            tariffsKopecks = tariffs.value.mapNotNull { (k, v) ->
                                app.duo.home.core.util.Money.parseRublesToKopecks(v)?.takeIf { it > 0 }?.let { k to it }
                            }.toMap(),
                            meters = MeterType.entries.filter { it.id in selected.value }.map { it.id },
                            budgetKopecks = app.duo.home.core.util.Money.parseRublesToKopecks(budget) ?: 0L,
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
