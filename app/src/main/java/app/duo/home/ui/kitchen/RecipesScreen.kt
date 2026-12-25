package app.duo.home.ui.kitchen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.input.VolumeKeyHandler
import app.duo.home.core.security.KeepScreenOn
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.DuoBase64Image
import app.duo.home.core.theme.DuoTheme
import app.duo.home.data.model.MealType
import app.duo.home.data.model.Recipe
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------- Рецепты (вкладка)

@Composable
fun RecipesList(s: RecipesUiState, viewModel: RecipesViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "search", contentType = "search") {
            // Крупный мгновенный поиск: название + теги + ингредиенты (считается в фоне с debounce 150 мс).
            OutlinedTextField(
                value = s.query,
                onValueChange = viewModel::setQuery,
                placeholder = { Text("Поиск по ${s.recipes.size.coerceAtLeast(1)} рецептам: название, тег, ингредиент") },
                textStyle = MaterialTheme.typography.titleMedium,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (s.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Очистить") }
                    } else {
                        IconButton(onClick = viewModel::askImport) { Icon(Icons.Filled.Link, contentDescription = "Импорт по ссылке") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = false, onClick = viewModel::openCatalog, label = { Text("📚 Каталог") })
                FilterChip(
                    selected = false, onClick = viewModel::surprise, label = { Text("🎲 Удиви меня") },
                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(containerColor = DuoTheme.style.accent.copy(alpha = 0.14f)),
                )
                FilterChip(selected = s.filter == RecipeFilter.Favorites, onClick = { viewModel.setFilter(RecipeFilter.Favorites) }, label = { Text("⭐ Любимые") })
                FilterChip(selected = s.filter == RecipeFilter.FromPantry, onClick = { viewModel.setFilter(RecipeFilter.FromPantry) }, label = { Text("🍎 Из продуктов дома") })
                s.availableTags.forEach { tag ->
                    FilterChip(selected = s.filter == RecipeFilter.Tag(tag), onClick = { viewModel.setFilter(RecipeFilter.Tag(tag)) }, label = { Text(tag) })
                }
            }
            if (s.availableCuisines.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("🌍", modifier = Modifier.padding(top = 10.dp))
                    s.availableCuisines.forEach { c ->
                        FilterChip(selected = s.filter == RecipeFilter.Cuisine(c), onClick = { viewModel.setFilter(RecipeFilter.Cuisine(c)) }, label = { Text(c) })
                    }
                }
            }
        }

        if (s.recipes.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                EmptyState(
                    emoji = "👩‍🍳",
                    title = "Рецептов пока нет",
                    hint = "Выберите блюда из каталога (300 проверенных рецептов кухонь мира с фото), напишите свой или вставьте ссылку с кулинарного сайта (кнопка-скрепка).",
                    actionText = "Открыть каталог",
                    onAction = viewModel::openCatalog,
                )
            }
        } else if (s.cards.isEmpty()) {
            item(key = "nothing", contentType = "empty") { EmptyState(emoji = "🔍", title = "Ничего не нашлось", hint = if (s.filter == RecipeFilter.FromPantry) "В «Продуктах дома» нет ничего из ваших рецептов. Добавьте продукты — и подскажем, что приготовить." else "Попробуйте другой запрос или снимите фильтр.") }
        }

        items(s.cards, key = { it.recipe.id }, contentType = { "recipe" }) { card ->
            RecipeRow(
                card = card,
                onClick = { viewModel.open(card.recipe) },
                onFavorite = { viewModel.toggleFavorite(card.recipe) },
                onAddToMenu = { viewModel.addToMenu(card.recipe) },
            )
        }
    }
}

/** «🎲 Удиви меня»: случайный рецепт + «Другой вариант» / «В меню» / «Ингредиенты в Закупки». */
@Composable
fun SurpriseDialog(recipe: Recipe, viewModel: RecipesViewModel) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = viewModel::closeSurprise,
        title = { Text("🎲 Как насчёт…") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = viewModel::openSurprise)) {
                    RecipeThumb(recipe, size = 72.dp, corner = 16.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(recipe.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        val meta = buildList {
                            RecipesViewModel.timeLabel(recipe.totalMinutes).takeIf { it.isNotBlank() }?.let { add("⏱ $it") }
                            add("${recipe.portions} ${KitchenViewModel.plural(recipe.portions, "порция", "порции", "порций")}")
                            add("${recipe.ingredients.size} ингр.")
                        }
                        Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(recipe.tags.take(4).joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelSmall, color = DuoTheme.style.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedButton(onClick = viewModel::surprise, modifier = Modifier.fillMaxWidth()) { Text("🔄 Другой вариант") }
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.OutlinedButton(onClick = viewModel::surpriseToMenu, modifier = Modifier.fillMaxWidth()) { Text("📅 В меню") }
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.OutlinedButton(onClick = viewModel::surpriseToShopping, modifier = Modifier.fillMaxWidth()) { Text("🛒 Ингредиенты в Закупки") }
            }
        },
        confirmButton = { TextButton(onClick = viewModel::openSurprise) { Text("Открыть рецепт") } },
        dismissButton = { TextButton(onClick = viewModel::closeSurprise) { Text("Закрыть") } },
    )
}

