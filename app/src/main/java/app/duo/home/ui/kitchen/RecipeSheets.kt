package app.duo.home.ui.kitchen

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.ImageCompressor
import app.duo.home.data.model.IngredientParser
import app.duo.home.data.model.MealType
import app.duo.home.data.model.Recipe
import app.duo.home.data.model.RecipeCatalog
import app.duo.home.data.model.RecipeTags
import app.duo.home.data.model.formatQuantity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------- Карточка рецепта

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailSheet(s: RecipesUiState, viewModel: RecipesViewModel) {
    val r = s.open ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current
    var confirmDelete by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = { viewModel.open(null) }, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.Top) {
                RecipeThumb(r, size = 84.dp, corner = 18.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    val meta = buildList {
                        RecipesViewModel.timeLabel(r.totalMinutes).takeIf { it.isNotBlank() }?.let { add("⏱ $it") }
                        if (r.timesCooked > 0) add("готовили ×${r.timesCooked}")
                    }
                    if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (r.tags.isNotEmpty()) Text(r.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelSmall, color = DuoTheme.style.accent)
                }
                IconButton(onClick = { viewModel.toggleFavorite(r) }) {
                    Icon(if (r.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = "Любимое", tint = if (r.favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (r.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                // Длинное чтение ≥16sp, интерлиньяж ~1.4 (P1-4, дизайн-предложение 22.12.2026).
                Text(r.description, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))

            // Порции
            Row(verticalAlignment = Alignment.CenterVertically) {
                DuoLabel("Ингредиенты", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { viewModel.setOpenPortions(s.openPortions - 1) }, enabled = s.openPortions > 1, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("−") }
                Text("  ${s.openPortions} ${KitchenViewModel.plural(s.openPortions, "порция", "порции", "порций")}  ", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { viewModel.setOpenPortions(s.openPortions + 1) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("+") }
            }
            Spacer(Modifier.height(6.dp))
            if (s.openLines.isEmpty()) {
                Text("Ингредиенты не указаны", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            s.openLines.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        // У9 (фидбек 24.12.2026): «есть»/«нет» — ✅/❌ вместо точки/❄;
                        // в списке покупок — 🛒 (третье состояние сохраняем).
                        when {
                            line.inPantry != null -> "✅"
                            line.inShopping -> "🛒"
                            else -> "❌"
                        },
                        modifier = Modifier.width(26.dp),
                    )
                    Text(line.ingredient.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    val qty = if (line.scaledQty > 0) formatQuantity(line.scaledQty, line.ingredient.unit) else line.ingredient.unit
                    val note = line.ingredient.note
                    Text(
                        listOf(qty, note).filter { it.isNotBlank() }.joinToString(", "),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
            val missing = s.openLines.count { it.inPantry == null && !it.inShopping && !it.ingredient.note.contains("по вкусу") }
            val have = s.openLines.count { it.inPantry != null }
            if (s.openLines.isNotEmpty()) {
                Text(
                    buildString {
                        append("✅ дома $have")
                        val inShop = s.openLines.count { it.inShopping }
                        if (inShop > 0) append(" · 🛒 в списке $inShop")
                        if (missing > 0) append(" · ❌ не хватает $missing")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { viewModel.addMissingToShopping(r, s.openPortions) }, modifier = Modifier.fillMaxWidth(), enabled = s.openLines.isNotEmpty()) {
                Text(if (missing > 0) "🛒 Докупить ($missing)" else "🛒 В список", maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))
            // П.5: «📅 В меню» на всех карточках рецептов — в карточке тоже.
            OutlinedButton(onClick = { viewModel.addToMenu(r) }, modifier = Modifier.fillMaxWidth()) {
                Text("📅 В меню")
            }
            Spacer(Modifier.height(8.dp))
            // Полноэкранный пошаговый режим: экран не гаснет, шаги листаются кнопками громкости.
            DuoPrimaryButton(text = "👨‍🍳 Режим готовки (Без рук)", onClick = { viewModel.startCooking(r) }, modifier = Modifier.fillMaxWidth())
            Text("Экран не погаснет, а шаги можно листать кнопками громкости — мокрыми руками.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))

            Spacer(Modifier.height(18.dp))
            DuoLabel("Шаги")
            Spacer(Modifier.height(6.dp))
            if (r.steps.isEmpty()) Text("Шаги не описаны", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            r.steps.forEachIndexed { i, step ->
                Row(modifier = Modifier.padding(vertical = 6.dp)) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = DuoTheme.style.accent, modifier = Modifier.width(28.dp))
                    Text(step, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }

            Spacer(Modifier.height(18.dp))
            if (r.sourceUrl.startsWith(RecipeCatalog.SOURCE_PREFIX)) {
                Text("📚 Из каталога Duo · проверенный домашний рецепт", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
            } else if (r.sourceUrl.isNotBlank()) {
                Text(
                    "Источник: ${r.sourceUrl.removePrefix("https://").removePrefix("http://").take(60)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = TextDecoration.Underline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { runCatching { uriHandler.openUri(r.sourceUrl) } },
                )
                Spacer(Modifier.height(8.dp))
            }
            Row {
                TextButton(onClick = { viewModel.edit(r) }) { Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Изменить") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { confirmDelete = true }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить «${r.title}»?") },
            text = { Text("Рецепт исчезнет у обоих. Запланированные приёмы пищи с ним останутся как текст.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.delete(r) }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}

// ---------------------------------------------------------------- Редактор

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeEditorSheet(initial: Recipe, onDismiss: () -> Unit, onSave: (Recipe) -> Unit, onImport: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(initial.id) { mutableStateOf(initial.title) }
    var description by rememberSaveable(initial.id) { mutableStateOf(initial.description) }
    var portions by rememberSaveable(initial.id) { mutableStateOf(initial.portions) }
    var minutes by rememberSaveable(initial.id) { mutableStateOf(if (initial.totalMinutes > 0) initial.totalMinutes.toString() else "") }
    var tags by remember(initial.id) { mutableStateOf(initial.tags) }
    var ingredients by remember(initial.id) { mutableStateOf(initial.ingredients) }
    var steps by remember(initial.id) { mutableStateOf(initial.steps) }
    var photo by remember(initial.id) { mutableStateOf(initial.photoBase64Webp) }
    var ingredientInput by rememberSaveable { mutableStateOf("") }
    var stepInput by rememberSaveable { mutableStateOf("") }
    var customTag by rememberSaveable { mutableStateOf("") }
    var compressing by remember { mutableStateOf(false) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        compressing = true
        scope.launch {
            val bmp = ImageCompressor.loadBitmap(context, uri, maxSide = 1280)
            if (bmp != null) photo = withContext(Dispatchers.Default) { ImageCompressor.toWebpBase64(bmp, 640, 70) }
            compressing = false
        }
    }

    fun addIngredient() {
        val parsed = IngredientParser.parse(ingredientInput)
        if (parsed.name.isNotBlank()) {
            ingredients = ingredients + parsed
            ingredientInput = ""
        }
    }

    fun addStep() {
        val t = stepInput.trim()
        if (t.isNotBlank()) {
            steps = steps + t
            stepInput = ""
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding().navigationBarsPadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (initial.id.isBlank()) "Новый рецепт" else "Изменить рецепт", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (initial.id.isBlank() && initial.title.isBlank()) TextButton(onClick = onImport) { Text("📥 По ссылке") }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RecipeThumb(Recipe(title = title, photoBase64Webp = photo, photoUrl = initial.photoUrl, tags = tags), size = 72.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        TextButton(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !compressing) {
                            if (compressing) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) else Text(if (photo.isBlank()) "Добавить фото" else "Заменить фото")
                        }
                        if (photo.isNotBlank()) TextButton(onClick = { photo = "" }) { Text("Убрать фото") }
                    }
                }
                OutlinedTextField(
                    value = title, onValueChange = { title = it.take(80) }, label = { Text("Название") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = description, onValueChange = { description = it.take(400) }, label = { Text("Описание (необязательно)") }, minLines = 1, maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Text("Порций", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { portions = (portions - 1).coerceAtLeast(1) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("−") }
                        Text("  $portions  ", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { portions = (portions + 1).coerceAtMost(20) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.size(36.dp)) { Text("+") }
                    }
                    OutlinedTextField(
                        value = minutes, onValueChange = { minutes = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("Минут") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(100.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                DuoLabel("Теги")
                Spacer(Modifier.height(4.dp))
                RecipeTags.GROUPS.forEach { (group, groupTags) ->
                    Text(group, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groupTags.forEach { tag ->
                            FilterChip(selected = tag in tags, onClick = { tags = if (tag in tags) tags - tag else tags + tag }, label = { Text(tag) })
                        }
                    }
                }
                val custom = tags.filter { it !in RecipeTags.BASE }
                if (custom.isNotEmpty()) {
                    Text("Свои", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        custom.forEach { tag -> FilterChip(selected = true, onClick = { tags = tags - tag }, label = { Text(tag) }) }
                    }
                }
                OutlinedTextField(
                    value = customTag, onValueChange = { customTag = it.take(20) }, label = { Text("Свой тег") }, placeholder = { Text("Например: быстрое") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { customTag.trim().takeIf { it.isNotBlank() }?.let { tags = tags + it }; customTag = "" }),
                    trailingIcon = { if (customTag.isNotBlank()) IconButton(onClick = { tags = tags + customTag.trim(); customTag = "" }) { Icon(Icons.Filled.Add, contentDescription = "Добавить тег") } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                DuoLabel("Ингредиенты · ${ingredients.size}")
                Spacer(Modifier.height(4.dp))
            }
            items(ingredients.size, key = { "ing_$it" }, contentType = { "ingredient" }) { i ->
                val ing = ingredients[i]
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(ing.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { ingredients = ingredients.toMutableList().also { it.removeAt(i) } }) { Icon(Icons.Filled.Close, contentDescription = "Убрать", modifier = Modifier.size(18.dp)) }
                }
            }
            item {
                OutlinedTextField(
                    value = ingredientInput, onValueChange = { ingredientInput = it.take(100) },
                    label = { Text("Ингредиент") },
                    placeholder = { Text("200 г муки · Яйца 2 шт · Соль по вкусу") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addIngredient() }),
                    trailingIcon = { if (ingredientInput.isNotBlank()) IconButton(onClick = { addIngredient() }) { Icon(Icons.Filled.Add, contentDescription = "Добавить") } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                DuoLabel("Шаги · ${steps.size}")
                Spacer(Modifier.height(4.dp))
            }
            items(steps.size, key = { "step_$it" }, contentType = { "step" }) { i ->
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DuoTheme.style.accent, modifier = Modifier.width(24.dp))
                    Text(steps[i], style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), modifier = Modifier.weight(1f))
                    IconButton(onClick = { steps = steps.toMutableList().also { it.removeAt(i) } }, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.Close, contentDescription = "Убрать", modifier = Modifier.size(20.dp)) }
                }
            }
            item {
                OutlinedTextField(
                    value = stepInput, onValueChange = { stepInput = it.take(600) },
                    label = { Text("Шаг") },
                    placeholder = { Text("Что сделать на этом шаге. «10 минут» станет таймером.") }, minLines = 1, maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    trailingIcon = { if (stepInput.isNotBlank()) IconButton(onClick = { addStep() }) { Icon(Icons.Filled.Add, contentDescription = "Добавить шаг") } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                DuoPrimaryButton(
                    text = "Сохранить",
                    enabled = title.isNotBlank(),
                    onClick = {
                        // Недобавленные строки — тоже забираем
                        val ings = ingredients + listOfNotNull(IngredientParser.parse(ingredientInput).takeIf { it.name.isNotBlank() && ingredientInput.isNotBlank() })
                        val sts = steps + listOfNotNull(stepInput.trim().takeIf { it.isNotBlank() })
                        onSave(
                            initial.copy(
                                title = title.trim(), description = description.trim(), portions = portions,
                                totalMinutes = minutes.toIntOrNull() ?: 0, tags = tags, ingredients = ings, steps = sts, photoBase64Webp = photo,
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- Импорт по ссылке

@Composable
fun ImportDialog(url: String, importing: Boolean, onUrl: (String) -> Unit, onImport: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = { if (!importing) onDismiss() },
        title = { Text("Рецепт по ссылке") },
        text = {
            Column {
                Text("Вставьте ссылку с кулинарного сайта — название, ингредиенты, шаги и фото подтянем сами (schema.org/Recipe).", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = url, onValueChange = onUrl, label = { Text("Ссылка на рецепт") }, placeholder = { Text("https://…") }, singleLine = true, enabled = !importing,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onImport() }),
                    trailingIcon = {
                        if (url.isBlank()) TextButton(onClick = { clipboard.getText()?.text?.let(onUrl) }) { Text("Вставить") }
                        else IconButton(onClick = { onUrl("") }) { Icon(Icons.Filled.Close, contentDescription = "Очистить") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (importing) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Читаем страницу…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onImport, enabled = url.isNotBlank() && !importing) { Text("Импортировать") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !importing) { Text("Отмена") } },
    )
}

// ---------------------------------------------------------------- Выбор блюда в меню

private val pickFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuPickSheet(date: LocalDate, meal: MealType, s: RecipesUiState, viewModel: RecipesViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf("") }
    val current = s.week.firstOrNull { it.date == date }?.entries?.get(meal)
    val q = query.trim().lowercase()
    val present = s.recipes.flatMap { it.tags }.toSet()
    val tagChips = (listOf(meal.title) + RecipeTags.MENU_FILTERS + RecipeTags.BASE).distinct().filter { it in present }
    val list = s.recipes
        .filter { q.isBlank() || it.title.lowercase().contains(q) || it.tags.any { t -> t.lowercase().contains(q) } || it.ingredients.any { i -> i.name.lowercase().contains(q) } }
        .filter { r -> tag.isBlank() || r.tags.any { it.equals(tag, true) } }
        .sortedWith(compareByDescending<Recipe> { r -> r.tags.any { it.equals(meal.title, true) } }.thenByDescending { it.favorite }.thenBy { it.lastCookedAt ?: 0L })

    ModalBottomSheet(onDismissRequest = viewModel::closePick, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).padding(horizontal = 16.dp).imePadding().navigationBarsPadding()) {
            Text("${meal.emoji} ${meal.title}", style = MaterialTheme.typography.titleLarge)
            Text(date.format(pickFormatter).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it.take(60) },
                placeholder = { Text("Рецепт, ингредиент или текст: «Заказать суши»") }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (query.isNotBlank()) viewModel.setMenu(date, meal, null, query) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = false, onClick = { viewModel.pickRandom(date, meal) }, label = { Text("🎲 Случайный") })
                if (query.isNotBlank()) FilterChip(selected = false, onClick = { viewModel.setMenu(date, meal, null, query) }, label = { Text("✍️ Записать «${query.take(24)}»") })
                if (current != null) FilterChip(selected = false, onClick = { viewModel.clearMenu(current) }, label = { Text("Очистить") })
            }
            if (tagChips.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tagChips.forEach { t ->
                        FilterChip(selected = tag == t, onClick = { tag = if (tag == t) "" else t }, label = { Text(t) })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (s.recipes.isEmpty()) {
                Text("Рецептов пока нет — напишите блюдо текстом или добавьте рецепты во вкладке «Рецепты».", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(list, key = { it.id }, contentType = { "recipe" }) { r ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.setMenu(date, meal, r) }.padding(vertical = 6.dp),
                    ) {
                        RecipeThumb(r, size = 44.dp, corner = 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (current?.recipeId == r.id) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val meta = listOfNotNull(RecipesViewModel.timeLabel(r.totalMinutes).takeIf { it.isNotBlank() }, r.tags.take(2).joinToString(" ") { "#$it" }.takeIf { it.isNotBlank() })
                            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (r.favorite) Text("❤️", fontSize = 14.sp)
                        if (current?.recipeId == r.id) Text("  ✓", color = DuoTheme.style.accent)
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
