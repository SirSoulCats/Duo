package app.duo.home.ui.finance

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.security.SecureWindow
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DuoSkeleton
import app.duo.home.core.designsystem.DuoSkeletonRows
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.parseHexColor
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.model.Expense
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.MeterType
import app.duo.home.domain.usecase.FinanceMath
import app.duo.home.domain.usecase.PaceMath
import app.duo.home.domain.usecase.RecurringStatus
import app.duo.home.ui.home.DuoDatePickerDialog
import app.duo.home.ui.kitchen.KitchenViewModel
import app.duo.home.ui.pairing.QrScannerScreen
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import app.duo.home.core.designsystem.DuoIcons

private val dayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))
private val shortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale("ru"))

/** Вкладка «Финансы»: общие траты и баланс пары, чеки ФНС по QR, регулярные платежи, счётчики. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceScreen(contentPadding: PaddingValues, viewModel: FinanceViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val shareScope = rememberCoroutineScope()
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    // PR-6: undo-снекбар быстрой траты (pinned) — «Записано · Отменить».
    LaunchedEffect(s.undoMessage) {
        s.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) viewModel.runUndo() else viewModel.consumeUndo()
        }
    }

    // 🔒 Деньги и чеки: пока мы на экране — окно FLAG_SECURE (нет превью в «недавних», скриншотов и записи).
    SecureWindow()

    if (s.scanning) {
        BackHandler { viewModel.stopScan() }
        QrScannerScreen(onResult = viewModel::onReceipt, onBack = viewModel::stopScan)
        return
    }

    DuoScreenContainer(kind = BackgroundKind.FINANCE) {
        if (s.loading) {
            // Скелетон первого рендера (D1): шапка + вкладки + карточка месяца + строки.
            Column(
                Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DuoSkeleton(Modifier.height(30.dp).width(170.dp))
                DuoSkeleton(Modifier.fillMaxWidth().height(44.dp))
                DuoSkeleton(Modifier.fillMaxWidth().height(128.dp))
                DuoSkeletonRows(4)
            }
            return@DuoScreenContainer
        }
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    DuoHeadline("Финансы", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    if (s.tab == FinanceTab.EXPENSES) {
                        // PR-6: CSV-экспорт месяца через FileProvider («Поделиться»).
                        OutlinedButton(onClick = {
                            val csv = viewModel.csvText()
                            shareScope.launch {
                                if (csv.lineSequence().count() < 2) {
                                    snackbar.showSnackbar("В этом месяце трат нет — экспортировать нечего")
                                } else {
                                    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                                    val file = java.io.File(dir, "duo-expenses.csv").apply { writeText(csv) }
                                    val uri = androidx.core.content.FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file,
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, "Duo — траты ${FinanceMath.monthTitle(s.month)}")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Экспорт CSV"))
                                }
                            }
                        }) {
                            Icon(DuoIcons.FilledShare, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("CSV", maxLines = 1)
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = viewModel::startScan) {
                            Icon(DuoIcons.FilledQrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Чек", maxLines = 1)
                        }
                    }
                }
                TabRow(selectedTabIndex = s.tab.ordinal, containerColor = Color.Transparent, contentColor = DuoTheme.style.accent) {
                    FinanceTab.entries.forEach { t ->
                        val badge = when (t) {
                            FinanceTab.PAYMENTS -> s.recurring.count { it.overdue || it.soon }
                            else -> 0
                        }
                        Tab(
                            selected = s.tab == t,
                            onClick = { viewModel.setTab(t) },
                            text = { Text(if (badge > 0) "${t.title} · $badge" else t.title, maxLines = 1) },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when (s.tab) {
                    FinanceTab.EXPENSES -> ExpensesList(s, viewModel)
                    FinanceTab.PAYMENTS -> PaymentsList(s, viewModel)
                    FinanceTab.METERS -> MetersList(s, viewModel)
                }
            }
            FloatingActionButton(
                onClick = {
                    when (s.tab) {
                        FinanceTab.EXPENSES -> viewModel.newExpense()
                        FinanceTab.PAYMENTS -> viewModel.newRecurring()
                        FinanceTab.METERS -> viewModel.askReading(s.meterTypes.first())
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить") }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    // У12 фаза 3: сначала просмотр, «Редактировать» — в редактор; после сохранения/отмены — в список.
    s.viewingExpense?.let { e ->
        ExpenseViewSheet(e = e, s = s, onDismiss = { viewModel.openExpenseView(null) }, onEdit = { viewModel.editExpenseFromView(e) })
    }
    s.viewingRecurring?.let { r ->
        RecurringViewSheet(r = r, s = s, onDismiss = { viewModel.openRecurringView(null) }, onEdit = { viewModel.editRecurringFromView(r) })
    }
    s.editingExpense?.let { e -> ExpenseEditorSheet(initial = e, s = s, viewModel = viewModel) }
    s.editingRecurring?.let { r -> RecurringEditorSheet(initial = r, s = s, viewModel = viewModel) }
    s.paying?.let { st -> PayDialog(st, s, viewModel) }
    s.addingReading?.let { t -> ReadingDialog(t, s, viewModel) }
    if (s.tariffsOpen) TariffsSheet(s, viewModel)
    if (s.limitCategory != null) LimitDialog(s, viewModel)
    if (s.limitSub != null) SubLimitDialog(s, viewModel)
}

// ---------------------------------------------------------------- Расходы

@Composable
private fun ExpensesList(s: FinanceUiState, viewModel: FinanceViewModel) {
    val summary = s.summary
    // У2: тап по названию месяца в шапке — выбор произвольного периода.
    var showMonthPicker by rememberSaveable { mutableStateOf(false) }
    if (showMonthPicker) {
        DuoDatePickerDialog(
            initial = s.month.atDay(1),
            onDismiss = { showMonthPicker = false },
        ) { picked ->
            picked?.let { viewModel.jumpToMonth(YearMonth.from(it)) }
            showMonthPicker = false
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { viewModel.shiftMonth(-1) }) { Text("‹ Пред.") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    // У2: название месяца открывает пикер — переход в любой период без кликов «‹ Пред.».
                    // maxLines=1 (замечание 23.12): длинный месяц не переносится в столбик рядом с кнопкой.
                    TextButton(
                        onClick = { showMonthPicker = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    ) {
                        // color прямо на Text: цвет заголовка — не primary (TextButtonDefaults в material3 1.4.0 нет).
                        Text(FinanceMath.monthTitle(s.month), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!s.isCurrentMonth) TextButton(onClick = viewModel::toToday, contentPadding = PaddingValues(0.dp)) { Text("к текущему", style = MaterialTheme.typography.labelSmall) }
                }
                TextButton(onClick = { viewModel.shiftMonth(1) }, enabled = !s.isCurrentMonth) { Text("След. ›") }
            }
            if (s.settings.pinned.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                PinnedRow(s, viewModel)
            }
            if (summary != null && summary.count > 0) {
                MonthSummaryCard(s, summary, viewModel)
            }
            if (s.filterCategory != null || s.filterPayer != null) {
                Spacer(Modifier.height(2.dp))
                // У3: чипсы фильтров «рядом» — категория и «кто платил» в одну строку (прокрутка на узкой ширине).
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    if (s.filterCategory != null) {
                        FilterChip(
                            selected = true,
                            onClick = { viewModel.setCategoryFilter(null) },
                            label = { Text("📂 ${s.filterCategory} — только эти траты") },
                            trailingIcon = { Icon(DuoIcons.FilledClose, contentDescription = "Сбросить фильтр", modifier = Modifier.size(14.dp)) },
                        )
                    }
                    // Ф2: чип подкатегории — сброс только подкатегории, категория остаётся.
                    val activeCat = s.filterCategory
                    val activeSub = s.filterSubcategory
                    if (activeCat != null && activeSub != null) {
                        FilterChip(
                            selected = true,
                            onClick = { viewModel.setSubcategoryFilter(activeCat, activeSub) },
                            label = { Text("🏷 ${activeSub.ifBlank { "Без подкатегории" }} — только эти траты") },
                            trailingIcon = { Icon(DuoIcons.FilledClose, contentDescription = "Сбросить фильтр подкатегории", modifier = Modifier.size(14.dp)) },
                        )
                    }
                    if (s.filterPayer != null) {
                        FilterChip(
                            selected = true,
                            onClick = { viewModel.setPayerFilter(null) },
                            label = { Text("👤 ${s.name(s.filterPayer)} — только эти траты") },
                            trailingIcon = { Icon(DuoIcons.FilledClose, contentDescription = "Сбросить фильтр по плательщику", modifier = Modifier.size(14.dp)) },
                        )
                    }
                }
            }
        }
        if (s.days.isEmpty()) {
            item {
                val payerFilter = s.filterPayer
                if (s.filterCategory != null || payerFilter != null) {
                    EmptyState(
                        emoji = "🔍",
                        title = s.filterCategory?.let { cat ->
                            s.filterSubcategory?.let { "В подкатегории «${it.ifBlank { "Без подкатегории" }}» пусто" } ?: "В категории «$cat» пусто"
                        } ?: "У ${s.name(payerFilter!!)} трат нет",
                        hint = "За этот месяц таких трат нет. Нажмите чип сверху, чтобы снять фильтр и увидеть все траты.",
                    )
                } else {
                    EmptyState(
                        emoji = "💸",
                        title = if (s.isCurrentMonth) "В этом месяце трат пока нет" else "Трат не было",
                        hint = "Нажмите «+», чтобы записать трату, или «Чек» — отсканировать QR с кассового чека: сумма и дата подставятся сами.",
                        actionText = if (s.isCurrentMonth) "Записать трату" else null,
                        onAction = if (s.isCurrentMonth) ({ viewModel.newExpense() }) else null,
                    )
                }
            }
        }
        s.days.forEach { day ->
            item(key = "d-${day.date}") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)) {
                    Text(
                        dayLabel(day.date),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (day.total > 0) Text(FinanceMath.moneyK(day.total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(day.items, key = { it.id }, contentType = { "expense" }) { e -> ExpenseRow(e, s, onClick = { viewModel.openExpenseView(e) }) }
        }
    }
}

private fun dayLabel(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "Сегодня"
        today.minusDays(1) -> "Вчера"
        else -> d.format(dayFormatter).replaceFirstChar { it.uppercase() }
    }
}

@Composable
private fun ExpenseRow(e: Expense, s: FinanceUiState, onClick: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Text(if (e.isSettle) "🤝" else s.categoryEmoji(e.category), fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(e.category.takeIf { it.isNotBlank() }, if (e.receiptFnQrRaw.isNotBlank()) "🧾 чек" else null)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PayerBadge(uid = e.paidByUid, s = s)
                    if (meta.isNotEmpty()) {
                        Text(" · " + meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(FinanceMath.moneyExactK(e.amountK), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Мини-бейдж «кто платил»: аватар + имя. */