/** «🗑 Очистить меню»: сегодняшний день или вся неделя — одним WriteBatch. */
@Composable
fun ClearMenuDialog(s: RecipesUiState, viewModel: RecipesViewModel) {
    val today = LocalDate.now()
    val dayInWeek = s.week.any { it.date == today }
    val dayCount = s.week.firstOrNull { it.date == today }?.entries?.size ?: 0
    val weekCount = s.week.sumOf { it.entries.size }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = viewModel::dismissClearMenu,
        title = { Text("Очистить меню?") },
        text = {
            Column {
                Text("Убрать запланированные блюда: только сегодняшний день или всю показанную неделю ($weekCount ${KitchenViewModel.plural(weekCount, "ячейка", "ячейки", "ячеек")}).")
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedButton(onClick = { viewModel.clearMenuRange(today) }, enabled = dayInWeek && dayCount > 0, modifier = Modifier.fillMaxWidth()) { Text("Только сегодня ($dayCount)") }
                Spacer(Modifier.height(6.dp))
                androidx.compose.material3.OutlinedButton(onClick = { viewModel.clearMenuRange(null) }, enabled = weekCount > 0, modifier = Modifier.fillMaxWidth()) { Text("Вся неделя ($weekCount)", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = viewModel::dismissClearMenu) { Text("Отмена") } },
    )
}

@Composable
private fun RecipeRow(card: RecipeCard, onClick: () -> Unit, onFavorite: () -> Unit, onAddToMenu: () -> Unit) {
    val r = card.recipe
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RecipeThumb(r, size = 64.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = buildList {
                    RecipesViewModel.timeLabel(r.totalMinutes).takeIf { it.isNotBlank() }?.let { add("⏱ $it") }
                    add("${r.portions} ${KitchenViewModel.plural(r.portions, "порция", "порции", "порций")}")
                    // У9: «есть/нет» — ✅/❌ вместо счётчика без маркера.
                    if (r.ingredients.isNotEmpty()) {
                        val missing = r.ingredients.size - card.inPantry
                        add(if (missing == 0) "✅ всё дома" else "❌ не хватает $missing")
                    }
                    if (r.timesCooked > 0) add("готовили ×${r.timesCooked}")
                }
                Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (card.usesSoon > 0) {
                    Text("⏳ использует ${card.usesSoon} из «съешь скоро»", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                } else if (r.tags.isNotEmpty()) {
                    Text(r.tags.take(3).joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelSmall, color = DuoTheme.style.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // П.5: «📅 В меню» на всех карточках рецептов.
            IconButton(onClick = onAddToMenu) {
                Icon(
                    Icons.Filled.CalendarMonth,
                    contentDescription = "Добавить в меню",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (r.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (r.favorite) "Убрать из любимых" else "В любимые",
                    tint = if (r.favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Фото рецепта (локальное base64 → ссылка → эмодзи). */
@Composable
fun RecipeThumb(r: Recipe, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp = 14.dp) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when {
            // Своё фото (base64 WebP) — через общий асинхронный кэш, без декодирования в композиции.
            r.photoBase64Webp.isNotBlank() -> DuoBase64Image(
                base64 = r.photoBase64Webp,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                placeholder = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(r.emoji, fontSize = (size.value * 0.5f).sp) } },
            )
            r.photoUrl.isNotBlank() -> AsyncImage(model = r.photoUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Text(r.emoji, fontSize = (size.value * 0.5f).sp)
        }
    }
}

// ---------------------------------------------------------------- Меню (вкладка)

private val dayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EE, d MMM", Locale("ru"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuWeek(s: RecipesUiState, viewModel: RecipesViewModel) {
    val today = LocalDate.now()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "menu_header", contentType = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { viewModel.shiftWeek(-1) }) { Text("‹ Пред.") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (s.isCurrentWeek) "Эта неделя" else "${s.weekStart.dayOfMonth} ${monthName(s.weekStart)} – ${s.weekStart.plusDays(6).dayOfMonth} ${monthName(s.weekStart.plusDays(6))}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!s.isCurrentWeek) TextButton(onClick = { viewModel.shiftWeek(if (s.weekStart.isBefore(today)) 1 else -1) }, contentPadding = PaddingValues(0.dp)) { Text("к сегодня", style = MaterialTheme.typography.labelSmall) }
                }
                TextButton(onClick = { viewModel.shiftWeek(1) }) { Text("След. ›") }
            }
            DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = viewModel::openAutoMenu, containerColor = DuoTheme.style.accent.copy(alpha = 0.10f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("✨", fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Составить меню автоматически", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("С сегодняшнего дня на 2–3 дня вперёд, обед и ужин — сразу на несколько дней, порции с запасом", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            DuoCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Закупка на неделю", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (s.weekMissing == 0) "Для запланированного всё есть дома или уже в списке" else "Не хватает ${s.weekMissing} ${KitchenViewModel.plural(s.weekMissing, "ингредиента", "ингредиентов", "ингредиентов")} — добавим в покупки",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = viewModel::shoppingForWeek, enabled = s.weekMissing > 0) { Text("В список") }
                }
            }
            if (s.week.any { it.entries.isNotEmpty() }) {
                TextButton(onClick = viewModel::askClearMenu, modifier = Modifier.padding(top = 2.dp)) {
                    Text("🗑 Очистить меню", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(s.week, key = { it.date.toString() }, contentType = { "day" }) { day ->
            val isToday = day.date == today
            val past = day.date.isBefore(today)
            DuoCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                containerColor = if (isToday) DuoTheme.style.accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        day.date.format(dayFormatter).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else if (isToday) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurface,
                    )
                    if (isToday) Text("  · сегодня", style = MaterialTheme.typography.labelSmall, color = DuoTheme.style.accent)
                }
                Spacer(Modifier.height(6.dp))
                MealType.entries.forEach { meal ->
                    val entry = day.entries[meal]
                    val recipe = entry?.let { e -> s.recipes.firstOrNull { it.id == e.recipeId } }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { viewModel.pick(day.date, meal) }.padding(vertical = 6.dp, horizontal = 4.dp),
                    ) {
                        Text(meal.emoji, fontSize = 18.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(meal.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(60.dp))
                        if (entry == null) {
                            Text("—", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        } else {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.title.ifBlank { recipe?.title ?: "Рецепт удалён" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (entry.isLeftover) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                )
                                val sub = when {
                                    entry.isLeftover -> "♻️ " + entry.note.ifBlank { "разогреть" }
                                    entry.portions > 0 -> "🍲 " + entry.note.ifBlank { "${entry.portions} ${KitchenViewModel.plural(entry.portions, "порция", "порции", "порций")}" }
                                    entry.note.isNotBlank() -> entry.note
                                    else -> ""
                                }
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (recipe != null) {
                                Spacer(Modifier.width(6.dp))
                                Text(recipe.emoji, fontSize = 16.sp, modifier = Modifier.clickable { viewModel.open(recipe) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun monthName(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("MMM", Locale("ru"))).trimEnd('.')

// ---------------------------------------------------------------- Готовим без рук (полноэкранно)

/**
 * 👨‍🍳 «Режим готовки (Без рук)»: крупный контрастный шаг, прогресс «Шаг 2 из 6», сворачиваемый чек-лист
 * ингредиентов, таймеры в один тап из текста шага. Экран не гаснет ([KeepScreenOn]), а кнопки громкости
 * листают шаги ([VolumeKeyHandler]): «−» — следующий, «+» — предыдущий, с лёгкой вибрацией.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CookScreen(s: RecipesUiState, viewModel: RecipesViewModel, contentPadding: PaddingValues) {
    val recipe = s.cooking ?: return
    BackHandler { if (s.cookFinished) viewModel.cancelCooking() else viewModel.markCookFinished() }
    KeepScreenOn()
    VolumeKeyHandler { up -> if (!s.cookFinished) viewModel.cookStepBy(if (up) -1 else +1) }
    val steps = recipe.steps.ifEmpty { listOf("У рецепта нет шагов — готовьте по вдохновению 🙂") }
    val stepIndex = s.cookStep.coerceIn(0, steps.lastIndex)
    val step = steps[stepIndex]
    var removeUsed by remember { mutableStateOf(true) }
    var ingredientsOpen by rememberSaveable(recipe.id) { mutableStateOf(stepIndex == 0) }
    val checked = rememberSaveable(recipe.id, saver = androidx.compose.runtime.saveable.listSaver<MutableSet<Int>, Int>(save = { it.toList() }, restore = { it.toMutableSet() })) { mutableSetOf() }
    var checkedVersion by remember { mutableStateOf(0) }

    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Column(Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    DuoLabel("👨‍🍳 Режим готовки · без рук", color = DuoTheme.style.accent)
                    Text(recipe.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = viewModel::cancelCooking) { Icon(Icons.Filled.Close, contentDescription = "Выйти") }
            }

            if (s.cookFinished) {
                Spacer(Modifier.height(24.dp))
                Text("Готово! 🎉", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Отметим, что рецепт приготовили — он поднимется в подсказках меню.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { removeUsed = !removeUsed }) {
                    androidx.compose.material3.Checkbox(checked = removeUsed, onCheckedChange = { removeUsed = it })
                    Text("Убрать использованные продукты из «Продуктов дома»", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(16.dp))
                DuoPrimaryButton(text = "Приятного аппетита", onClick = { viewModel.finishCooking(removeUsed) }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { viewModel.cookStepTo(steps.lastIndex); viewModel.cancelCooking() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Не готовили, просто закрыть") }
                return@Column
            }

            // Прогресс по шагам
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                steps.indices.forEach { i ->
                    Box(
                        Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                            .background(if (i <= stepIndex) DuoTheme.style.accent else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { viewModel.cookStepTo(i) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Шаг ${stepIndex + 1} из ${steps.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = DuoTheme.style.accent, modifier = Modifier.weight(1f))
                Text("🔉 − след. · + пред.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Сворачиваемый чек-лист ингредиентов
            if (recipe.ingredients.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                DuoCard(modifier = Modifier.fillMaxWidth(), onClick = { ingredientsOpen = !ingredientsOpen }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val done = checkedVersion.let { checked.size }
                        Text("🧺 Ингредиенты · $done/${recipe.ingredients.size}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(if (ingredientsOpen) "Свернуть ▲" else "Показать ▼", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = ingredientsOpen) {
                        Column(Modifier.padding(top = 6.dp)) {
                            recipe.ingredients.forEachIndexed { i, ing ->
                                val isChecked = checkedVersion.let { i in checked }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { if (!checked.add(i)) checked.remove(i); checkedVersion++ }.padding(vertical = 6.dp),
                                ) {
                                    Text(if (isChecked) "☑" else "☐", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(34.dp))
                                    Text(
                                        ing.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        textDecoration = if (isChecked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                // Крупный контрастный текст текущего шага — читается с расстояния вытянутой руки.
                Text(step, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, lineHeight = 40.sp, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(18.dp))
                val timers = RecipesViewModel.timersIn(step)
                if (timers.isNotEmpty() && s.timer == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        timers.forEach { sec ->
                            androidx.compose.material3.Button(
                                onClick = { viewModel.startTimer(sec, RecipesViewModel.timerLabel(sec)) },
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
                                shape = RoundedCornerShape(DuoTheme.style.cardCorner),
                            ) { Text("⏱ ${RecipesViewModel.timerLabel(sec)}", style = MaterialTheme.typography.titleMedium) }
                        }
                    }
                }
                s.timer?.let { t ->
                    DuoCard(modifier = Modifier.fillMaxWidth(), containerColor = if (t.done) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (t.done) "Время вышло!" else "Таймер · ${t.label}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(RecipesViewModel.clock(t.remainingSec), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                            }
                            if (!t.done) TextButton(onClick = viewModel::pauseTimer) { Text(if (t.running) "Пауза" else "Дальше") }
                            TextButton(onClick = viewModel::stopTimer) { Text(if (t.done) "Ок" else "Сброс") }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                if (stepIndex > 0) {
                    androidx.compose.material3.OutlinedButton(onClick = { viewModel.cookStepBy(-1) }, contentPadding = PaddingValues(vertical = 16.dp), modifier = Modifier.weight(1f)) { Text("‹ Назад", style = MaterialTheme.typography.titleMedium) }
                }
                DuoPrimaryButton(
                    text = if (stepIndex >= steps.lastIndex) "Готово!" else "Следующий шаг ›",
                    onClick = { viewModel.cookStepBy(+1) },
                    modifier = Modifier.weight(2f),
                )
            }
        }
    }
}
