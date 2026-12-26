package app.duo.home.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.DuoBase64Image
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoLabel
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.DashboardSkeleton
import app.duo.home.core.designsystem.PairAvatars
import app.duo.home.core.designsystem.StatusDot
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.Dates
import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.model.CoupleDoodle
import app.duo.home.data.model.Member
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.Promocode
import app.duo.home.data.model.Task
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.aspectRatio
import app.duo.home.core.designsystem.DuoIcons

/**
 * Дашборд «Сегодня»: шапка пары, умный буфер обмена, карточки
 * партнёр/задачи/ужин/посылки/промокоды/даты/баланс, pull-to-refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onOpenTab: (HomeTab) -> Unit,
    /** Открыть раздел «Дома» по id (shopping / food / menu / dates …). */
    onOpenHouse: (String) -> Unit = { onOpenTab(HomeTab.HOUSE) },
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var dialog by remember { mutableStateOf<DashboardDialog?>(null) }

    // Буфер обмена читаем только когда окно в фокусе (иначе Android 10+ вернёт пустоту).
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(windowInfo) {
        snapshotFlow { windowInfo.isWindowFocused }.distinctUntilChanged().filter { it }.collect { viewModel.checkClipboard() }
    }
    LaunchedEffect(s.message) {
        s.message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() }
    }

    DuoScreenContainer(kind = BackgroundKind.HOME) {
        if (s.loading || s.me == null) {
            DashboardSkeleton()
            return@DuoScreenContainer
        }
        val me = s.me!!

        // Диалог «Кто выполнил?» (замечание 22.12): то же правило, что в задачах.
        s.completingTask?.let { task ->
            AlertDialog(
                onDismissRequest = viewModel::cancelComplete,
                title = { Text("Кто выполнил?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "«${task.title}»",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Назначить задачу на:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.confirmComplete(task, s.me?.uid.orEmpty()) }) {
                                Text("Мне")
                            }
                            s.partner?.let { p ->
                                Button(onClick = { viewModel.confirmComplete(task, p.uid) }) {
                                    Text(p.customNicknameByPartner.ifBlank { p.displayName }, maxLines = 1)
                                }
                            }
                            Button(onClick = { viewModel.confirmComplete(task, "") }) {
                                Text("Вместе")
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = viewModel::cancelComplete) { Text("Отмена") }
                },
            )
        }

        PullToRefreshBox(
            isRefreshing = s.refreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize().padding(contentPadding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                DashboardHeader(me = me, partner = s.partner, nickname = s.myNickname, onOpenSettings = onOpenSettings)
                Spacer(Modifier.height(20.dp))

                // --- Умный буфер обмена ---
                AnimatedVisibility(
                    visible = s.clipboard != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    s.clipboard?.let { insight ->
                        ClipboardCard(
                            insight = insight,
                            onSave = {
                                dialog = when (insight) {
                                    is SmartClipboard.Insight.Link -> DashboardDialog.SaveLink(insight)
                                    is SmartClipboard.Insight.Promo -> DashboardDialog.SavePromo(
                                        code = insight.code,
                                        shop = insight.shop,
                                        discount = insight.discount,
                                        expiresAt = insight.expiresAt,
                                    )
                                }
                            },
                            onDismiss = { viewModel.dismissClipboard() },
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                }

                val family = s.family
                var index = 0
                NotificationsOffBanner()
                if (family != null && !family.isComplete) {
                    Appear(index++) { InviteCard(family = family) }
                    Spacer(Modifier.height(16.dp))
                }

                Appear(index++) {
                    PartnerStatusCard(
                        partner = s.partner,
                        partnerStatus = s.partnerStatus,
                        myStatus = s.myStatus,
                        onPreset = { if (it.text == "Еду домой") dialog = DashboardDialog.Eta else viewModel.setMyStatus(it.emoji, it.text) },
                        onCustom = { dialog = DashboardDialog.CustomStatus },
                        onPoke = { dialog = DashboardDialog.Poke },
                    )
                }
                Spacer(Modifier.height(16.dp))

                Appear(index++) {
                    val doodle by viewModel.doodleState.collectAsStateWithLifecycle()
                    DoodleCard(
                        doodle = doodle,
                        me = me,
                        partner = s.partner,
                        onDraw = { dialog = DashboardDialog.Doodle },
                    )
                }
                Spacer(Modifier.height(16.dp))

                Appear(index++) {
                    val slice by viewModel.tasksSlice.collectAsStateWithLifecycle()
                    TasksCard(
                        tasks = slice.todayTasks,
                        overdue = slice.overdueCount,
                        total = slice.openTasksTotal,
                        me = me,
                        partner = s.partner,
                        onToggle = viewModel::toggleTask,
                        onAdd = { dialog = DashboardDialog.QuickTask },
                        onOpen = { onOpenTab(HomeTab.TASKS) },
                    )
                }
                Spacer(Modifier.height(16.dp))

                // RESEARCH §4 (conditional composition, 23.12): хвост «Главной» композится после
                // первого кадра — старт не ждёт все карточки; каскад Appear (index*60 мс) делает
                // подмену визуально неотличимой.
                var firstFrameDone by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    withFrameNanos { }
                    firstFrameDone = true
                }

                if (firstFrameDone) {
                    Appear(index++) {
                        val slice by viewModel.shoppingSlice.collectAsStateWithLifecycle()
                        ShoppingCard(open = slice.open, soon = slice.pantrySoon, onClick = { onOpenHouse("shopping") })
                    }
                    Spacer(Modifier.height(16.dp))

                    Appear(index++) {
                        val dinner by viewModel.dinnerTitle.collectAsStateWithLifecycle()
                        val parcels by viewModel.activeParcels.collectAsStateWithLifecycle()
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DinnerCard(title = dinner, modifier = Modifier.weight(1f), onClick = { onOpenHouse("menu") })
                            ParcelsCard(count = parcels.size, nearest = parcels.firstOrNull()?.shop, modifier = Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(16.dp))

                    Appear(index++) {
                        val promocodes by viewModel.activePromocodes.collectAsStateWithLifecycle()
                        PromocodesCard(
                            promocodes = promocodes,
                            onAdd = { dialog = DashboardDialog.SavePromo("") },
                            onUsed = viewModel::markPromocodeUsed,
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    Appear(index++) {
                        val events by viewModel.upcoming.collectAsStateWithLifecycle()
                        DatesCard(events = events, onAdd = { dialog = DashboardDialog.AddDate }, onOpen = { onOpenHouse("dates") })
                    }
                    Spacer(Modifier.height(16.dp))

                    Appear(index++) {
                        val slice by viewModel.financeSlice.collectAsStateWithLifecycle()
                        FinanceCard(monthTotal = slice.monthTotal, paidByMe = slice.paidByMe, paidByPartner = slice.paidByPartner, partner = s.partner, onClick = { onOpenTab(HomeTab.FINANCE) })
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) viewModel.syncBattery() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    if (dialog == DashboardDialog.Doodle) {
        val doodle by viewModel.doodleState.collectAsStateWithLifecycle()
        DoodleCanvasDialog(
            partnerName = s.partner?.let { it.customNicknameByPartner.ifBlank { it.displayName } }.orEmpty(),
            replyTo = doodle?.takeIf { it.authorUid != s.me?.uid },
            sending = s.sendingDoodle,
            onDismiss = { dialog = null },
            onSend = { bmp, caption, nothing -> viewModel.sendDoodle(bmp, caption, nothing); dialog = null },
        )
    }

    DashboardDialogs(
        dialog = dialog,
        me = s.me,
        partner = s.partner,
        onDismiss = { dialog = null },
        onStatus = { e, t -> viewModel.setMyStatus(e, t); dialog = null },
        onQuickTask = { title, uid, today -> viewModel.addQuickTask(title, uid, today); dialog = null },
        onPromo = { shop, code, discount, exp -> viewModel.savePromocode(shop, code, discount, exp); dialog = null },
        onLink = { url, cat, title -> viewModel.saveLink(url, cat, title); dialog = null },
        onDate = { title, date, yearly -> viewModel.addImportantDate(title, date, yearly); dialog = null },
        onPoke = { emoji, text, kind -> viewModel.sendPoke(emoji, text, kind); dialog = null },
        onEta = { minutes -> viewModel.setMyStatus("🚗", "Еду домой", etaMinutes = minutes); dialog = null },
    )
}

/** Появление карточки с задержкой по индексу — мягкий «каскад» при открытии (P3-14: при Reduce motion — мгновенно). */
@Composable
private fun Appear(index: Int, content: @Composable () -> Unit) {
    val reducedMotion = app.duo.home.core.effects.rememberReducedMotion()
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = state,
        enter = if (reducedMotion) {
            fadeIn(tween(0))
        } else {
            fadeIn(tween(320, delayMillis = index * 60)) + slideInVertically(tween(320, delayMillis = index * 60)) { it / 8 }
        },
        exit = fadeOut(),
    ) { content() }
}

// ---------------------------------------------------------------------------------------------
// Шапка
// ---------------------------------------------------------------------------------------------

@Composable
private fun DashboardHeader(me: Member, partner: Member?, nickname: String, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PairAvatars(
            meName = me.displayName,
            meAvatar = me.avatarBase64Webp,
            meColor = me.avatarColorHex,
            partnerName = partner?.displayName,
            partnerAvatar = partner?.avatarBase64Webp,
            partnerColor = partner?.avatarColorHex,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            DuoLabel(greeting())
            // Я — «Имя (Прозвище)», партнёр — «Прозвище (Имя)»: прозвища даёт друг другу пара в «Профиле».
            DuoHeadline(headerName(me.displayName, nickname), style = MaterialTheme.typography.headlineSmall, rows = 8, maxLines = 1)
            Text(
                buildString {
                    append(todayLabel())
                    if (partner != null) append(" · с ").append(partnerHeaderName(partner.displayName, partner.customNicknameByPartner))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOpenSettings) { Icon(DuoIcons.FilledSettings, contentDescription = "Настройки") }
    }
}

/** Формат имени в шапке для себя: `Имя (Прозвище)`; без прозвища — просто имя. */
internal fun headerName(name: String, nickname: String): String =
    if (nickname.isBlank() || nickname.equals(name, ignoreCase = true)) name else "$name ($nickname)"

/** Формат имени партнёра: `Прозвище (Имя)`; без прозвища — просто имя. */
internal fun partnerHeaderName(name: String, nickname: String): String =
    if (nickname.isBlank() || nickname.equals(name, ignoreCase = true)) name else "$nickname ($name)"

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Доброе утро"
    in 12..17 -> "Добрый день"
    in 18..22 -> "Добрый вечер"
    else -> "Доброй ночи"
}

private fun todayLabel(): String {
    val f = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru", "RU"))
    return java.time.LocalDate.now().format(f).replaceFirstChar { it.uppercase() }
}

// ---------------------------------------------------------------------------------------------
// Умный буфер обмена
// ---------------------------------------------------------------------------------------------

@Composable
private fun ClipboardCard(insight: SmartClipboard.Insight, onSave: () -> Unit, onDismiss: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (insight is SmartClipboard.Insight.Link) "🔗" else "🎟️", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (insight) {
                        is SmartClipboard.Insight.Link -> "В буфере ссылка: ${insight.host.ifBlank { "сайт" }}"
                        is SmartClipboard.Insight.Promo -> buildString {
                            append("Похоже на промокод: ${insight.code}")
                            if (insight.shop.isNotBlank()) append(" · ${insight.shop}")
                            if (insight.discount.isNotBlank()) append(" · ${insight.discount}")
                            insight.expiresAt?.let {
                                val d = java.time.Instant.ofEpochMilli(it)
                                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                                append(" · до %02d.%02d".format(d.monthValue, d.dayOfMonth))
                            }
                        }
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (insight) {
                        is SmartClipboard.Insight.Link -> "Сохранить в «${insight.category}» для нас двоих?"
                        is SmartClipboard.Insight.Promo -> "Сохранить в общие промокоды?"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
            }
            IconButton(onClick = onDismiss) { Icon(DuoIcons.FilledClose, contentDescription = "Скрыть", tint = MaterialTheme.colorScheme.onSecondaryContainer) }
        }
        TextButton(onClick = onSave, modifier = Modifier.align(Alignment.End)) { Text("Сохранить в 1 тап") }
    }
}

// ---------------------------------------------------------------------------------------------
// Карточки
// ---------------------------------------------------------------------------------------------

/**
 * Баннер «уведомления выключены»: без них не дойдут «тыки», «подпихивания» и напоминания о платежах.
 * Проверяем и разрешение (Android 13+), и глобальный выключатель приложения; перепроверяем при возврате на экран.
 */
@Composable
private fun NotificationsOffBanner() {
    val context = LocalContext.current
    fun enabled(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    var on by remember { mutableStateOf(enabled()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { on = enabled() }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) on = enabled() }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }
    if (on) return
    DuoCard(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.errorContainer) {
        CardTitle("🔕", "Уведомления выключены")
        Spacer(Modifier.height(4.dp))
        Hint("«Тыки», «подпихивания» и напоминания о платежах не дойдут. Включите уведомления Duo.")
        TextButton(
            onClick = {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    runCatching {
                        context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }
            },
            modifier = Modifier.align(Alignment.End),
        ) { Text("Включить") }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun CardTitle(emoji: String, title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(emoji, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing?.invoke()
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** D2: аватар пары в hero-карточке Главной — крупнее обычной строки. */
private const val PARTNER_AVATAR_HERO_DP = 56

@Composable
private fun PartnerStatusCard(
    partner: Member?,
    partnerStatus: PartnerStatus?,
    myStatus: PartnerStatus?,
    onPreset: (StatusPreset) -> Unit,
    onCustom: () -> Unit,
    onPoke: () -> Unit,
) {
    DuoCard(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.primaryContainer) {
        if (partner != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DuoAvatar(
                    name = partner.displayName,
                    avatarBase64 = partner.avatarBase64Webp,
                    colorHex = partner.avatarColorHex,
                    size = PARTNER_AVATAR_HERO_DP.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(active = partnerStatus != null && Dates.now() - partnerStatus.updatedAt < 6 * 60 * 60_000L)
                        Spacer(Modifier.width(6.dp))
                        Text(partnerHeaderName(partner.displayName, partner.customNicknameByPartner), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    AnimatedContent(targetState = partnerStatus, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "status") { st ->
                        if (st != null) {
                            Column {
                                Text("${st.emoji} ${st.statusText}".trim(), style = MaterialTheme.typography.bodyLarge)
                                Hint(
                                    buildString {
                                        append(agoLabel(st.updatedAt))
                                        st.batteryLevel?.let { append(if (st.charging == true) " · 🔌 $it%" else " · 🔋 $it%") }
                                        st.etaLeftMinutes?.let { left -> append(if (left > 0) " · дома через $left мин" else " · уже должен(на) быть дома") }
                                    },
                                )
                            }
                        } else {
                            Hint("Статуса пока нет — ${partner.displayName} ещё ничего не отмечал(а)")
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onPoke,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Text("👋 Тыкнуть ${partner.customNicknameByPartner.ifBlank { partner.displayName }}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(14.dp))
        } else {
            CardTitle("💞", "Партнёр")
            Spacer(Modifier.height(4.dp))
            Hint("Как только партнёр присоединится, здесь появится его статус. Свой статус можно отметить уже сейчас.")
            Spacer(Modifier.height(10.dp))
        }

        DuoLabel("Мой статус" + (myStatus?.let { ": ${it.emoji} ${it.statusText}" } ?: ""))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPresets.forEach { p ->
                val selected = myStatus?.statusText == p.text
                FilterChip(selected = selected, onClick = { onPreset(p) }, label = { Text("${p.emoji} ${p.text}", maxLines = 1) })
            }
            FilterChip(selected = false, onClick = onCustom, label = { Text("✏️ Своё…", maxLines = 1) })
        }
    }
}

/**
 * ✏️ «Живая записка»: последний рисунок пары. От партнёра — крупно с подписью и «Ответить рисунком»;
 * мой — «висит у партнёра на экране»; пока пусто — приглашение нарисовать.
 */
@Composable
private fun DoodleCard(doodle: CoupleDoodle?, me: Member, partner: Member?, onDraw: () -> Unit) {
    val partnerName = partner?.let { it.customNicknameByPartner.ifBlank { it.displayName } }?.ifBlank { "партнёра" } ?: "партнёра"
    val fromPartner = doodle != null && doodle.authorUid != me.uid
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onDraw) {
        CardTitle(
            emoji = "✏️",
            title = when {
                doodle == null -> "Живая записка"
                fromPartner -> "Рисунок от $partnerName"
                else -> "Ваш рисунок у $partnerName на экране"
            },
            trailing = { if (doodle != null) Hint(agoLabel(doodle.createdAt)) },
        )
        if (doodle != null) {
            Spacer(Modifier.height(10.dp))
            // Декодируется асинхронно через общий кэш; при повторном показе — мгновенно.
            DuoBase64Image(
                base64 = doodle.imageBase64Webp,
                contentDescription = "Рисунок ${if (fromPartner) "от $partnerName" else "для $partnerName"}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CoupleDoodle.WIDTH.toFloat() / CoupleDoodle.HEIGHT)
                    .clip(RoundedCornerShape(DuoTheme.style.smallCorner))
                    .background(if (doodle.nothingStyle) Color.Black else Color(0xFFFFF8F0)),
            )
            if (doodle.caption.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(doodle.caption, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onDraw, modifier = Modifier.fillMaxWidth()) { Text(if (fromPartner) "Ответить рисунком ✏️" else "Нарисовать новый ✏️") }
        } else {
            Spacer(Modifier.height(6.dp))
            Hint("Нарисуйте пальцем сердечко, кота или «купи хлеб» — появится у $partnerName на Главной и в виджете.")
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onDraw, modifier = Modifier.fillMaxWidth()) { Text("✏️ Оставить рисунок или записку на экране партнёра") }
        }
    }
}

private fun agoLabel(at: Long): String {
    if (at <= 0L) return "давно"
    val min = (Dates.now() - at) / 60_000L
    return when {
        min < 1 -> "только что"
        min < 60 -> "$min мин назад"
        min < 60 * 24 -> "${min / 60} ч назад"
        else -> "${min / (60 * 24)} дн. назад"
    }
}

@Composable
private fun TasksCard(
    tasks: List<Task>,
    overdue: Int,
    total: Int,
    me: Member,
    partner: Member?,
    onToggle: (Task) -> Unit,
    onAdd: () -> Unit,
    onOpen: () -> Unit,
) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        // «Один герой» (P1-2): загрузка дня — главный CTA экрана, крупнее остальных карточек.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("✅", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(8.dp))
            Text(
                "Задачи на сегодня",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AnimatedContent(targetState = tasks.size, label = "count") { n ->
                Text(if (n == 0) "" else "$n", style = MaterialTheme.typography.titleLarge, color = DuoTheme.style.accent)
            }
            IconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить задачу") }
        }
        if (tasks.isEmpty()) {
            Spacer(Modifier.height(4.dp))
            Hint(if (total == 0) "Задач нет — можно просто обниматься 🤗" else "На сегодня ничего не запланировано. Всего открытых: $total.")
        } else {
            if (overdue > 0) {
                Text("Просрочено: $overdue", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            tasks.take(4).forEach { task ->
                // Тап-цели ≥48dp (P1-3): строка-задача с чекбоксом — не меньше половины дюйма.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Checkbox(checked = task.done, onCheckedChange = { onToggle(task) })
                    Column(Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val who = when {
                            task.assigneeUid == me.uid -> "Я"
                            partner != null && task.assigneeUid == partner.uid -> partner.customNicknameByPartner.ifBlank { partner.displayName }
                            task.assigneeUid.isEmpty() -> "Вместе"
                            else -> ""
                        }
                        if (who.isNotBlank()) Hint(who)
                    }
                    if (task.priority >= 3) Text("🔥", style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (tasks.size > 4) Hint("и ещё ${tasks.size - 4}…")
        }
    }
}

@Composable
private fun ShoppingCard(open: List<app.duo.home.data.model.ShoppingItem>, soon: List<app.duo.home.data.model.PantryItem>, onClick: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        CardTitle("🛒", "Покупки") {
            if (open.isNotEmpty()) Text("${open.size}", style = MaterialTheme.typography.titleMedium, color = DuoTheme.style.accent)
        }
        Spacer(Modifier.height(6.dp))
        if (open.isEmpty()) {
            Hint("Список пуст — добавьте, что купить, и партнёр увидит сразу.")
        } else {
            Text(
                open.take(4).joinToString(" · ") { it.name } + if (open.size > 4) " · ещё ${open.size - 4}" else "",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (soon.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                "⏳ Съешь скоро: " + soon.take(3).joinToString(", ") { it.name } + if (soon.size > 3) " и ещё ${soon.size - 3}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DinnerCard(title: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    DuoCard(modifier = modifier, onClick = onClick) {
        CardTitle("🍝", "Ужин")
        Spacer(Modifier.height(6.dp))
        if (title != null) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        } else {
            Hint("Не запланирован — выберите во вкладке «Меню».")
        }
    }
}

@Composable
private fun ParcelsCard(count: Int, nearest: String?, modifier: Modifier = Modifier) {
    DuoCard(modifier = modifier) {
        CardTitle("📦", "Посылки")
        Spacer(Modifier.height(6.dp))
        if (count > 0) {
            Text("$count в пути", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            nearest?.let { Hint(it) }
        } else {
            Hint("Ничего не ждём — новые посылки придут сюда сами из СМС и уведомлений ПВЗ.")
        }
    }
}

@Composable
private fun PromocodesCard(promocodes: List<Promocode>, onAdd: () -> Unit, onUsed: (Promocode) -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth()) {
        CardTitle("🎟️", "Промокоды") {
            IconButton(onClick = onAdd) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить промокод") }
        }
        if (promocodes.isEmpty()) {
            Spacer(Modifier.height(4.dp))
            Hint("Скопируйте промокод — Duo предложит сохранить его в 1 тап.")
        } else {
            promocodes.take(3).forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${p.shop} · ${p.code}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val exp = p.expiresAt?.let { "до ${Dates.human(Dates.toIso(Dates.epochMillisToLocalDate(it)))}" }
                        Hint(listOfNotNull(p.discount.takeIf { it.isNotBlank() }, exp).joinToString(" · ").ifBlank { "без срока" })
                    }
                    TextButton(onClick = { onUsed(p) }) { Text("Использован") }
                }
            }
            if (promocodes.size > 3) Hint("и ещё ${promocodes.size - 3}…")
        }
    }
}

@Composable
private fun DatesCard(events: List<UpcomingEvent>, onAdd: () -> Unit, onOpen: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        CardTitle("📅", "Ближайшие даты") {
            IconButton(onClick = onAdd) { Icon(DuoIcons.FilledAdd, contentDescription = "Добавить дату") }
        }
        if (events.isEmpty()) {
            Spacer(Modifier.height(4.dp))
            Hint("Ничего важного в ближайшие 3 месяца. Добавьте дату рождения в профиле и дату начала отношений — они появятся здесь. Все даты — во вкладке «Дом».")
        } else {
            events.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(e.emoji, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Hint(Dates.human(Dates.toIso(e.date)))
                    }
                    Text(
                        when (e.daysLeft) {
                            0L -> "сегодня!"
                            1L -> "завтра"
                            else -> "через ${Dates.pluralDays(e.daysLeft)}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (e.daysLeft <= 1) DuoTheme.style.signal else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FinanceCard(monthTotal: Long, paidByMe: Long, paidByPartner: Long, partner: Member?, onClick: () -> Unit) {
    DuoCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        CardTitle("💸", "Финансы") { Icon(DuoIcons.FilledKeyboardArrowRight, contentDescription = null) }
        Spacer(Modifier.height(6.dp))
        if (monthTotal <= 0L) {
            Hint("Расходов в этом месяце пока нет. Записать трату или отсканировать чек — во вкладке «Финансы».")
        } else {
            Text("За месяц: ${money(monthTotal)}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            val who = partner?.customNicknameByPartner?.ifBlank { partner.displayName } ?: "партнёр"
            Hint(if (partner != null) "Платили: я ${money(paidByMe)} · $who ${money(paidByPartner)}" else "Платил(а): я ${money(paidByMe)}")
        }
    }
}

private fun money(kopecks: Long): String = app.duo.home.core.util.Money.formatKopecks(kopecks)
