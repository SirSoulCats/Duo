package app.duo.home.ui.house

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoBase64Image
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoIcons
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoPrimaryButton
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DuoSkeleton
import app.duo.home.core.designsystem.DuoSkeletonRows
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.rememberBase64Bitmap
import app.duo.home.core.security.DuoBiometrics
import app.duo.home.core.security.SecureWindow
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import app.duo.home.data.model.DocumentCategories
import app.duo.home.data.model.FamilyDocument
import app.duo.home.data.model.Member
import app.duo.home.sync.NotificationSync
import app.duo.home.ui.home.DuoDatePickerDialog
import java.io.File
import java.time.LocalDate

/** 📄 Документы: сканы и номера семейных документов. Камера → FileProvider, галерея → PickMultipleVisualMedia, WebP ≤ 1024 px. */
@Composable
fun DocumentsSection(
    contentPadding: PaddingValues,
    header: @Composable (actions: @Composable RowScope.() -> Unit) -> Unit,
    viewModel: DocumentsViewModel = hiltViewModel(),
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(s.message) { s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(s.undoDocument) {
        if (s.undoDocument != null) {
            val result = snackbar.showSnackbar(
                "Документ удалён",
                actionLabel = "Отменить",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreDocument()
            } else {
                viewModel.dismissUndoDocument()
            }
        }
    }
    val today = remember { LocalDate.now() }

    // 🔒 Сейф: пока мы внутри раздела — окно FLAG_SECURE (нет превью в «недавних», скриншотов и записи экрана);
    // при выходе из раздела флаг снимается и замок защёлкивается снова.
    SecureWindow()
    DisposableEffect(Unit) { onDispose { viewModel.lock() } }
    var prompting by remember { mutableStateOf(false) }
    fun askBiometrics() {
        if (prompting) return
        prompting = true
        DuoBiometrics.authenticate(context, title = "Документы Duo", subtitle = "Подтвердите, что это вы") { ok ->
            prompting = false
            if (ok) viewModel.unlock()
        }
    }
    LaunchedEffect(s.loading, s.accessGranted) { if (!s.loading && !s.accessGranted) askBiometrics() }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                header {
                    if (s.lockAvailable) {
                        IconButton(onClick = {
                            // Выключить защиту можно только подтвердив личность; включить — сразу.
                            if (s.lockEnabled && !s.unlocked) askBiometrics()
                            else if (s.lockEnabled) DuoBiometrics.authenticate(context, "Выключить защиту Документов?", "Подтвердите, что это вы") { ok -> if (ok) viewModel.setLockEnabled(false) }
                            else viewModel.setLockEnabled(true)
                        }) {
                            Icon(
                                if (s.lockEnabled) DuoIcons.FilledLock else DuoIcons.FilledLockOpen,
                                contentDescription = if (s.lockEnabled) "Вход по отпечатку включён" else "Вход по отпечатку выключен",
                                tint = if (s.lockEnabled) DuoTheme.style.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (s.loading) {
                    // Скелетон первого рендера (D1): строка поиска + строки документов.
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DuoSkeleton(Modifier.fillMaxWidth().height(52.dp))
                        DuoSkeletonRows()
                    }
                    return@Column
                }
                if (!s.accessGranted) {
                    EmptyState(
                        emoji = "🔒",
                        title = "Документы под замком",
                        hint = "Паспорта, номера и сканы открываются по отпечатку, Face Unlock или коду блокировки телефона.",
                        actionText = "Разблокировать",
                        onAction = { askBiometrics() },
                    )
                    return@Column
                }
                OutlinedTextField(
                    value = s.query,
                    onValueChange = viewModel::setQuery,
                    placeholder = { Text("Поиск: название, номер, заметка") },
                    singleLine = true,
                    trailingIcon = { if (s.query.isNotBlank()) IconButton(onClick = { viewModel.setQuery("") }) { Icon(DuoIcons.FilledClose, contentDescription = "Очистить") } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(DocumentCategories.all, key = { it }, contentType = { "cat" }) { c ->
                        val n = s.counts[c] ?: 0
                        FilterChip(selected = s.category == c, onClick = { viewModel.setCategory(c) }, label = { Text("${DocumentCategories.emoji(c)} $c" + if (n > 0) " · $n" else "") })
                    }
                }
                if (s.all.isEmpty()) {
                    EmptyState(
                        emoji = "📄",
                        title = "Пока ни одного документа",
                        hint = "Паспорта, СНИЛС, полисы, ПТС, гарантийные талоны — сфотографируйте, и номер всегда будет под рукой у обоих.",
                        actionText = "Добавить документ",
                        onAction = { viewModel.edit(null) },
                    )
                } else if (s.groups.isEmpty()) {
                    EmptyState(
                        emoji = "🔍",
                        title = "Ничего не нашлось",
                        hint = "Попробуйте другое слово или снимите фильтр категории.",
                        secondaryActionText = "Сбросить поиск",
                        onSecondaryAction = { viewModel.setQuery(""); viewModel.setCategory(null) },
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        s.groups.forEach { (cat, docs) ->
                            item(key = "h_$cat", contentType = "header") {
                                DuoLabel("${DocumentCategories.emoji(cat)} $cat · ${docs.size}", color = DuoTheme.style.accent, modifier = Modifier.padding(top = 6.dp))
                            }
                            items(docs, key = { it.id }, contentType = { "doc" }) { d ->
                                DocumentCard(d, me = s.me, partner = s.partner, today = today, onOpen = { viewModel.view(d) }, onCopied = { viewModel.copied("Номер") })
                            }
                        }
                    }
                }
            }
            if (s.accessGranted && !s.loading) FloatingActionButton(
                onClick = { viewModel.edit(null) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (DuoTheme.style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimaryContainer,
            ) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить документ") }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }

    if (s.accessGranted) s.viewing?.let { d -> DocumentViewer(d, page = s.viewingPage, onPage = viewModel::viewPage, onDismiss = { viewModel.view(null) }, onEdit = { viewModel.edit(d) }, onCopied = { viewModel.copied("Номер") }) }
    if (s.accessGranted) s.editing?.let { d -> DocumentEditorSheet(d, s, viewModel) }
}

/** Карточка: превью первой страницы, название, владелец, номер (тап — копировать), срок. */
@Composable
private fun DocumentCard(d: FamilyDocument, me: Member?, partner: Member?, today: LocalDate, onOpen: () -> Unit, onCopied: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val expiry = DocumentsViewModel.expiryLabel(d, today)
    val expired = d.expiresOn?.isBefore(today) == true
    val soon = d.expiresOn?.let { !it.isAfter(today.plusDays(60)) } == true
    val warrantySoon = d.expiresOn?.let { !it.isAfter(today.plusDays(NotificationSync.WARRANTY_REMIND_DAYS)) } == true
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                // Превью первой страницы — из LruCache либо декодируется на IO; список при этом не фризит.
                DuoBase64Image(
                    base64 = d.pagesBase64Webp.firstOrNull(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(DocumentCategories.emoji(d.category), style = MaterialTheme.typography.headlineSmall) } },
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val owner = ownerLabel(d.ownerUid, me, partner)
                val warranty = d.category == DocumentCategories.WARRANTY && d.expiresOn != null
                val sub = listOfNotNull(owner, d.pagesBase64Webp.takeIf { it.isNotEmpty() }?.let { "${it.size} стр." }, expiry.takeIf { !warranty }).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = if (!warranty && (expired || soon)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (warranty) {
                    // Бейдж «Гарантия до …»: за 14 дней и меньше — подсветка, истёкшая — приглушённо.
                    val tone = when { expired -> MaterialTheme.colorScheme.surfaceVariant; warrantySoon -> MaterialTheme.colorScheme.errorContainer; else -> MaterialTheme.colorScheme.secondaryContainer }
                    val onTone = when { expired -> MaterialTheme.colorScheme.onSurfaceVariant; warrantySoon -> MaterialTheme.colorScheme.onErrorContainer; else -> MaterialTheme.colorScheme.onSecondaryContainer }
                    Text(
                        if (expired) "Гарантия истекла ${Dates.human(d.expiryDate)}" else "🛡 Гарантия до ${Dates.human(d.expiryDate)}" + (expiry?.takeIf { warrantySoon }?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = onTone,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(tone).padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (d.documentNumber.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(6.dp)).clickable { clipboard.setText(AnnotatedString(d.documentNumber)); onCopied() }.padding(vertical = 2.dp),
                    ) {
                        Text(DocumentsViewModel.prettyNumber(d.documentNumber), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(6.dp))
                        Icon(DuoIcons.FilledContentCopy, contentDescription = "Скопировать номер", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun ownerLabel(uid: String, me: Member?, partner: Member?): String? = when {
    uid.isBlank() -> "общий"
    me != null && uid == me.uid -> "мой"
    partner != null && uid == partner.uid -> partner.displayName.ifBlank { "партнёр" }
    else -> null
}

// ---------------------------------------------------------------- Просмотрщик

/** Заметка документа в просмотрщике (D5: читаемый кегль bodyLarge). */
@Composable
private fun DocumentNotes(notes: String) {
    Text(
        notes,
        color = Color.White.copy(alpha = 0.85f),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Полноэкранный просмотр с pinch-zoom (масштаб 1–5×, панорамирование), переключение страниц, копирование номера и «Поделиться». */
@Composable
private fun DocumentViewer(d: FamilyDocument, page: Int, onPage: (Int) -> Unit, onDismiss: () -> Unit, onEdit: () -> Unit, onCopied: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val pages = d.pagesBase64Webp
    val idx = page.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (pages.isEmpty()) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📄", style = MaterialTheme.typography.displayMedium)
                    Text("Сканов нет — только номер", color = Color.White)
                }
            } else {
                ZoomableImage(base64 = pages[idx], key = "${d.id}/$idx", modifier = Modifier.fillMaxSize())
            }
            // Шапка
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(DuoIcons.FilledClose, contentDescription = "Закрыть", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(d.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (pages.size > 1) Text("стр. ${idx + 1} из ${pages.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onEdit) { Text("Изменить", color = Color.White) }
            }
            // Низ: номер + поделиться + переключатель страниц
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(12.dp)) {
                if (d.documentNumber.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { clipboard.setText(AnnotatedString(d.documentNumber)); onCopied() }.padding(vertical = 6.dp),
                    ) {
                        Icon(DuoIcons.FilledContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(DocumentsViewModel.prettyNumber(d.documentNumber), color = Color.White, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.weight(1f))
                        Text("скопировать", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (d.notes.isNotBlank()) DocumentNotes(d.notes)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    if (pages.size > 1) {
                        TextButton(onClick = { onPage(idx - 1) }, enabled = idx > 0) { Text("‹ Пред.", color = Color.White) }
                        TextButton(onClick = { onPage(idx + 1) }, enabled = idx < pages.size - 1) { Text("След. ›", color = Color.White) }
                    }
                    Spacer(Modifier.weight(1f))
                    if (pages.isNotEmpty()) {
                        TextButton(onClick = { sharePage(context, d, idx) }) {
                            Icon(DuoIcons.FilledShare, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Поделиться изображением", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

/** Картинка с pinch-zoom: двойной тап сбрасывает масштаб. */
@Composable
private fun ZoomableImage(base64: String, key: String, modifier: Modifier = Modifier) {
    val bitmap = rememberBase64Bitmap(base64)
    var scale by remember(key) { mutableStateOf(1f) }
    var offsetX by remember(key) { mutableStateOf(0f) }
    var offsetY by remember(key) { mutableStateOf(0f) }
    Box(
        modifier
            .pointerInput(key) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    if (scale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f; offsetY = 0f
                    }
                }
            }
            .pointerInput(key) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offsetX = 0f; offsetY = 0f }) },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Страница документа",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offsetX; translationY = offsetY },
            )
        } else {
            CircularProgressIndicator(color = Color.White)
        }
    }
}

/** Сохраняем страницу в cache/share и шлём через FileProvider — без постоянных файлов на диске. */
private fun sharePage(context: Context, d: FamilyDocument, index: Int) {
    runCatching {
        val bytes = Base64.decode(d.pagesBase64Webp[index], Base64.DEFAULT)
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val safe = d.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(40).ifBlank { "document" }
        val file = File(dir, "${safe}_${index + 1}.webp").apply { writeBytes(bytes) }
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/webp"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, d.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Поделиться: ${d.title}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ---------------------------------------------------------------- Редактор

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DocumentEditorSheet(doc: FamilyDocument, s: DocumentsUiState, viewModel: DocumentsViewModel) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pickIssue by remember { mutableStateOf(false) }
    var pickExpiry by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) viewModel.addPages(listOf(uri))
        cameraUri = null
    }
    fun launchCamera() {
        val uri = newCameraUri(context)
        cameraUri = uri
        takePicture.launch(uri)
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) launchCamera() }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(DocumentsViewModel.MAX_PAGES)) { uris -> viewModel.addPages(uris) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> viewModel.addPages(uris) }
    val busy = s.compressing > 0

    ModalBottomSheet(onDismissRequest = viewModel::closeEditor, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(if (doc.id.isBlank()) "Новый документ" else "Документ", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(value = doc.title, onValueChange = { v -> viewModel.updateEditing { it.copy(title = v.take(80)) } }, label = { Text("Название") }, placeholder = { Text("Паспорт РФ, СНИЛС, ПТС, полис ОМС…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            DuoLabel("Категория")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                DocumentCategories.all.forEach { c -> FilterChip(selected = doc.category == c, onClick = { viewModel.updateEditing { it.copy(category = c) } }, label = { Text("${DocumentCategories.emoji(c)} $c") }) }
            }
            Spacer(Modifier.height(6.dp))
            DuoLabel("Чей")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = doc.ownerUid.isBlank(), onClick = { viewModel.updateEditing { it.copy(ownerUid = "") } }, label = { Text("Общий") })
                s.me?.let { m -> FilterChip(selected = doc.ownerUid == m.uid, onClick = { viewModel.updateEditing { it.copy(ownerUid = m.uid) } }, label = { Text(m.displayName.ifBlank { "Я" }) }) }
                s.partner?.let { p -> FilterChip(selected = doc.ownerUid == p.uid, onClick = { viewModel.updateEditing { it.copy(ownerUid = p.uid) } }, label = { Text(p.displayName.ifBlank { "Партнёр" }) }) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = doc.documentNumber, onValueChange = { v -> viewModel.updateEditing { it.copy(documentNumber = v.take(60)) } }, label = { Text("Серия / номер") }, placeholder = { Text("4512 123456") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickIssue = true }, modifier = Modifier.weight(1f)) { Text(doc.issueDate.takeIf { it.isNotBlank() }?.let { "Выдан ${Dates.human(it)}" } ?: "Дата выдачи", maxLines = 1) }
                OutlinedButton(onClick = { pickExpiry = true }, modifier = Modifier.weight(1f)) { Text(doc.expiryDate.takeIf { it.isNotBlank() }?.let { "До ${Dates.human(it)}" } ?: "Действует до", maxLines = 1) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = doc.notes, onValueChange = { v -> viewModel.updateEditing { it.copy(notes = v.take(500)) } }, label = { Text("Заметки") }, placeholder = { Text("Кем выдан, код подразделения, где лежит оригинал") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))

            DuoLabel("Сканы · ${doc.pagesBase64Webp.size}/${DocumentsViewModel.MAX_PAGES}" + if (busy) " · сжимаем ${s.compressing}…" else "")
            Spacer(Modifier.height(6.dp))
            if (doc.pagesBase64Webp.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(doc.pagesBase64Webp, key = { i, p -> "$i:${p.hashCode()}" }, contentType = { _, _ -> "page" }) { i, p ->
                        Box(Modifier.size(width = 84.dp, height = 112.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                            DuoBase64Image(base64 = p, contentDescription = "Страница ${i + 1}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            IconButton(
                                onClick = { viewModel.removePage(i) },
                                modifier = Modifier.align(Alignment.TopEnd),
                            ) {
                                Icon(DuoIcons.FilledClose, contentDescription = "Убрать страницу", tint = Color.White, modifier = Modifier.size(16.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)))
                            }
                            Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            val canAdd = !busy && doc.pagesBase64Webp.size < DocumentsViewModel.MAX_PAGES
            OutlinedButton(
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                    else cameraPermission.launch(Manifest.permission.CAMERA)
                },
                enabled = canAdd,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("📷 Сфотографировать документ") }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = canAdd, modifier = Modifier.weight(1f)) { Text("🖼 Из галереи", maxLines = 1) }
                OutlinedButton(onClick = { pickFiles.launch("image/*") }, enabled = canAdd, modifier = Modifier.weight(1f)) { Text("📁 Из файлов", maxLines = 1) }
            }
            Text("Фото сжимаются до WebP ≤ 1024 px и хранятся в Firestore семьи — без внешних облаков.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            DuoPrimaryButton(text = if (busy) "Подождите, сжимаем…" else "Сохранить", onClick = { viewModel.save(doc) }, enabled = !busy && doc.title.isNotBlank(), modifier = Modifier.fillMaxWidth())
            if (doc.id.isNotBlank()) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Удалить документ", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (pickIssue) DuoDatePickerDialog(initial = Dates.fromIso(doc.issueDate), onDismiss = { pickIssue = false }) { d -> viewModel.updateEditing { it.copy(issueDate = d?.let(Dates::toIso).orEmpty()) }; pickIssue = false }
    if (pickExpiry) DuoDatePickerDialog(initial = Dates.fromIso(doc.expiryDate), onDismiss = { pickExpiry = false }) { d -> viewModel.updateEditing { it.copy(expiryDate = d?.let(Dates::toIso).orEmpty()) }; pickExpiry = false }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить «${doc.title}»?") },
            text = { Text("Сканы и номер исчезнут у обоих. Отменить нельзя.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.delete(doc) }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}

/** Временный файл для камеры в cache/share (покрыт `@xml/file_paths`). */
private fun newCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val file = File(dir, "camera_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
