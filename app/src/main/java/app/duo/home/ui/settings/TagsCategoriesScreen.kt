package app.duo.home.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoIcons
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DuoSkeleton
import app.duo.home.core.designsystem.DuoSkeletonRows
import app.duo.home.core.util.EmojiOnly
import app.duo.home.data.model.ExpenseCategories
import app.duo.home.data.model.StockDepartments
import app.duo.home.data.model.StockKind

/**
 * «Управление» (Ещё → Настройки; П.3 «Категории и теги», переименовано в У8): словарь тегов
 * задач (порядок ↑↓, переименование с миграцией задач и шаблонов, удаление) + справочник
 * категорий трат (встроенные read-only, свои: добавление/переименование с переносом истории/
 * удаление) + отделы запасов (просмотр; редактирование — отдельно, Ф3).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TagsCategoriesScreen(onBack: () -> Unit, viewModel: TagsCategoriesViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // У5: под-экран — теги задач или категории трат (разводим два смысла одного экрана).
    var section by rememberSaveable { mutableStateOf(0) }
    // У6: поиск по тегам при большом списке.
    var tagQuery by rememberSaveable { mutableStateOf("") }
    // Ф2: какая категория раскрыта до подкатегорий в разделе категорий.
    var expandedSubParent by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(s.message) {
        s.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    // Undo (У5, в стиле P1-5 в задачах): «… · Отменить» — откат последнего удаления.
    androidx.compose.runtime.LaunchedEffect(s.undoMessage) {
        s.undoMessage?.let {
            val result = snackbarHostState.showSnackbar(it, actionLabel = "Отменить")
            if (result == SnackbarResult.ActionPerformed) s.undoAction?.invoke()
            viewModel.consumeUndo()
        }
    }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { DuoHeadline("Управление", style = MaterialTheme.typography.titleLarge, rows = 8) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(DuoIcons.FilledArrowBack, contentDescription = "Назад") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            },
        ) { padding ->
            if (s.loading) {
                // Скелетон первого рендера (D1): переключатель разделов + строки.
                Column(
                    Modifier.fillMaxWidth().padding(padding).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DuoSkeleton(Modifier.fillMaxWidth().height(48.dp))
                    DuoSkeleton(Modifier.height(24.dp).width(160.dp))
                    DuoSkeletonRows(4)
                }
                return@Scaffold
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // У5: переключатель под-экранов — теги и категории больше не одна длинная лента.
                // У8: третий раздел «Отделы запасов» — всё управление в одном экране.
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Теги задач", "Категории трат", "Отделы запасов").forEachIndexed { i, title ->
                        SegmentedButton(
                            selected = section == i,
                            onClick = { section = i },
                            shape = SegmentedButtonDefaults.itemShape(index = i, count = 3),
                            label = { Text(title, maxLines = 1) },
                        )
                    }
                }
                if (section == 0) {
                // ---------------- Теги задач
                Text("Теги задач", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Порядок задаёт подсказки в редакторе задач. Переименование и удаление проходят " +
                        "по задачам и шаблонам — ничего не потеряется.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AddTagRow(onAdd = viewModel::addTag)
                // У6: строка с лупой — при большом словаре; фильтрует список, индексы
                // переупорядочивания остаются исходными (TagOps.search).
                if (s.tags.size >= 8) {
                    OutlinedTextField(
                        value = tagQuery,
                        onValueChange = { tagQuery = it },
                        label = { Text("🔍 Поиск тега") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val visibleTags = TagOps.search(s.tags, tagQuery)
                if (visibleTags.isEmpty() && s.tags.isNotEmpty()) {
                    Text(
                        "По запросу «$tagQuery» тегов нет.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                visibleTags.forEach { (index, tag) ->
                    val used = s.usedTags.entries.filter { it.key.equals(tag, true) }.sumOf { it.value }
                    TagRow(
                        tag = tag,
                        used = used,
                        isFirst = index == 0,
                        isLast = index == s.tags.lastIndex,
                        onMove = viewModel::moveTag,
                        onRename = viewModel::openRenameTag,
                        onDelete = viewModel::openDeleteTag,
                        index = index,
                    )
                }
                if (s.tags.isEmpty()) {
                    Text(
                        "Словарь пуст — в редакторе задач останутся только используемые теги.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                } // section == 0 (У5)

                if (section == 1) {
                // ---------------- Категории трат
                Text("Категории трат", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Встроенные и свои правятся одинаково: переименование (история трат и лимит " +
                        "переезжают на новое имя) и удаление из списка — траты сохраняют название. " +
                        "Шеврон у категории раскрывает её подкатегории (Ф2) — их тоже можно править.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val countFor = { name: String -> s.categoryCounts.entries.filter { it.key.equals(name, true) }.sumOf { it.value } }
                if (s.builtins.isNotEmpty()) {
                    Text("Встроенные", style = MaterialTheme.typography.titleSmall)
                    s.builtins.forEach { builtin ->
                        CategoryRow(
                            name = builtin.name,
                            emoji = builtin.emoji,
                            count = countFor(builtin.name),
                            onEdit = { viewModel.openRenameCategory(ExpenseCategories.CustomCategory(builtin.name, builtin.emoji)) },
                            onDelete = { viewModel.openDeleteCategory(ExpenseCategories.CustomCategory(builtin.name, builtin.emoji)) },
                            onToggleSubs = { expandedSubParent = if (expandedSubParent == builtin.name) null else builtin.name },
                            subsExpanded = expandedSubParent == builtin.name,
                        ) {
                            SubcategoryList(parent = builtin.name, s = s, viewModel = viewModel)
                        }
                    }
                }
                if (s.customCategories.isNotEmpty()) {
                    Text("Свои", style = MaterialTheme.typography.titleSmall)
                }
                s.customCategories.forEach { cat ->
                    CategoryRow(
                        name = cat.name,
                        emoji = cat.emoji,
                        count = countFor(cat.name),
                        onEdit = { viewModel.openRenameCategory(cat) },
                        onDelete = { viewModel.openDeleteCategory(cat) },
                        onToggleSubs = { expandedSubParent = if (expandedSubParent == cat.name) null else cat.name },
                        subsExpanded = expandedSubParent == cat.name,
                    ) {
                        SubcategoryList(parent = cat.name, s = s, viewModel = viewModel)
                    }
                }
                FilledTonalButton(
                    onClick = viewModel::openAddCategory,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(DuoIcons.FilledSell, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Своя категория")
                }
                } // section == 1 (У5)

                if (section == 2) {
                // ---------------- Отделы запасов (Ф3: редактирование + свои отделы)
                Text("Отделы запасов", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Каждый отдел — своя коллекция запасов. Встроенные отделы можно переименовать " +
                        "и сменить эмодзи; свои отделы добавляются здесь же (удалить можно только пустой). " +
                        "Купленное из Закупок после «Купили ✓» по-прежнему попадает в Продукты, Быт или Аптечку.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StockDepartments.effective(s.kitchenSettings).forEach { dept ->
                    val subtitle = when (dept.builtinKind) {
                        StockKind.FOOD -> "Еда и продукты со сроком годности"
                        StockKind.CHEMISTRY -> "Порошок, губки, мешки, корм и расходники"
                        StockKind.MEDICINE -> "Лекарства и средства от чего"
                        null -> "Свой отдел"
                    }
                    DuoCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                Text(dept.emoji, style = MaterialTheme.typography.headlineSmall)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dept.title, style = MaterialTheme.typography.titleMedium)
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { viewModel.openRenameDepartment(dept) }) {
                                Icon(DuoIcons.FilledEdit, contentDescription = "Изменить отдел")
                            }
                            if (dept.builtinKind == null) {
                                IconButton(onClick = { viewModel.openDeleteDepartment(dept) }) {
                                    Icon(DuoIcons.FilledDelete, contentDescription = "Убрать отдел")
                                }
                            }
                        }
                    }
                }
                FilledTonalButton(
                    onClick = viewModel::openAddDepartment,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(DuoIcons.FilledSell, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Свой отдел")
                }
                } // section == 2 (Ф3)
            }
        }
    }

    // ---------------- Диалоги
    s.renameTagFrom?.let { from ->
        var to by rememberSaveable(from) { mutableStateOf(from) }
        AlertDialog(
            onDismissRequest = viewModel::closeRenameTag,
            title = { Text("Переименовать тег") },
            text = {
                OutlinedTextField(
                    value = to,
                    onValueChange = { to = it },
                    label = { Text("Новый тег") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.renameTag(to) },
                    enabled = TagOps.normalize(to) != null,
                ) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = viewModel::closeRenameTag) { Text("Отмена") } },
        )
    }
    s.deleteTag?.let { tag ->
        val used = s.usedTags.entries.filter { it.key.equals(tag, true) }.sumOf { it.value }
        AlertDialog(
            onDismissRequest = viewModel::closeDeleteTag,
            title = { Text("Убрать тег?") },
            text = {
                Text(
                    if (used > 0) {
                        "«$tag» уйдёт из словаря и будет убран из $used задач и шаблонов — " +
                            "названия и сроки не пострадают, пропадёт только метка."
                    } else {
                        "«$tag» уйдёт из словаря предложений. Задач с этим тегом сейчас нет."
                    },
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmDeleteTag) { Text("Убрать") } },
            dismissButton = { TextButton(onClick = viewModel::closeDeleteTag) { Text("Отмена") } },
        )
    }
    if (s.addCategoryOpen) {
        CategoryDialog(
            title = "Своя категория",
            prefill = "",
            prefillEmoji = "💸",
            confirmText = "Добавить",
            onConfirm = viewModel::addCategory,
            onDismiss = viewModel::closeAddCategory,
        )
    }
    s.renameCategory?.let { cat ->
        CategoryDialog(
            title = "Переименовать категорию",
            prefill = cat.name,
            prefillEmoji = cat.emoji,
            confirmText = "Сохранить",
            onConfirm = viewModel::renameCategory,
            onDismiss = viewModel::closeRenameCategory,
        )
    }
    s.deleteCategory?.let { cat ->
        val count = s.categoryCounts.entries.filter { it.key.equals(cat.name, true) }.sumOf { it.value }
        AlertDialog(
            onDismissRequest = viewModel::closeDeleteCategory,
            title = { Text("Убрать категорию?") },
            text = {
                Text(
                    "«${cat.emoji} ${cat.name}» исчезнет из справочника" +
                        (if (count > 0) ", но у $count трат название сохранится (эмодзи станет 💸)." else "."),
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmDeleteCategory) { Text("Убрать") } },
            dismissButton = { TextButton(onClick = viewModel::closeDeleteCategory) { Text("Отмена") } },
        )
    }
    // Ф2: диалоги подкатегорий
    s.addSubcategoryParent?.let { parent ->
        SubcategoryNameDialog(
            title = "Своя подкатегория · $parent",
            prefill = "",
            confirmText = "Добавить",
            onConfirm = viewModel::addSubcategory,
            onDismiss = viewModel::closeAddSubcategory,
        )
    }
    s.renameSubcategory?.let { target ->
        SubcategoryNameDialog(
            title = "Переименовать подкатегорию",
            prefill = target.effectiveName,
            confirmText = "Сохранить",
            onConfirm = viewModel::renameSubcategory,
            onDismiss = viewModel::closeRenameSubcategory,
        )
    }
    s.deleteSubcategory?.let { target ->
        AlertDialog(
            onDismissRequest = viewModel::closeDeleteSubcategory,
            title = { Text(if (target.builtin) "Скрыть подкатегорию?" else "Убрать подкатегорию?") },
            text = {
                Text(
                    "«${target.effectiveName}» ${if (target.builtin) "исчезнет из списка (можно вернуть), а" else "уйдёт из справочника, а"} " +
                        "траты с ней сохранят название; лимит подкатегории снимется.",
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmDeleteSubcategory) { Text("Убрать") } },
            dismissButton = { TextButton(onClick = viewModel::closeDeleteSubcategory) { Text("Отмена") } },
        )
    }
    // Ф3: диалоги отделов запасов (CategoryDialog — имя + эмодзи, как у категорий)
    if (s.addDepartmentOpen) {
        CategoryDialog(
            title = "Свой отдел",
            prefill = "",
            prefillEmoji = "📦",
            confirmText = "Добавить",
            onConfirm = viewModel::addDepartment,
            onDismiss = viewModel::closeAddDepartment,
        )
    }
    s.renameDepartment?.let { dept ->
        CategoryDialog(
            title = "Изменить отдел",
            prefill = dept.title,
            prefillEmoji = dept.emoji,
            confirmText = "Сохранить",
            onConfirm = viewModel::saveRenamedDepartment,
            onDismiss = viewModel::closeRenameDepartment,
        )
    }
    s.deleteDepartment?.let { dept ->
        AlertDialog(
            onDismissRequest = viewModel::closeDeleteDepartment,
            title = { Text("Убрать отдел?") },
            text = {
                Text(
                    "Отдел «${dept.emoji} ${dept.title}» исчезнет из списка. Удалить можно только " +
                        "пустой отдел: если там ещё есть позиции, Duo не даст это сделать.",
                )
            },
            confirmButton = { TextButton(onClick = viewModel::confirmDeleteDepartment) { Text("Убрать") } },
            dismissButton = { TextButton(onClick = viewModel::closeDeleteDepartment) { Text("Отмена") } },
        )
    }
}

/** Строка добавления тега: поле + кнопка. */
@Composable
private fun AddTagRow(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Новый тег") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(
            onClick = {
                onAdd(text)
                text = ""
            },
            enabled = text.isNotBlank(),
        ) { Text("Добавить") }
    }
}

