package app.duo.home.ui.kitchen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoIcons
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DuoSkeleton
import app.duo.home.core.designsystem.DuoSkeletonRows
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.voice.VoiceMicIcon
import app.duo.home.data.model.Member
import app.duo.home.data.model.PantryItem
import app.duo.home.data.model.ShoppingCatalog
import app.duo.home.data.model.ShoppingInput
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.StockDepartment
import app.duo.home.data.model.StockKind
import app.duo.home.ui.house.HouseSection
import java.time.LocalDate

/** Стабильные contentType для ленивых списков кухни (меньше перекомпозиций при скролле). */
internal object KitchenContent {
    const val HEADER = "header"
    const val INPUT = "input"
    const val ITEM = "item"
    const val EMPTY = "empty"
}

/** Какой раздел кухни показывает плитка «Дома». */
private fun HouseSection.kitchenTab(): KitchenTab = when (this) {
    HouseSection.SHOPPING -> KitchenTab.SHOPPING
    HouseSection.STOCK, HouseSection.FOOD, HouseSection.CHEMISTRY, HouseSection.MEDICINE -> KitchenTab.PANTRY
    HouseSection.RECIPES -> KitchenTab.RECIPES
    else -> KitchenTab.MENU
}

// Ф3: якоря разделов «Дома» ведут на встроенные отделы по стабильным id.
private fun HouseSection.stockDepartmentId(): String = when (this) {
    HouseSection.CHEMISTRY -> "household"
    HouseSection.MEDICINE -> "meds"
    else -> "food"
}

/** Ф3: текущий отдел запасов из состояния экрана (id гарантированно в списке — ViewModel). */
private fun KitchenUiState.currentDepartment(): StockDepartment =
    departments.firstOrNull { it.id == stockDepartmentId } ?: departments.first()