@Composable
fun PayerBadge(uid: String, s: FinanceUiState, modifier: Modifier = Modifier, selected: Boolean = false) {
    val m = s.member(uid)
    // П.4: единый маркер цвета пары — тинт-пилюля 12% + линия 3dp слева (цвет плательщика).
    // selected (У3): подсветка в стиле выбранных строк статистики (accent 14%), линия маркера остаётся.
    val marker = if (m != null) parseHexColor(m.avatarColorHex) else MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) DuoTheme.style.accent.copy(alpha = 0.14f) else marker.copy(alpha = if (m != null) 0.12f else 0.06f))
            .padding(start = 6.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(marker),
        )
        Spacer(Modifier.width(6.dp))
        if (m != null) {
            DuoAvatar(name = m.displayName, avatarBase64 = m.avatarBase64Webp, colorHex = m.avatarColorHex, size = 16.dp)
            Spacer(Modifier.width(4.dp))
        }
        Text(s.name(uid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun MonthSummaryCard(s: FinanceUiState, summary: app.duo.home.domain.usecase.MonthSummary, viewModel: FinanceViewModel) {
    // Ф2: какая категория раскрыта до подкатегорий (шеврон в строке); null — все свёрнуты.
    var expandedCat by remember { mutableStateOf<String?>(null) }
    DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                DuoLabel("Потрачено за месяц")
                Text(FinanceMath.moneyK(summary.total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Text("${summary.count} ${KitchenViewModel.plural(summary.count, "трата", "траты", "трат")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val budget = s.settings.monthlyBudgetK
        if (budget > 0) {
            Spacer(Modifier.height(6.dp))
            val frac = (summary.total.toFloat() / budget).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = if (summary.total > budget) MaterialTheme.colorScheme.error else DuoTheme.style.accent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                if (summary.total > budget) "Бюджет ${FinanceMath.moneyK(budget)} превышен на ${FinanceMath.moneyK(summary.total - budget)}" else "Осталось ${FinanceMath.moneyK(budget - summary.total)} из ${FinanceMath.moneyK(budget)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
            // PR-6: темп (Cashew pace) — сколько «по плану» к сегодня и прогноз к концу месяца.
            PaceMath.pace(summary.total, budget, LocalDate.now(), s.month)?.let { p ->
                Spacer(Modifier.height(4.dp))
                val diff = summary.total - p.expectedByNow
                Text(
                    (if (p.overPace) "Темп: быстрее плана на ${FinanceMath.moneyK(diff)}" else "Темп: в плане, запас ${FinanceMath.moneyK(-diff)}") +
                        " · прогноз ${FinanceMath.moneyK(p.forecast)} к концу месяца",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (p.overPace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (s.partner != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Платили:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // У3: тап по пилюле — фильтр «кто платил» (повторный тап — снять).
                s.me?.let { me ->
                    PayerBadge(uid = me.uid, s = s, selected = s.filterPayer == me.uid, modifier = Modifier.clickable { viewModel.setPayerFilter(me.uid) })
                    Text(FinanceMath.moneyK(summary.paidByMe), style = MaterialTheme.typography.bodySmall)
                }
                PayerBadge(uid = s.partner.uid, s = s, selected = s.filterPayer == s.partner.uid, modifier = Modifier.clickable { viewModel.setPayerFilter(s.partner.uid) })
                Text(FinanceMath.moneyK(summary.paidByPartner), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (summary.byCategory.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            summary.byCategory.forEach { c ->
                val selected = s.filterCategory == c.category
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) DuoTheme.style.accent.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { viewModel.setCategoryFilter(c.category) }
                        .padding(vertical = 3.dp, horizontal = 4.dp),
                ) {
                    Text(s.categoryEmoji(c.category), fontSize = 16.sp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(c.category, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text("${FinanceMath.moneyK(c.total)} · ${(c.share * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(
                            progress = { c.share.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = DuoTheme.style.accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        // PR-6: лимит категории — строка «Лимит … · осталось/превышен».
                        val limit = s.settings.categoryLimitKopecks(c.category) ?: 0L
                        if (limit > 0) {
                            val left = limit - c.total
                            Text(
                                "Лимит ${FinanceMath.moneyK(limit)} · " +
                                    if (left >= 0) "осталось ${FinanceMath.moneyK(left)}" else "превышен на ${FinanceMath.moneyK(-left)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    // Ф2: шеврон раскрытия до подкатегорий — только если разбивка не тривиальна.
                    if (c.subs.size > 1 || c.subs.any { it.subcategory.isNotBlank() }) {
                        IconButton(onClick = { expandedCat = if (expandedCat == c.category) null else c.category }) {
                            Icon(
                                if (expandedCat == c.category) DuoIcons.FilledExpandLess else DuoIcons.FilledExpandMore,
                                contentDescription = "Подкатегории",
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.openLimit(c.category) }) {
                        Icon(
                            DuoIcons.FilledFlag,
                            contentDescription = "Лимит категории",
                            tint = if ((s.settings.categoryLimitKopecks(c.category) ?: 0L) > 0) {
                                DuoTheme.style.accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                        )
                    }
                }
                // Ф2: раскрытая разбивка — подстроки подкатегорий; тап — фильтр пары, флаг — лимит подкатегории.
                if (expandedCat == c.category) {
                    c.subs.forEach { sub ->
                        val subSelected = s.filterCategory == c.category && s.filterSubcategory == sub.subcategory
                        val subLimit = if (sub.subcategory.isNotBlank()) {
                            s.settings.subcategoryLimitKopecks(ExpenseCategories.subLimitKey(c.category, sub.subcategory)) ?: 0L
                        } else 0L
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 28.dp, top = 2.dp, bottom = 2.dp, end = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (subSelected) DuoTheme.style.accent.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { viewModel.setSubcategoryFilter(c.category, sub.subcategory) }
                                .padding(vertical = 3.dp, horizontal = 4.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row {
                                    Text(sub.subcategory.ifBlank { "Без подкатегории" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text("${FinanceMath.moneyK(sub.total)} · ${(sub.share * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (subLimit > 0) {
                                    val left = subLimit - sub.total
                                    Text(
                                        "Лимит ${FinanceMath.moneyK(subLimit)} · " +
                                            if (left >= 0) "осталось ${FinanceMath.moneyK(left)}" else "превышен на ${FinanceMath.moneyK(-left)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (left >= 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            if (sub.subcategory.isNotBlank()) {
                                IconButton(onClick = { viewModel.openSubLimit(c.category, sub.subcategory) }) {
                                    Icon(
                                        DuoIcons.FilledFlag,
                                        contentDescription = "Лимит подкатегории",
                                        tint = if (subLimit > 0) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * PR-6: закреплённые быстрые траты (Cashew-pinned) — тап = запись с undo, ✕ = открепить.
 */
@Composable
private fun PinnedRow(s: FinanceUiState, viewModel: FinanceViewModel) {
    Column {
        DuoLabel("Быстрые траты")
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            s.settings.pinned.forEachIndexed { index, p ->
                AssistChip(
                    onClick = { viewModel.quickAdd(p) },
                    label = {
                        Text("${s.categoryEmoji(p.category)} ${p.title} · ${FinanceMath.moneyK(p.amountK)}", maxLines = 1)
                    },
                    trailingIcon = {
                        IconButton(onClick = { viewModel.unpin(index) }, modifier = Modifier.size(30.dp)) {
                            Icon(DuoIcons.FilledClose, contentDescription = "Открепить", modifier = Modifier.size(14.dp))
                        }
                    },
                )
            }
        }
    }
}

/** PR-6: диалог лимита категории — сумма в месяц, сохранить/убрать. */
@Composable
private fun LimitDialog(s: FinanceUiState, viewModel: FinanceViewModel) {
    val category = s.limitCategory ?: return
    val current = s.settings.categoryLimitKopecks(category) ?: 0L
    var text by rememberSaveable(category) {
        mutableStateOf(if (current > 0) (current / 100).toString() else "")
    }
    val parsed: Long? = app.duo.home.core.util.Money.parseRublesToKopecks(text)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = viewModel::closeLimit,
        title = { Text("Лимит на «${s.categoryEmoji(category)} $category»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                    label = { Text("Сумма в месяц, ₽") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "В статистике месяца появится строка лимита с прогрессом и остатком.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed > 0,
                onClick = { parsed?.let { viewModel.saveCategoryLimit(category, it) } },
            ) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                if (current > 0) {
                    TextButton(onClick = { viewModel.removeCategoryLimit(category) }) { Text("Убрать лимит") }
                }
                TextButton(onClick = viewModel::closeLimit) { Text("Отмена") }
            }
        },
    )
}

/** Ф2: диалог лимита подкатегории — сумма в месяц, сохранить/убрать (нет ключа — лимита нет). */
@Composable
private fun SubLimitDialog(s: FinanceUiState, viewModel: FinanceViewModel) {
    val (category, subcategory) = s.limitSub ?: return
    val current = s.settings.subcategoryLimitKopecks(ExpenseCategories.subLimitKey(category, subcategory)) ?: 0L
    var text by rememberSaveable(category, subcategory) {
        mutableStateOf(if (current > 0) (current / 100).toString() else "")
    }
    val parsed: Long? = app.duo.home.core.util.Money.parseRublesToKopecks(text)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = viewModel::closeSubLimit,
        title = { Text("Лимит на «$subcategory»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                    label = { Text("Сумма в месяц, ₽") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Подкатегория категории «$category». В статистике месяца у неё появится строка лимита с остатком; лимит самой категории при этом не меняется.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed > 0,
                onClick = { parsed?.let { viewModel.saveSubcategoryLimit(category, subcategory, it) } },
            ) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                if (current > 0) {
                    TextButton(onClick = { viewModel.removeSubcategoryLimit(category, subcategory) }) { Text("Убрать лимит") }
                }
                TextButton(onClick = viewModel::closeSubLimit) { Text("Отмена") }
            }
        },
    )
}

// ---------------------------------------------------------------- Платежи

@Composable
private fun PaymentsList(s: FinanceUiState, viewModel: FinanceViewModel) {
    val unpaid = FinanceMath.unpaidTotal(s.recurring)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            DuoCard(modifier = Modifier.fillMaxWidth(), containerColor = DuoTheme.style.accent.copy(alpha = 0.10f), contentPadding = PaddingValues(14.dp)) {
                DuoLabel(FinanceMath.monthTitle(s.month))
                val left = s.recurring.count { !it.paid }
                Text(
                    if (s.recurring.isEmpty()) "Регулярных платежей пока нет" else if (left == 0) "Всё оплачено 🎉" else "Осталось $left из ${s.recurring.size}" + if (unpaid > 0) " · ${FinanceMath.moneyK(unpaid)}" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                Text("ЖКХ, интернет, аренда, подписки. Напомним за 5, 3, 2 дня и за день до срока; «Оплачено» записывает трату и запоминает, кто платил.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (s.recurring.isEmpty()) {
            item {
                EmptyState(
                    emoji = "🔁",
                    title = "Добавьте первый платёж",
                    hint = "Например: «Квартплата» 10-го числа, «Интернет» 1-го, «Яндекс Плюс» 15-го. Напомним за 5, 3, 2 и 1 день и покажем просроченные.",
                    actionText = "Добавить платёж",
                    onAction = viewModel::newRecurring,
                )
            }
        }
        items(s.recurring, key = { it.payment.id }, contentType = { "recurring" }) { st -> RecurringRow(st, s, viewModel) }
    }
}

@Composable
private fun RecurringRow(st: RecurringStatus, s: FinanceUiState, viewModel: FinanceViewModel) {
    val r = st.payment
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = { viewModel.openRecurringView(r) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Text(s.categoryEmoji(r.category), fontSize = 24.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val due = when {
                    st.paid -> "оплачено за ${st.period}"
                    st.daysLeft < 0 -> "просрочен на ${-st.daysLeft} ${KitchenViewModel.plural(-st.daysLeft, "день", "дня", "дней")}"
                    st.daysLeft == 0 -> "сегодня"
                    st.daysLeft == 1 -> "завтра"
                    else -> "до ${st.dueDate.format(shortDate)} · через ${st.daysLeft} ${KitchenViewModel.plural(st.daysLeft, "день", "дня", "дней")}"
                }
                Text(
                    listOf(if (r.amountK > 0) FinanceMath.moneyExactK(r.amountK) else "сумма при оплате", "${r.dayOfMonth}-го", due).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (st.overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
                if (st.paid && r.lastPaidByUid.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                        Text("Платил(а): ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PayerBadge(uid = r.lastPaidByUid, s = s)
                    }
                }
            }
            if (st.paid) {
                TextButton(onClick = { viewModel.unpay(st) }) { Text("✓", color = DuoTheme.style.accent) }
            } else {
                TextButton(onClick = { viewModel.askPay(st) }) { Text("Оплачено") }
            }
        }
    }
}

// ---------------------------------------------------------------- Счётчики

@Composable
private fun MetersList(s: FinanceUiState, viewModel: FinanceViewModel) {
    val clipboard = LocalClipboardManager.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            val lastCost = s.meterTypes.sumOf { t -> s.meterRows[t]?.firstOrNull()?.cost ?: 0L }
            DuoCard(modifier = Modifier.fillMaxWidth(), containerColor = DuoTheme.style.accent.copy(alpha = 0.10f), contentPadding = PaddingValues(14.dp)) {
                DuoLabel("Показания")
                Text(
                    if (lastCost > 0) "За последний период ≈ ${FinanceMath.moneyK(lastCost)} по тарифам" else "Вносите показания раз в месяц — посчитаем расход и примерную сумму по тарифам",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(viewModel.readingsText())) }, enabled = s.readings.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Скопировать", maxLines = 1) }
                    OutlinedButton(onClick = viewModel::metersToExpense, enabled = lastCost > 0, modifier = Modifier.weight(1f)) { Text("В расходы", maxLines = 1) }
                    IconButton(onClick = viewModel::openTariffs) { Text("⚙️") }
                }
            }
        }
        items(s.meterTypes, key = { it.id }, contentType = { "meter" }) { t -> MeterCard(t, s, viewModel) }
    }
}

@Composable
private fun MeterCard(t: MeterType, s: FinanceUiState, viewModel: FinanceViewModel) {
    val rows = s.meterRows[t].orEmpty()
    val last = rows.firstOrNull()
    DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Text(t.emoji, fontSize = 24.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (last == null) "Показаний ещё нет" else "${FinanceMath.formatReading(last.reading.value)} ${t.unit} · ${app.duo.home.core.util.Dates.epochMillisToLocalDate(last.reading.date).format(shortDate)}" +
                        (last.delta?.let { d -> " · расход ${FinanceMath.formatReading(d)} ${t.unit}" + (last.cost?.let { c -> " ≈ ${FinanceMath.moneyK(c)}" } ?: "") } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("тариф ${FinanceMath.formatReading(s.tariffK(t) / 100.0)} ₽/${t.unit}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { viewModel.askReading(t) }) { Text("Внести") }
        }
        if (last != null) {
            Text(
                "Удалить последнее",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { viewModel.deleteReading(last.reading) }.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        if (rows.size > 1) {
            Spacer(Modifier.height(6.dp))
            rows.drop(1).take(5).forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(app.duo.home.core.util.Dates.epochMillisToLocalDate(row.reading.date).format(shortDate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(64.dp))
                    Text("${FinanceMath.formatReading(row.reading.value)} ${t.unit}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    row.delta?.let { d -> Text("+${FinanceMath.formatReading(d)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}