/** Строка тега: имя + счётчик использования + порядок (↑↓) + переименование + удаление. */
@Composable
private fun TagRow(
    tag: String,
    used: Int,
    index: Int,
    isFirst: Boolean,
    isLast: Boolean,
    onMove: (Int, Int) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    DuoCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tag, style = MaterialTheme.typography.titleMedium)
                if (used > 0) {
                    Text(
                        "в задачах: $used",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { onMove(index, -1) }, enabled = !isFirst) {
                Icon(DuoIcons.FilledKeyboardArrowUp, contentDescription = "Выше")
            }
            IconButton(onClick = { onMove(index, 1) }, enabled = !isLast) {
                Icon(DuoIcons.FilledKeyboardArrowDown, contentDescription = "Ниже")
            }
            IconButton(onClick = { onRename(tag) }) {
                Icon(DuoIcons.FilledEdit, contentDescription = "Переименовать")
            }
            IconButton(onClick = { onDelete(tag) }) {
                Icon(DuoIcons.FilledDelete, contentDescription = "Удалить")
            }
        }
    }
}

/**
 * У4: единая строка категории (встроенная или своя): эмодзи-бокс, имя, счётчик, ✎ и 🗑.
 * Ф2: шеврон раскрывает [subsContent] — список подкатегорий категории.
 */