/**
 * Разделы кухни внутри «Дома» (0.8.1): Закупки · Продукты · Быт · Аптечка · Книга рецептов · Меню на неделю.
 * [header] рисует шапку раздела («← Дом» + чипы переходов) и получает действия для правого края.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenSection(
    section: HouseSection,
    contentPadding: PaddingValues,
    header: @Composable (actions: @Composable RowScope.() -> Unit) -> Unit,
    viewModel: KitchenViewModel = hiltViewModel(),
    recipesViewModel: RecipesViewModel = hiltViewModel(),
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val rs by recipesViewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    // Undo (P1-5): «Удалено · Отменить» для позиции закупки.
    LaunchedEffect(s.undoMessage) {
        s.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) s.undoAction?.invoke()
            viewModel.consumeUndo()
        }
    }
    LaunchedEffect(rs.message) { rs.message?.let { snackbar.showSnackbar(it); recipesViewModel.consumeMessage() } }
    LaunchedEffect(rs.undoMessage) {
        rs.undoMessage?.let {
            val result = snackbar.showSnackbar(it, actionLabel = "Отменить", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) recipesViewModel.runUndo() else recipesViewModel.consumeUndo()
        }
    }
    // ViewModel помнит, какой раздел открыт: от этого зависят удаление выбранного и раздел запасов.
    LaunchedEffect(section) {
        viewModel.setTab(section.kitchenTab())
        if (section.kitchenTab() == KitchenTab.PANTRY) viewModel.setStockDepartment(section.stockDepartmentId())
    }
    val tab = section.kitchenTab()

    if (s.storeMode) {
        StoreModeScreen(s, viewModel, contentPadding)
        return
    }
    if (rs.cooking != null) {
        CookScreen(rs, recipesViewModel, contentPadding)
        return
    }

    DuoScreenContainer(kind = BackgroundKind.KITCHEN) {
        if (s.loading) {
            // Скелетон первого рендера (D1): шапка + строка подразделов + строки списка.
            Column(
                Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DuoSkeleton(Modifier.height(30.dp).width(190.dp))
                DuoSkeleton(Modifier.fillMaxWidth().height(40.dp))
                DuoSkeletonRows()
            }
            return@DuoScreenContainer
        }
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (s.deleteMode) {
                    BackHandler { viewModel.exitDeleteMode() }
                    DeleteModeBar(s, viewModel)
                } else {
                    header {
                        when (tab) {
                            KitchenTab.SHOPPING -> {
                                val hasItems = s.openCount > 0 || s.bought.isNotEmpty()
                                if (hasItems) {
                                    IconButton(onClick = { viewModel.enterDeleteMode() }) { Icon(DuoIcons.FilledChecklist, contentDescription = "Выбрать позиции") }
                                    IconButton(onClick = viewModel::askClearAll) { Icon(DuoIcons.FilledDeleteSweep, contentDescription = "Очистить весь список") }
                                }
                                if (s.openCount > 0) {
                                    OutlinedButton(onClick = { viewModel.setStoreMode(true) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                                        Icon(DuoIcons.FilledShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("В магазине", maxLines = 1)
                                    }
                                }
                            }
                            KitchenTab.PANTRY -> if (s.stockItems.isNotEmpty()) {
                                IconButton(onClick = { viewModel.enterDeleteMode() }) { Icon(DuoIcons.FilledChecklist, contentDescription = "Выбрать позиции") }
                            }
                            KitchenTab.RECIPES -> if (rs.recipes.isNotEmpty()) {
                                TextButton(onClick = recipesViewModel::surprise) { Text("🎲 Удиви меня", maxLines = 1) }
                            }
                            KitchenTab.MENU -> if (rs.week.any { it.entries.isNotEmpty() }) {
                                IconButton(onClick = recipesViewModel::askClearMenu) { Icon(DuoIcons.FilledDeleteSweep, contentDescription = "Очистить меню") }
                            }
                        }
                    }
                }
                // П.1: подразделы объединённой плитки «Запасы» — Продукты / Химия / Аптечка.
                if (tab == KitchenTab.PANTRY && section == HouseSection.STOCK) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        s.departments.forEach { d ->
                            FilterChip(
                                selected = s.stockDepartmentId == d.id,
                                onClick = { viewModel.setStockDepartment(d.id) },
                                label = { Text("${d.emoji} ${d.title}", maxLines = 1) },
                            )
                        }
                    }
                }
                when (tab) {
                    KitchenTab.SHOPPING -> ShoppingList(s, viewModel)
                    KitchenTab.PANTRY -> PantryList(s, viewModel)
                    KitchenTab.RECIPES -> RecipesList(rs, recipesViewModel)
                    KitchenTab.MENU -> MenuWeek(rs, recipesViewModel)
                }
            }

            if (!s.deleteMode && (tab == KitchenTab.PANTRY || tab == KitchenTab.RECIPES)) {
                FloatingActionButton(
                    onClick = { if (tab == KitchenTab.PANTRY) viewModel.openPantry(null) else recipesViewModel.newRecipe() },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                    containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
                ) { Icon(DuoIcons.FilledAdd, contentDescription = if (tab == KitchenTab.PANTRY) "В запасы" else "Новый рецепт") }
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    if (rs.open != null) RecipeDetailSheet(rs, recipesViewModel)
    rs.editing?.let { editing ->
        RecipeEditorSheet(initial = editing, onDismiss = recipesViewModel::closeEditor, onSave = recipesViewModel::save, onImport = recipesViewModel::askImport)
    }
    rs.importUrl?.let { url ->
        ImportDialog(url = url, importing = rs.importing, onUrl = recipesViewModel::setImportUrl, onImport = recipesViewModel::import, onDismiss = { recipesViewModel.setImportUrlClosed() })
    }
    rs.pickFor?.let { (date, meal) -> MenuPickSheet(date = date, meal = meal, s = rs, viewModel = recipesViewModel) }
    if (rs.catalogOpen) RecipeCatalogSheet(rs, recipesViewModel)
    if (rs.autoMenuOpen) AutoMenuSheet(rs, recipesViewModel)
    rs.surprise?.let { SurpriseDialog(it, recipesViewModel) }
    if (rs.confirmClearMenu) ClearMenuDialog(rs, recipesViewModel)
    if (s.catalogOpen) {
        CatalogSheet(
            openByNorm = s.openByNorm,
            onDismiss = { viewModel.setCatalogOpen(false) },
            onAdd = { viewModel.addFromInput(it) },
            onInc = viewModel::increment,
            onDec = viewModel::decrement,
            onSetQty = viewModel::setQuantity,
        )
    }
    // У12 фаза 1: сначала просмотр, «Редактировать» — в редактор; после сохранения/отмены — в список.
    s.viewingItem?.let { item ->
        ShoppingViewSheet(item = item, onDismiss = { viewModel.openItemView(null) }, onEdit = { viewModel.editItemFromView(item) })
    }
    s.viewingPantry?.let { item ->
        PantryViewSheet(item = item, department = s.currentDepartment(), onDismiss = { viewModel.openPantryView(null) }, onEdit = { viewModel.editPantryFromView(item) })
    }
    s.editingItem?.let { item ->
        ShoppingItemSheet(item = item, onDismiss = { viewModel.openItem(null) }, onSave = viewModel::saveItem, onDelete = viewModel::deleteItem)
    }
    s.editingPantry?.let { item ->
        PantryItemSheet(
            item = item,
            departments = s.departments,
            initialDepartmentId = s.stockDepartmentId,
            onDismiss = viewModel::closePantry,
            onSave = { edited, toId -> viewModel.savePantry(edited, fromDepartmentId = s.stockDepartmentId, toDepartmentId = toId) },
            onEaten = viewModel::askRemovePantry,
            onToShopping = { viewModel.pantryToShopping(it, removeFromPantry = true) },
        )
    }
    s.removingPantry?.let { item -> OutOfStockDialog(item = item, department = s.currentDepartment(), viewModel = viewModel) }
    if (s.confirmClear) {
        BoughtDialog(s, onConfirm = { viewModel.clearBought(it) }, onDismiss = viewModel::dismissClear)
    }
    if (s.confirmClearAll) {
        val n = s.allShoppingIds.size
        AlertDialog(
            onDismissRequest = viewModel::dismissClearAll,
            title = { Text("Очистить весь список?") },
            text = { Text("Удалим $n ${KitchenViewModel.plural(n, "позицию", "позиции", "позиций")} — и открытые, и в корзине. В историю покупок и запасы ничего не попадёт.") },
            confirmButton = { TextButton(onClick = viewModel::clearAll) { Text("Очистить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = viewModel::dismissClearAll) { Text("Отмена") } },
        )
    }
}

/** «Закончилось» в любом разделе запасов: 🛒 в Закупки или 🗑 просто удалить. */
@Composable
private fun OutOfStockDialog(item: PantryItem, department: StockDepartment, viewModel: KitchenViewModel) {
    val verb = when (department.builtinKind) { StockKind.FOOD -> "Съели или выкинули"; StockKind.MEDICINE -> "Закончилось или просрочено"; else -> "Закончилось" }
    AlertDialog(
        onDismissRequest = viewModel::dismissRemovePantry,
        title = { Text("${ShoppingCatalog.emojiFor(item.name, item.category)} ${item.name}") },
        text = { Text("$verb? Можно сразу добавить в Закупки, чтобы не забыть купить, или просто убрать из раздела «${department.title}».") },
        confirmButton = {
            TextButton(onClick = { viewModel.pantryToShopping(item, removeFromPantry = true) }) { Text("🛒 Добавить в Закупки") }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.removePantry(item) }) { Text("🗑 Просто удалить", color = MaterialTheme.colorScheme.error) }
        },
    )
}

/** «Купили N?»: убрать из списка, запомнить для подсказок и разложить по запасам (еда → Продукты, химия → Быт, лекарства → Аптечка). */
@Composable
private fun BoughtDialog(s: KitchenUiState, onConfirm: (toStock: Boolean) -> Unit, onDismiss: () -> Unit) {
    var toStock by remember { mutableStateOf(true) }
    val byKind = s.bought.groupingBy { ShoppingCatalog.stockFor(it.category.ifBlank { ShoppingCatalog.guessDepartment(it.name) }) }.eachCount()
    val where = StockKind.entries.filter { (byKind[it] ?: 0) > 0 }.joinToString(" · ") { kind ->
        val dept = s.departments.firstOrNull { it.id == kind.id }
        "${dept?.emoji ?: kind.emoji} ${dept?.title ?: kind.title} ${byKind[kind]}"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Купили ${s.bought.size} ${KitchenViewModel.plural(s.bought.size, "позицию", "позиции", "позиций")}?") },
        text = {
            Column {
                Text("Отмеченное уйдёт из списка и запомнится для подсказок.")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { toStock = !toStock }) {
                    Checkbox(checked = toStock, onCheckedChange = { toStock = it })
                    Column {
                        Text("Разложить по запасам", style = MaterialTheme.typography.bodyMedium)
                        Text(where, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(toStock) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Панель режима выбора: «Выбрано N» · выбрать всё · «Удалить выбранные (N)» · «Очистить всё» · закрыть. */
@Composable
private fun DeleteModeBar(s: KitchenUiState, viewModel: KitchenViewModel) {
    var confirm by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
        IconButton(onClick = viewModel::exitDeleteMode) { Icon(DuoIcons.FilledClose, contentDescription = "Выйти из режима выбора") }
        Text(
            if (s.selectedIds.isEmpty()) "Выберите позиции" else "Выбрано ${s.selectedIds.size}",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = viewModel::selectAll) { Icon(DuoIcons.FilledSelectAll, contentDescription = "Выбрать всё") }
        if (s.tab == KitchenTab.SHOPPING) {
            IconButton(onClick = viewModel::askClearAll) { Icon(DuoIcons.FilledDeleteSweep, contentDescription = "Очистить весь список") }
        }
        TextButton(onClick = { confirm = true }, enabled = s.selectedIds.isNotEmpty()) {
            Icon(DuoIcons.FilledDelete, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(4.dp))
            Text(if (s.selectedIds.isEmpty()) "Удалить" else "Удалить выбранные (${s.selectedIds.size})", color = MaterialTheme.colorScheme.error, maxLines = 1)
        }
    }
    if (confirm) {
        val n = s.selectedIds.size
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Удалить $n ${KitchenViewModel.plural(n, "позицию", "позиции", "позиций")}?") },
            text = { Text(if (s.tab == KitchenTab.PANTRY) "Из раздела «${s.currentDepartment().title}» — без записи в историю покупок." else "Из списка покупок — без записи в историю и запасы.") },
            confirmButton = { TextButton(onClick = { confirm = false; viewModel.deleteSelected() }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
        )
    }
}

// ---------------------------------------------------------------- Покупки

@Composable
private fun ShoppingList(s: KitchenUiState, viewModel: KitchenViewModel) {
    // Ф11: тап по чипу «⏳ N дн» — правка срока позиции.
    var expiryFor by remember { mutableStateOf<ShoppingItem?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "input", contentType = KitchenContent.INPUT) {
            OutlinedTextField(
                value = s.input,
                onValueChange = viewModel::onInput,
                label = { Text("Добавить продукт") },
                placeholder = { Text("Молоко 2, яйца 10 шт, сыр 300г…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.addFromInput() }),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // 🎤 Ф11: голосовой ввод покупок прямо в строке добавления.
                        VoiceMicIcon(
                            onText = { raw -> viewModel.addVoiceShopping(raw) },
                            onError = { viewModel.voiceError(it) },
                        )
                        if (s.input.isNotBlank()) {
                            IconButton(onClick = { viewModel.addFromInput() }) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить") }
                        } else {
                            IconButton(onClick = { viewModel.setCatalogOpen(true) }) { Icon(DuoIcons.FilledMenuBook, contentDescription = "Каталог") }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                TextButton(onClick = { viewModel.setCatalogOpen(true) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(DuoIcons.FilledMenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Каталог · ${ShoppingCatalog.allProducts.size} товаров", style = MaterialTheme.typography.labelLarge)
                }
            }
            if (s.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.suggestions.forEach { name ->
                        FilterChip(selected = false, onClick = { viewModel.addFromInput(name) }, label = { Text(name, maxLines = 1) })
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        if (s.sections.isEmpty() && s.bought.isEmpty()) {
            item(key = "empty", contentType = KitchenContent.EMPTY) {
                EmptyState(
                    emoji = DuoTheme.style.animalTheme?.emoji ?: "🧺",
                    title = "Список пуст",
                    hint = "Напишите, что купить — количество и единицы поймём сами: «молоко 2», «яйца 10 шт», «фарш 500г». Партнёр увидит список сразу.",
                )
            }
        }

        s.sections.forEach { section ->
            item(key = "dep_" + section.department.name, contentType = KitchenContent.HEADER) {
                DuoLabel("${section.department.emoji} ${section.department.name} · ${section.items.size}", modifier = Modifier.padding(top = 8.dp, bottom = 2.dp), color = DuoTheme.style.accent)
            }
            items(section.items, key = { it.id }, contentType = { KitchenContent.ITEM }) { item ->
                ShoppingRow(
                    item = item, me = s.me, partner = s.partner,
                    onToggle = { viewModel.toggle(item) }, onClick = { viewModel.openItemView(item) },
                    selecting = s.deleteMode, selected = item.id in s.selectedIds,
                    onSelect = { viewModel.toggleSelected(item.id) }, onLongClick = { viewModel.enterDeleteMode(item.id) },
                    onExpiryClick = { expiryFor = it },
                )
            }
        }

        if (s.bought.isNotEmpty()) {
            item(key = "bought_header", contentType = KitchenContent.HEADER) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                    DuoLabel("В корзине · ${s.bought.size}", modifier = Modifier.weight(1f))
                    if (!s.deleteMode) TextButton(onClick = viewModel::askClear) { Text("Купили ✓") }
                }
            }
            items(s.bought, key = { it.id }, contentType = { KitchenContent.ITEM }) { item ->
                ShoppingRow(
                    item = item, me = s.me, partner = s.partner,
                    onToggle = { viewModel.toggle(item) }, onClick = { viewModel.openItemView(item) },
                    selecting = s.deleteMode, selected = item.id in s.selectedIds,
                    onSelect = { viewModel.toggleSelected(item.id) }, onLongClick = { viewModel.enterDeleteMode(item.id) },
                    onExpiryClick = { expiryFor = it },
                )
            }
        }
    }
    expiryFor?.let { item ->
        ExpiryPickerDialog(
            item = item,
            onDismiss = { expiryFor = null },
            onPick = { days ->
                viewModel.setExpiry(item, days)
                expiryFor = null
            },
        )
    }
}

/** Ф11: правка срока позиции — быстрые чипы (как в «Сроках годности» запасов). */
@Composable
private fun ExpiryPickerDialog(item: ShoppingItem, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    val options = listOf(1 to "Завтра", 3 to "+3 дня", 7 to "+неделя", 14 to "+2 недели", 30 to "+месяц", 90 to "+3 месяца")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Срок · ${item.name}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(selected = item.expiryDays == null, onClick = { onPick(null) }, label = { Text("Без срока") })
                options.forEach { (d, label) ->
                    FilterChip(selected = item.expiryDays == d, onClick = { onPick(d) }, label = { Text(label) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
}

@Composable
private fun ShoppingRow(
    item: ShoppingItem,
    me: Member?,
    partner: Member?,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    big: Boolean = false,
    selecting: Boolean = false,
    selected: Boolean = false,
    onSelect: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    /** Ф11: тап по чипу «⏳ N дн» правит срок (null — чип без действия). */
    onExpiryClick: ((ShoppingItem) -> Unit)? = null,
) {
    val who = when {
        item.checked && item.checkedByUid.isNotBlank() -> if (item.checkedByUid == me?.uid) me else partner
        !item.checked && item.addedByUid.isNotBlank() && item.addedByUid != me?.uid -> partner
        else -> null
    }
    DuoCard(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        onClick = if (selecting) onSelect else onClick,
        onLongClick = if (selecting) null else onLongClick,
        containerColor = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentPadding = PaddingValues(start = 4.dp, end = 12.dp, top = if (big) 6.dp else 2.dp, bottom = if (big) 6.dp else 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
            if (selecting) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onSelect() },
                    colors = androidx.compose.material3.CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.secondary,
                    ),
                )
            } else {
                Checkbox(checked = item.checked, onCheckedChange = { onToggle() }, modifier = if (big) Modifier.size(56.dp) else Modifier)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                    color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.note.isNotBlank()) {
                    Text(item.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Ф11: чип срока — тап открывает быструю правку.
            item.expiryDays?.let { days ->
                Spacer(Modifier.width(6.dp))
                Text(
                    "⏳ $days дн",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(enabled = onExpiryClick != null) { onExpiryClick?.invoke(item) }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                item.quantityLabel,
                style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            if (who != null) {
                Spacer(Modifier.width(8.dp))
                DuoAvatar(name = who.displayName, avatarBase64 = who.avatarBase64Webp, colorHex = who.avatarColorHex, size = 22.dp)
            }
        }
    }
}

/** Режим «В магазине»: крупные строки по отделам, прогресс, экран не гаснет, живое уведомление. */
@Composable
private fun StoreModeScreen(s: KitchenUiState, viewModel: KitchenViewModel, contentPadding: PaddingValues) {
    BackHandler { viewModel.setStoreMode(false) }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val total = s.openCount + s.bought.size
    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Column(Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    DuoHeadline("В магазине", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (s.openCount == 0) "Всё куплено 🎉" else "Осталось ${s.openCount} из $total",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { viewModel.setStoreMode(false) }) { Icon(DuoIcons.FilledClose, contentDescription = "Выйти из режима") }
            }
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else s.bought.size.toFloat() / total },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = DuoTheme.style.accent,
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                s.sections.forEach { section ->
                    item(key = "sdep_" + section.department.name, contentType = KitchenContent.HEADER) {
                        DuoLabel("${section.department.emoji} ${section.department.name}", modifier = Modifier.padding(top = 10.dp, bottom = 2.dp), color = DuoTheme.style.accent)
                    }
                    items(section.items, key = { it.id }, contentType = { KitchenContent.ITEM }) { item ->
                        ShoppingRow(item = item, me = s.me, partner = s.partner, onToggle = { viewModel.toggle(item) }, onClick = { viewModel.toggle(item) }, big = true)
                    }
                }
                if (s.bought.isNotEmpty()) {
                    item(key = "sbought", contentType = KitchenContent.HEADER) { DuoLabel("В корзине · ${s.bought.size}", modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)) }
                    items(s.bought, key = { it.id }, contentType = { KitchenContent.ITEM }) { item ->
                        ShoppingRow(item = item, me = s.me, partner = s.partner, onToggle = { viewModel.toggle(item) }, onClick = { viewModel.toggle(item) })
                    }
                }
            }
            if (s.bought.isNotEmpty()) {
                DuoPrimaryButton(
                    text = if (s.openCount == 0) "Купили всё — закончить" else "Купили ${s.bought.size} — убрать из списка",
                    onClick = viewModel::askClear,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
    if (s.confirmClear) {
        BoughtDialog(
            s,
            onConfirm = {
                viewModel.clearBought(it)
                if (s.openCount == 0) viewModel.setStoreMode(false)
            },
            onDismiss = viewModel::dismissClear,
        )
    }
}

// ---------------------------------------------------------------- Запасы

@Composable
private fun PantryList(s: KitchenUiState, viewModel: KitchenViewModel) {
    val today = remember { LocalDate.now() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "sort", contentType = KitchenContent.HEADER) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PantrySort.entries.forEach { sort ->
                    FilterChip(
                        selected = s.pantrySort == sort,
                        onClick = { viewModel.setPantrySort(sort) },
                        label = { Text(sort.title, maxLines = 1) },
                    )
                }
            }
        }
        if (s.pantrySections.isEmpty()) {
            item(key = "empty", contentType = KitchenContent.EMPTY) {
                when (s.stockDepartmentId) {
                    "food" -> EmptyState(
                        emoji = "🍎",
                        title = "Продуктов пока нет",
                        hint = "Добавьте продукты со сроком годности — Duo напомнит «съешь меня скоро». После «Купили ✓» вся еда из Закупок попадает сюда сама.",
                    )
                    "household" -> EmptyState(
                        emoji = "🧼",
                        title = "Бытовой химии пока нет",
                        hint = "Порошок, губки, мешки для мусора, корм — всё, что лежит дома. «Закончилось» → одной кнопкой в Закупки.",
                    )
                    "meds" -> EmptyState(
                        emoji = "💊",
                        title = "Аптечка пуста",
                        hint = "Добавьте лекарства со сроком годности и пометкой «от чего» — найдёте нужное за секунду и не пропустите просрочку.",
                    )
                    else -> EmptyState(
                        emoji = s.currentDepartment().emoji,
                        title = "В отделе «${s.currentDepartment().title}» пока пусто",
                        hint = "Нажмите «+», чтобы добавить первую позицию в этот отдел.",
                    )
                }
            }
        }
        s.pantrySections.forEach { section ->
            item(key = "p_" + section.title, contentType = KitchenContent.HEADER) {
                DuoLabel(
                    "${if (section.alert) "⏳ " else ""}${section.title} · ${section.items.size}",
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    color = if (section.alert) MaterialTheme.colorScheme.error else DuoTheme.style.accent,
                )
            }
            items(section.items, key = { it.id }, contentType = { KitchenContent.ITEM }) { item ->
                PantryRow(
                    item = item, today = today, departmentId = s.stockDepartmentId,
                    onClick = { viewModel.openPantryView(item) },
                    onOut = { viewModel.askRemovePantry(item) },
                    onBump = { delta -> viewModel.bumpPantry(item, delta) },
                    selecting = s.deleteMode, selected = item.id in s.selectedIds,
                    onSelect = { viewModel.toggleSelected(item.id) }, onLongClick = { viewModel.enterDeleteMode(item.id) },
                )
            }
        }
    }
}

@Composable
private fun PantryRow(
    item: PantryItem,
    today: LocalDate,
    departmentId: String,
    onClick: () -> Unit,
    onOut: () -> Unit,
    onBump: (Double) -> Unit = {},
    selecting: Boolean = false,
    selected: Boolean = false,
    onSelect: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val exp = item.expiresOn
    val expired = exp != null && exp.isBefore(today)
    val soonDays = if (departmentId == "meds") KitchenViewModel.MEDS_SOON_DAYS else KitchenViewModel.SOON_DAYS
    val soon = exp != null && !expired && !exp.isAfter(today.plusDays(soonDays))
    DuoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (selecting) onSelect else onClick,
        onLongClick = if (selecting) null else onLongClick,
        containerColor = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentPadding = PaddingValues(start = if (selecting) 4.dp else 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selecting) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onSelect() },
                    colors = androidx.compose.material3.CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.secondary,
                    ),
                )
            } else {
                Text(ShoppingCatalog.emojiFor(item.name, item.category), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val label = buildString {
                    append(app.duo.home.data.model.formatQuantity(item.quantity, item.unit))
                    if (item.purpose.isNotBlank()) append(" · ").append(item.purpose)
                    exp?.let { append(" · ").append(KitchenViewModel.expiryLabel(it, today)) }
                    if (item.note.isNotBlank()) append(" · ").append(item.note)
                }
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = when { expired -> MaterialTheme.colorScheme.error; soon -> DuoTheme.style.accent; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!selecting) {
                // У10: степпер количества — «+/−» вместо одного «убрать полностью».
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { onBump(-ShoppingInput.step(item.unit)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(32.dp),
                    ) { Text("−", style = MaterialTheme.typography.titleMedium) }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(
                        onClick = { onBump(+ShoppingInput.step(item.unit)) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(32.dp),
                    ) { Text("+", style = MaterialTheme.typography.titleMedium) }
                }
                Spacer(Modifier.width(4.dp))
                // Любое «убрать» из запасов идёт через диалог «🛒 в Закупки / 🗑 удалить».
                TextButton(onClick = onOut) {
                    Text(
                        when {
                            expired -> "Выкинуть"
                            departmentId == "food" -> "Съели"
                            else -> "Кончилось"
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