@Composable
private fun CategoryRow(
    name: String,
    emoji: String,
    count: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleSubs: () -> Unit,
    subsExpanded: Boolean,
    subsContent: @Composable () -> Unit,
) {
    DuoCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Text(emoji, style = MaterialTheme.typography.headlineSmall)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    if (count > 0) {
                        Text(
                            "трат: $count",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onToggleSubs) {
                    Icon(
                        if (subsExpanded) DuoIcons.FilledKeyboardArrowUp else DuoIcons.FilledKeyboardArrowDown,
                        contentDescription = "Подкатегории",
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(DuoIcons.FilledEdit, contentDescription = "Переименовать")
                }
                IconButton(onClick = onDelete) {
                    Icon(DuoIcons.FilledDelete, contentDescription = "Убрать")
                }
            }
            if (subsExpanded) subsContent()
        }
    }
}

/** Ф2: список подкатегорий одной категории в Управлении: действующие, скрытые встроенные и добавление своей. */
@Composable
private fun SubcategoryList(parent: String, s: TagsCategoriesViewModel.TagsUiState, viewModel: TagsCategoriesViewModel) {
    val subs = ExpenseCategories.subcategoriesOf(parent, s.financeSettings)
    val hidden = ExpenseCategories.hiddenSubcategoriesOf(parent, s.financeSettings)
    Column(
        Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (subs.isEmpty() && hidden.isEmpty()) {
            Text(
                "Подкатегорий нет — траты будут просто в этой категории.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        subs.forEach { sub ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sub.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (sub.builtin) {
                    Text("встроенная", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    viewModel.openRenameSubcategory(TagsCategoriesViewModel.SubTarget(parent, sub.originName, sub.name, sub.builtin))
                }) {
                    Icon(DuoIcons.FilledEdit, contentDescription = "Переименовать подкатегорию", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = {
                    viewModel.openDeleteSubcategory(TagsCategoriesViewModel.SubTarget(parent, sub.originName, sub.name, sub.builtin))
                }) {
                    Icon(DuoIcons.FilledDelete, contentDescription = "Убрать подкатегорию", modifier = Modifier.size(18.dp))
                }
            }
        }
        hidden.forEach { sub ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sub.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text("скрыта", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { viewModel.restoreSubcategory(parent, sub.originName) }) {
                    Icon(DuoIcons.FilledRestartAlt, contentDescription = "Вернуть подкатегорию", modifier = Modifier.size(18.dp))
                }
            }
        }
        TextButton(onClick = { viewModel.openAddSubcategory(parent) }) {
            Text("+ Своя подкатегория")
        }
    }
}

/** Ф2: диалог имени подкатегории (добавление и переименование). */
@Composable
private fun SubcategoryNameDialog(
    title: String,
    prefill: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(prefill) { mutableStateOf(prefill) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Название подкатегории") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name) }) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Диалог категории (имя + эмодзи) — общий для добавления и переименования. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryDialog(
    title: String,
    prefill: String,
    prefillEmoji: String,
    confirmText: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(prefill) }
    var emoji by rememberSaveable { mutableStateOf(prefillEmoji) }
    val emojis = listOf(
        "🛒", "☕", "🏠", "💡", "📶", "🔁", "🚌", "💊", "💅", "👕",
        "🎬", "🎁", "🐾", "✈️", "📚", "📱", "🎮", "🛠️", "🍀", "💸",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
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
                // Свой смайлик (замечание 23.12, Б2 24.12): принимается только эмодзи —
                // текст и цифры отбрасываются при вводе, в поле не попадают.
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { emoji = EmojiOnly.filter(it).take(8) },
                    label = { Text("Свой эмодзи — вставьте любое (только эмодзи)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim(), emoji) }) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
