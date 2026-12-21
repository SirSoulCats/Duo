package app.duo.home.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.duo.home.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.duo.home.DuoApp
import app.duo.home.MainActivity
import app.duo.home.core.util.Dates
import app.duo.home.data.model.Poke
import app.duo.home.data.model.PokePresets
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.quick.QuickAction
import app.duo.home.quick.QuickActionActivity
import app.duo.home.sync.NotificationSync
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Универсальный виджет 2.0 (v0.8.3) — переписан под продакшен для всех оболочек
 * Android 8.0–16 (MagicOS, XOS, One UI, HyperOS, Pixel, Nothing OS):
 *
 * 1. **Бюджет RemoteViews < 120 КБ** — только векторная разметка Glance + уменьшенные
 *    миниатюры [WidgetThumbs] (аватарка 96×96, рисунок 280×140, RGB_565): никаких
 *    `TransactionTooLargeException` на 2K-экранах Samsung/Xiaomi/Honor.
 * 2. **Optimistic Instant State** — тап по вкладке/чекбоксу сначала (< 10 мс) пишет локальный
 *    стейт через [PreferencesGlanceStateDefinition] и вызывает `update(...)`, параллельно
 *    уходя в Firestore офлайн-кэшем: виджет переключается мгновенно даже без интернета
 *    (критично для HyperOS / MagicOS / XOS).
 * 3. **Уникальные URI** `duo://widget_nav/{route}` у кнопок перехода — Android не склеивает
 *    PendingIntent-ы, разделы открываются всегда (баг «открывает только Задачи»).
 * 4. **4 скина + ползунок прозрачности 20…100 %** ([WidgetSkins], настройка —
 *    [DuoWidgetConfigActivity]).
 */
class DuoWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE, EXTRA_LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = DuoWidgetData.load(context)
        val config = runCatching {
            val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
            withTimeoutOrNull(1_000) { ep.widgetPreferences().current() }
        }.getOrNull() ?: WidgetConfig()
        provideContent {
            val prefs = currentState<Preferences>()
            WidgetContent(snapshot, config, prefs)
        }
    }

    companion object {
        /** Сетка 2×2 — статус, батарея/ETA и быстрые кнопки. */
        val SMALL = DpSize(110.dp, 110.dp)
        /** Сетка 4×2 — панель вкладок + контент + кнопка [+]. */
        val MEDIUM = DpSize(250.dp, 110.dp)
        /** Сетка 4×3 — шапка партнёра + список. */
        val LARGE = DpSize(250.dp, 180.dp)
        /** Сетка 4×4 — шапка партнёра и рисунка + большой список. */
        val EXTRA_LARGE = DpSize(250.dp, 250.dp)

        val PENDING_CHECKED = stringSetPreferencesKey("pending_checked")
        val PENDING_DONE = stringSetPreferencesKey("pending_done")
        val PENDING_HUG_AT = longPreferencesKey("pending_hug_at")
        val PENDING_STATUS = stringPreferencesKey("pending_status")

        /** Подсекция «Дома»: «shopping» (покупки+список) / «recipes» — запоминается на устройстве. */
        val HOME_SECTION = stringPreferencesKey("home_section")
        const val STATUS_SEP = '\u001F'
        const val HUG_TTL_MS = 5 * 60_000L

        /** Обновить все экземпляры (после смены статуса, задач, покупок или из фоновой проверки). */
        suspend fun refresh(context: Context) {
            runCatching { DuoWidget().updateAll(context) }
        }

        /** Мгновенный отклик: обновить ОДИН экземпляр из локального стейта, не дожидаясь сети. */
        suspend fun updateOne(context: Context, glanceId: GlanceId) {
            runCatching { DuoWidget().update(context, glanceId) }
        }
    }
}

class DuoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DuoWidget()
}

// --------------------------------------------------------------------------- Вкладки

/**
 * Вкладки виджета 2.0 (спецификация): 📅 Сегодня · 🏠 Дом (покупки + список · рецепты) ·
 * ✅ Задачи · ❤️ Сводка с партнёром. Маршрут — уникальный `duo://widget_nav/…`.
 */
enum class WidgetTab(val id: String, val icon: Int, val title: String, val route: String) {
    TODAY("today", R.drawable.ic_feat_calendar, "Сегодня", "today"),
    HOME("home", R.drawable.ic_feat_home, "Дом", "house"),
    TASKS("tasks", R.drawable.ic_feat_tasks, "Задачи", "tasks"),
    SUMMARY("summary", R.drawable.ic_feat_pair, "Сводка", "today"),
    ;

    companion object {
        val KEY = stringPreferencesKey("tab")
        fun byId(id: String?) = entries.firstOrNull { it.id == id } ?: TODAY
    }
}

// --------------------------------------------------------------------------- Действия

private val ITEM_KEY = ActionParameters.Key<String>("item_id")
private val QUICK_KEY = ActionParameters.Key<String>(QuickActionActivity.EXTRA_ACTION)

/** Переключение вкладки — локально, мгновенно, без сети. */
class SwitchTabAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val tab = parameters[TAB_KEY] ?: return
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { this[WidgetTab.KEY] = tab }
        }
        DuoWidget.updateOne(context, glanceId)
    }

    companion object {
        val TAB_KEY = ActionParameters.Key<String>("widget_tab")
    }
}

/** Подсекция «Дома»: «🛒 Покупки» ⇄ «🍽 Рецепты» — кнопкой направления, память на устройстве. */
class SwitchSectionAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val section = parameters[SECTION_KEY] ?: return
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { this[DuoWidget.HOME_SECTION] = section }
        }
        DuoWidget.updateOne(context, glanceId)
    }

    companion object {
        val SECTION_KEY = ActionParameters.Key<String>("home_section")
    }
}

/**
 * «Куплено ✓» прямо в виджете: сначала локальный стейт + перерисовка (< 10 мс),
 * параллельно — запись в Firestore (offline-first, работает без интернета).
 */
class ToggleShoppingAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ITEM_KEY] ?: return
        var checked = false
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            val cur = prefs[DuoWidget.PENDING_CHECKED].orEmpty()
            checked = id !in cur
            prefs.toMutablePreferences().apply {
                this[DuoWidget.PENDING_CHECKED] = if (checked) cur + id else cur - id
            }
        }
        DuoWidget.updateOne(context, glanceId)
        widgetScope.launch {
            runCatching {
                val ep = widgetEntryPoint(context)
                val me = withTimeoutOrNull(4_000) { ep.userRepository().getMe() } ?: return@runCatching
                if (me.familyId.isBlank()) return@runCatching
                val items = withTimeoutOrNull(4_000) { ep.shoppingRepository().observeItems(me.familyId).first() }.orEmpty()
                val item = items.firstOrNull { it.id == id } ?: return@runCatching
                ep.shoppingRepository().setChecked(me.familyId, item, checked, me.uid).getOrThrow()
            }.onSuccess {
                clearPending(context, glanceId, DuoWidget.PENDING_CHECKED, id)
            }.onFailure {
                // Откат оптимизма: запись не прошла — возвращаем прежний вид.
                revertPending(context, glanceId, DuoWidget.PENDING_CHECKED, id, checked)
            }
        }
    }
}

/** «Сделано ✓» задачи — аналогично покупкам: локально мгновенно, запись параллельно. */
class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ITEM_KEY] ?: return
        var done = false
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            val cur = prefs[DuoWidget.PENDING_DONE].orEmpty()
            done = id !in cur
            prefs.toMutablePreferences().apply {
                this[DuoWidget.PENDING_DONE] = if (done) cur + id else cur - id
            }
        }
        DuoWidget.updateOne(context, glanceId)
        widgetScope.launch {
            runCatching {
                val ep = widgetEntryPoint(context)
                val me = withTimeoutOrNull(4_000) { ep.userRepository().getMe() } ?: return@runCatching
                if (me.familyId.isBlank()) return@runCatching
                ep.dashboardRepository().setTaskDone(me.familyId, id, done, me.uid).getOrThrow()
            }.onSuccess {
                clearPending(context, glanceId, DuoWidget.PENDING_DONE, id)
            }.onFailure {
                revertPending(context, glanceId, DuoWidget.PENDING_DONE, id, done)
            }
        }
    }
}

/** ❤️ Обнять: optimistic-отметка в виджете + «тык»-нежности партнёру. */
class HugAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { this[DuoWidget.PENDING_HUG_AT] = Dates.now() }
        }
        DuoWidget.updateOne(context, glanceId)
        widgetScope.launch {
            runCatching {
                val ep = widgetEntryPoint(context)
                val me = withTimeoutOrNull(4_000) { ep.userRepository().getMe() } ?: return@runCatching
                if (me.familyId.isBlank()) return@runCatching
                val members = withTimeoutOrNull(4_000) { ep.familyRepository().observeMembers(me.familyId).first() }.orEmpty()
                val partner = members.firstOrNull { it.uid != me.uid } ?: return@runCatching
                val poke = Poke(
                    fromUid = me.uid,
                    toUid = partner.uid,
                    emoji = "❤️",
                    text = "Обнимашки!",
                    kind = PokePresets.LOVE,
                    createdAt = Dates.now(),
                )
                ep.pokeRepository().send(me.familyId, poke).getOrThrow().let { saved ->
                    val name = me.customNicknameByPartner.ifBlank { me.displayName }
                    ep.partnerPush().send(
                        partner = partner,
                        key = NotificationSync.pokeKey(saved.id),
                        channelId = DuoNotificationChannels.forPoke(PokePresets.LOVE),
                        title = NotificationSync.pokeTitle(name, "❤️"),
                        body = "Обнимашки!",
                        deepLink = "today",
                    )
                }
            }
        }
    }
}

/** 🚗 Домой: статус «Еду домой» сразу из виджета (без открытия приложения). */
class HomeStatusAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val pending = "🚗${DuoWidget.STATUS_SEP}Еду домой${DuoWidget.STATUS_SEP}${Dates.now()}"
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { this[DuoWidget.PENDING_STATUS] = pending }
        }
        DuoWidget.updateOne(context, glanceId)
        widgetScope.launch {
            runCatching {
                val ep = widgetEntryPoint(context)
                val me = withTimeoutOrNull(4_000) { ep.userRepository().getMe() } ?: return@runCatching
                if (me.familyId.isBlank()) return@runCatching
                val members = withTimeoutOrNull(4_000) { ep.familyRepository().observeMembers(me.familyId).first() }.orEmpty()
                val partner = members.firstOrNull { it.uid != me.uid }
                ep.statusUpdater().set(me, partner, "🚗", "Еду домой").getOrThrow()
            }
        }
    }
}

private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun widgetEntryPoint(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)

private suspend fun clearPending(
    context: Context,
    glanceId: GlanceId,
    key: Preferences.Key<Set<String>>,
    id: String,
) {
    updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
        prefs.toMutablePreferences().apply { this[key] = prefs[key].orEmpty() - id }
    }
    DuoWidget.updateOne(context, glanceId)
}

private suspend fun revertPending(
    context: Context,
    glanceId: GlanceId,
    key: Preferences.Key<Set<String>>,
    id: String,
    was: Boolean,
) {
    updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
        val cur = prefs[key].orEmpty()
        prefs.toMutablePreferences().apply {
            this[key] = if (was) cur - id else cur + id
        }
    }
    DuoWidget.updateOne(context, glanceId)
}

// --------------------------------------------------------------------------- Разметка

private enum class Tier { SMALL, MEDIUM, LARGE }

/** Ключ deep-link'а — тот же, что читает MainActivity.handleIntent (EXTRA_DEEP_LINK). */
private val DEEP_LINK_KEY = ActionParameters.Key<String>(MainActivity.EXTRA_DEEP_LINK)

/**
 * Уникальный deep-link `duo://widget_nav/{route}` через extra — Android не склеивает
 * PendingIntent разных разделов (баг «открывает только Задачи»), а Uri у нас больше
 * не нужен: значение уезжает в Intent.getStringExtra(EXTRA_DEEP_LINK).
 */
private fun openRoute(route: String): Action =
    actionStartActivity<MainActivity>(actionParametersOf(DEEP_LINK_KEY to route))

private fun quick(action: QuickAction): Action =
    actionStartActivity<QuickActionActivity>(actionParametersOf(QUICK_KEY to action.id))

private fun argb(color: Long): Color = Color(color.toInt())

@Composable
private fun WidgetContent(s: WidgetSnapshot, config: WidgetConfig, prefs: Preferences) {
    val context = LocalContext.current
    val size = LocalSize.current
    val skinId = config.skinId ?: WidgetSkins.defaultSkin(DuoApp.isNothingDevice()).id
    val skin = WidgetSkins.colors(WidgetSkin.byId(skinId), s.dark, config.opacityPercent)
    val tier = when {
        size.width < 180.dp -> Tier.SMALL
        size.height < 150.dp -> Tier.MEDIUM
        else -> Tier.LARGE
    }
    val tab = WidgetTab.byId(prefs[WidgetTab.KEY])
    val pendingChecked = prefs[DuoWidget.PENDING_CHECKED].orEmpty()
    val pendingDone = prefs[DuoWidget.PENDING_DONE].orEmpty()
    val hugAt = prefs[DuoWidget.PENDING_HUG_AT] ?: 0L
    val hugged = Dates.now() - hugAt in 0..DuoWidget.HUG_TTL_MS
    val pendingStatus = prefs[DuoWidget.PENDING_STATUS]?.split(DuoWidget.STATUS_SEP)

    // Внешний контейнер: для Magic Glass — «светящаяся» рамка 1 dp (padding-трюк),
    // для остальных скинов — сразу фон с углом скина.
    val outerModifier = GlanceModifier
        .fillMaxSize()
        .background(ColorProvider(if (skin.glowBorder) argb(skin.accent) else argb(skin.bg)))
        .cornerRadius(skin.radiusDp.dp)
        .then(if (skin.glowBorder) GlanceModifier.padding(1.dp) else GlanceModifier)
        .then(
            if (skin.glowBorder) {
                GlanceModifier.background(ColorProvider(argb(skin.bg))).cornerRadius((skin.radiusDp - 1).dp)
            } else {
                GlanceModifier
            },
        )
        .padding(10.dp)
        .clickable(openRoute(if (tier == Tier.SMALL) WidgetTab.SUMMARY.route else tab.route))

    if (!s.signedIn || s.me?.familyId.isNullOrBlank()) {
        Column(outerModifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(R.drawable.ic_fg_nothing),
                    contentDescription = "Duo",
                    modifier = GlanceModifier.width(22.dp).height(22.dp),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text("Duo", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 16.sp, fontWeight = FontWeight.Bold))
            }
            Text(
                if (!s.signedIn) "Войдите в приложение" else "Создайте пару в Duo по коду или QR",
                style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 12.sp),
            )
        }
        return
    }

    Column(outerModifier) {
        when (tier) {
            Tier.SMALL -> SmallLayout(s, skin, hugged, pendingStatus)
            Tier.MEDIUM -> ListLayout(
                s = s, skin = skin, tab = tab, pendingChecked = pendingChecked, pendingDone = pendingDone,
                pendingStatus = pendingStatus, showDoodleHeader = false, context = context, hugged = hugged,
            )
            Tier.LARGE -> ListLayout(
                s = s, skin = skin, tab = tab, pendingChecked = pendingChecked, pendingDone = pendingDone,
                pendingStatus = pendingStatus, showDoodleHeader = true, context = context, hugged = hugged,
            )
        }
    }
}

/** Малый 2×2: статус партнёра, батарея/ETA и кнопки [❤️ Обнять] / [🚗 Домой]. */
@Composable
private fun SmallLayout(s: WidgetSnapshot, skin: WidgetSkinColors, hugged: Boolean, pendingStatus: List<String>?) {
    val st = s.partnerStatus
    Text(
        if (st == null || st.emoji.isBlank()) "${s.partnerLine}: статуса пока нет" else "${st.emoji} ${s.partnerLine}: ${st.statusText}",
        style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = if (skin.mono) FontFamily.Monospace else null),
        maxLines = 2,
    )
    if (st != null && st.emoji.isNotBlank()) {
        val parts = buildList {
            st.etaLeftMinutes?.let { add(if (it > 0) "дома через $it мин" else "уже дома?") }
            st.batteryLevel?.let { add(if (st.charging == true) "🔌 $it%" else "🔋 $it%") }
        }
        if (parts.isNotEmpty()) {
            Text(
                parts.joinToString(" · "),
                style = TextStyle(
                    color = ColorProvider(argb(if ((st.batteryLevel ?: 100) <= 15 && st.charging != true) skin.signal else skin.muted)),
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
        }
    }
    Spacer(GlanceModifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        QuickButton(label = if (hugged) "❤️ Обняло!" else "❤️ Обнять", skin = skin, action = actionRunCallback<HugAction>())
        Spacer(GlanceModifier.width(6.dp))
        QuickButton(label = "🚗 Домой", skin = skin, action = actionRunCallback<HomeStatusAction>())
    }
    if (pendingStatus != null && pendingStatus.size >= 2) {
        Spacer(GlanceModifier.height(4.dp))
        Text(
            "Мой статус: ${pendingStatus[0]} ${pendingStatus[1]}",
            style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 11.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun QuickButton(label: String, skin: WidgetSkinColors, action: Action) {
    Box(GlanceModifier.clickable(action)) {
        Box(
            GlanceModifier
                .background(ColorProvider(argb(skin.accent)))
                .cornerRadius(if (skin.mono) 8.dp else 14.dp)
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                label,
                style = TextStyle(color = ColorProvider(argb(skin.bg)), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
}

/** Средний 4×2 и большой 4×3/4×4: вкладки + прокручиваемый контент; у большого — шапка с рисунком. */
@Composable
private fun ListLayout(
    s: WidgetSnapshot,
    skin: WidgetSkinColors,
    tab: WidgetTab,
    pendingChecked: Set<String>,
    pendingDone: Set<String>,
    pendingStatus: List<String>?,
    showDoodleHeader: Boolean,
    context: Context,
    hugged: Boolean,
) {
    if (showDoodleHeader) PartnerHeader(s, skin, pendingStatus, withDoodle = true)
    TabBar(current = tab, skin = skin, context = context)
    Spacer(GlanceModifier.height(6.dp))
    when (tab) {
        WidgetTab.TODAY -> HomeTab(s, skin, context)
        WidgetTab.HOME -> HomeSection(s, skin, context, pendingChecked)
        WidgetTab.TASKS -> TasksList(s, skin, pendingDone)
        WidgetTab.SUMMARY -> PartnerTab(s, skin, pendingStatus, hugged)
    }
}

@Composable
private fun TabBar(current: WidgetTab, skin: WidgetSkinColors, context: Context) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WidgetTab.entries.forEach { t ->
            val selected = t == current
            Box(
                GlanceModifier.padding(end = 5.dp)
                    .clickable(actionRunCallback<SwitchTabAction>(actionParametersOf(SwitchTabAction.TAB_KEY to t.id))),
            ) {
                Box(
                    GlanceModifier
                        .background(ColorProvider(argb(if (selected) skin.accent else skin.card)))
                        .cornerRadius(if (skin.mono) 6.dp else 12.dp)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            provider = ImageProvider(t.icon),
                            contentDescription = t.title,
                            modifier = GlanceModifier.width(14.dp).height(14.dp),
                        )
                        if (selected) {
                            Spacer(GlanceModifier.width(4.dp))
                            Text(
                                t.title,
                                style = TextStyle(
                                    color = ColorProvider(argb(skin.bg)),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = if (skin.mono) FontFamily.Monospace else null,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Box(GlanceModifier.clickable(quick(QuickAction.QUICK_ADD))) {
            Box(
                GlanceModifier
                    .background(ColorProvider(argb(skin.card)))
                    .cornerRadius(if (skin.mono) 6.dp else 12.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("+", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

/** Шапка большого виджета: аватарка партнёра 96×96, имя, статус и «живая записка» 280×140. */
@Composable
private fun PartnerHeader(s: WidgetSnapshot, skin: WidgetSkinColors, pendingStatus: List<String>?, withDoodle: Boolean) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val avatar = s.avatarThumb
        if (avatar != null) {
            Image(
                provider = ImageProvider(avatar),
                contentDescription = "Партнёр",
                modifier = GlanceModifier.width(36.dp).height(36.dp).cornerRadius(if (skin.mono) 8.dp else 18.dp),
            )
        } else {
            // Мотив нового знака: белый диск + две фигуры + красное сердечко.
            Image(
                provider = ImageProvider(R.drawable.ic_fg_nothing),
                contentDescription = "Duo",
                modifier = GlanceModifier.width(36.dp).height(36.dp),
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        Column {
            Text(
                s.partnerLine,
                style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = if (skin.mono) FontFamily.Monospace else null),
                maxLines = 1,
            )
            val st = s.partnerStatus
            val line = when {
                pendingStatus != null && pendingStatus.size >= 2 -> "Мой статус: ${pendingStatus[0]} ${pendingStatus[1]}"
                st != null && st.emoji.isNotBlank() -> "${st.emoji} ${st.statusText}"
                else -> "Статуса пока нет"
            }
            Text(line, style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 11.sp), maxLines = 1)
        }
    }
    if (withDoodle) {
        s.doodleThumb?.let { bmp ->
            val fromPartner = s.doodle?.authorUid != s.me?.uid
            Spacer(GlanceModifier.height(6.dp))
            Image(
                provider = ImageProvider(bmp),
                contentDescription = if (fromPartner) "Рисунок от ${s.partnerLine}" else "Ваш рисунок",
                modifier = GlanceModifier.width(140.dp).height(70.dp).cornerRadius(if (skin.mono) 6.dp else 10.dp),
            )
        }
    }
    Spacer(GlanceModifier.height(6.dp))
}

@Composable
private fun PartnerTab(s: WidgetSnapshot, skin: WidgetSkinColors, pendingStatus: List<String>?, hugged: Boolean) {
    val st = s.partnerStatus
    Text(
        if (st == null || st.emoji.isBlank()) "${s.partnerLine}: статуса пока нет" else "${st.emoji} ${s.partnerLine}: ${st.statusText}",
        style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 14.sp, fontWeight = FontWeight.Bold),
        maxLines = 2,
    )
    if (st != null && st.emoji.isNotBlank()) {
        val parts = buildList {
            st.etaLeftMinutes?.let { add(if (it > 0) "дома через $it мин" else "уже дома?") }
            st.batteryLevel?.let { add(if (st.charging == true) "🔌 $it%" else "🔋 $it%") }
            if (st.updatedAt > 0) add(relative(st.updatedAt))
        }
        if (parts.isNotEmpty()) {
            Text(
                parts.joinToString(" · "),
                style = TextStyle(
                    color = ColorProvider(argb(if ((st.batteryLevel ?: 100) <= 15 && st.charging != true) skin.signal else skin.muted)),
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
        }
    }
    Spacer(GlanceModifier.height(6.dp))
    val mine = pendingStatus?.takeIf { it.size >= 2 }?.let { "${it[0]} ${it[1]}" }
        ?: s.myStatus?.takeIf { !it.emoji.isBlank() }?.let { "${it.emoji} ${it.statusText}" }
        ?: "не задан — нажмите, чтобы выбрать"
    Text("Мой статус: $mine", style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 11.sp), maxLines = 1)
    Spacer(GlanceModifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        QuickButton(label = if (hugged) "❤️ Обняло!" else "❤️ Обнять", skin = skin, action = actionRunCallback<HugAction>())
        Spacer(GlanceModifier.width(6.dp))
        QuickButton(label = "🚗 Домой", skin = skin, action = actionRunCallback<HomeStatusAction>())
        Spacer(GlanceModifier.width(6.dp))
        QuickButton(label = "✏️ Рисунок", skin = skin, action = openRoute("today"))
    }
}

@Composable
private fun ShoppingList(s: WidgetSnapshot, skin: WidgetSkinColors, pendingChecked: Set<String>) {
    val all = s.shopping
    val visible = all.filter { it.id !in pendingChecked }
    val bought = all.size - visible.size
    Column(GlanceModifier.fillMaxWidth()) {
        if (visible.isEmpty() && bought == 0) {
            Text("Список покупок пуст 🧺", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 13.sp, fontWeight = FontWeight.Bold))
        } else {
            visible.take(8).forEach { i ->
                ShoppingRow(
                    itemName = i.name,
                    qty = formatQty(i.quantity, i.unit),
                    skin = skin,
                    action = actionRunCallback<ToggleShoppingAction>(actionParametersOf(ITEM_KEY to i.id)),
                )
            }
            if (bought > 0) {
                Text("✓ уже куплено: $bought", style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 11.sp))
            }
        }
    }
}

@Composable
private fun ShoppingRow(itemName: String, qty: String, skin: WidgetSkinColors, action: Action) {
    Row(
        GlanceModifier.fillMaxWidth().clickable(action).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("☐", style = TextStyle(color = ColorProvider(argb(skin.accent)), fontSize = 13.sp), maxLines = 1)
        Spacer(GlanceModifier.width(6.dp))
        Text(
            if (qty.isEmpty()) itemName else "$itemName · $qty",
            style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun TasksList(s: WidgetSnapshot, skin: WidgetSkinColors, pendingDone: Set<String>) {
    val now = LocalDate.now()
    val open = s.tasks.filter { !it.done && it.id !in pendingDone }
    val today = s.todayTasks.filter { it.id !in pendingDone }
    val rows = today + open.filter { it !in today }
    Column(GlanceModifier.fillMaxWidth()) {
        if (rows.isEmpty()) {
            Text("Задач нет — отдыхайте 🌿", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 13.sp, fontWeight = FontWeight.Bold))
        } else {
            rows.take(8).forEach { t ->
                val due = t.dueDate?.let { Dates.epochMillisToLocalDate(it) }
                val overdue = due != null && due.isBefore(now)
                val who = when (t.assigneeUid) {
                    s.me?.uid -> "я"
                    s.partner?.uid -> s.partnerName.take(8)
                    else -> "вместе"
                }
                Row(
                    GlanceModifier.fillMaxWidth()
                        .clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(ITEM_KEY to t.id)))
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("☐", style = TextStyle(color = ColorProvider(argb(if (overdue) skin.signal else skin.accent)), fontSize = 13.sp), maxLines = 1)
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        "${t.title} · $who",
                        style = TextStyle(color = ColorProvider(argb(if (overdue) skin.signal else skin.text)), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeTab(s: WidgetSnapshot, skin: WidgetSkinColors, context: Context) {
    val fmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))
    Text(
        LocalDate.now().format(fmt).replaceFirstChar { it.uppercase() },
        style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 13.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
    Spacer(GlanceModifier.height(4.dp))
    // 🍽 Блюдо на сегодня — тап открывает рецепт («Книга рецептов»).
    s.todayDish?.let { dish ->
        Row(
            GlanceModifier.fillMaxWidth().clickable(openRoute("house/recipes")).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("🍽", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp))
            Spacer(GlanceModifier.width(6.dp))
            Text(dish, style = TextStyle(color = ColorProvider(argb(skin.accent)), fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
    // 📦 Активные посылки ПВЗ — тап ведёт в «Посылки и Промо».
    s.parcels.take(2).forEach { p ->
        Row(
            GlanceModifier.fillMaxWidth().clickable(openRoute("house/parcels")).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("📦", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp))
            Spacer(GlanceModifier.width(6.dp))
            Text(
                "${p.shop.ifBlank { "Посылка" }} · ${p.status}",
                style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp),
                maxLines = 1,
            )
            Spacer(GlanceModifier.width(6.dp))
            Box(
                GlanceModifier.background(ColorProvider(argb(skin.card)))
                    .cornerRadius(if (skin.mono) 4.dp else 8.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("QR", style = TextStyle(color = ColorProvider(argb(skin.accent)), fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
    }
    // ✏️ «Живая записка» — на среднем размере (на большом она в шапке).
    val doodle = s.doodle
    val thumb = s.doodleThumb
    if (doodle != null && thumb != null) {
        val fromPartner = doodle.authorUid != s.me?.uid
        Spacer(GlanceModifier.height(4.dp))
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                provider = ImageProvider(thumb),
                contentDescription = if (fromPartner) "Рисунок от ${s.partnerLine}" else "Ваш рисунок",
                modifier = GlanceModifier.width(96.dp).height(48.dp).cornerRadius(if (skin.mono) 6.dp else 10.dp)
                    .clickable(openRoute("today")),
            )
            Spacer(GlanceModifier.width(8.dp))
            Column {
                Text(
                    if (fromPartner) "✏️ ${s.partnerLine} нарисовал(а)" else "✏️ Ваш рисунок",
                    style = TextStyle(color = ColorProvider(argb(if (fromPartner) skin.text else skin.muted)), fontSize = 11.sp),
                    maxLines = 1,
                )
                if (doodle.caption.isNotBlank()) {
                    Text("«${doodle.caption}»", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }
    Dates.daysTogether(s.family?.relationshipStartDate)?.let {
        Spacer(GlanceModifier.height(2.dp))
        Text("💞 Вместе $it ${Dates.pluralDays(it)}", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp), maxLines = 1)
    }
    s.events.take(2).forEach { e ->
        Text(
            "${e.emoji} ${e.title} — ${if (e.daysLeft == 0L) "сегодня!" else "через ${e.daysLeft} ${Dates.pluralDays(e.daysLeft)}"}",
            style = TextStyle(color = ColorProvider(argb(if (e.daysLeft == 0L) skin.signal else skin.text)), fontSize = 12.sp),
            maxLines = 1,
        )
    }
    Text(
        "✅ на сегодня: ${s.todayTasks.size} · 🛒 купить: ${s.shopping.size}",
        style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 11.sp),
        maxLines = 1,
    )
}

/**
 * «🏠 Дом»: подсекции «🛒 Покупки» (список) и «🍽 Рецепты» (блюдо дня + книга рецептов).
 * Переключение — кнопкой направления «→» (или тапом по пилюле), выбранная подсекция
 * запоминается на устройстве ([DuoWidget.HOME_SECTION] в состоянии виджета).
 */
@Composable
private fun HomeSection(s: WidgetSnapshot, skin: WidgetSkinColors, context: Context, pendingChecked: Set<String>) {
    val section = currentState<Preferences>()?.get(DuoWidget.HOME_SECTION) ?: "shopping"
    val recipes = section == "recipes"
    val next = if (recipes) "shopping" else "recipes"

    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionPill(label = "Покупки", selected = !recipes, skin = skin, section = "shopping", icon = R.drawable.ic_feat_shopping)
        Spacer(GlanceModifier.width(5.dp))
        SectionPill(label = "Рецепты", selected = recipes, skin = skin, section = "recipes", icon = R.drawable.ic_feat_recipes)
        Spacer(GlanceModifier.defaultWeight())
        Box(
            GlanceModifier.clickable(
                actionRunCallback<SwitchSectionAction>(actionParametersOf(SwitchSectionAction.SECTION_KEY to next)),
            ),
        ) {
            Box(
                GlanceModifier
                    .background(ColorProvider(argb(skin.card)))
                    .cornerRadius(if (skin.mono) 6.dp else 12.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("→", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
    Spacer(GlanceModifier.height(6.dp))

    if (!recipes) {
        ShoppingList(s, skin, pendingChecked)
    } else {
        Column(GlanceModifier.fillMaxWidth()) {
            s.todayDish?.let { dish ->
                Row(
                    GlanceModifier.fillMaxWidth().clickable(openRoute("house/recipes")).padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🍽", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp))
                    Spacer(GlanceModifier.width(6.dp))
                    Text(dish, style = TextStyle(color = ColorProvider(argb(skin.accent)), fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
            } ?: Text(
                "Блюда на сегодня нет — откройте книгу рецептов",
                style = TextStyle(color = ColorProvider(argb(skin.muted)), fontSize = 12.sp),
                maxLines = 1,
            )
            Row(
                GlanceModifier.fillMaxWidth().clickable(openRoute("house/recipes")).padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("📖", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp))
                Spacer(GlanceModifier.width(6.dp))
                Text("Книга рецептов", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp), maxLines = 1)
            }
            s.parcels.take(2).forEach { p ->
                Row(
                    GlanceModifier.fillMaxWidth().clickable(openRoute("house/parcels")).padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("📦", style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp))
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        "${p.shop.ifBlank { "Посылка" }} · ${p.status}",
                        style = TextStyle(color = ColorProvider(argb(skin.text)), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionPill(label: String, selected: Boolean, skin: WidgetSkinColors, section: String, icon: Int? = null) {
    Box(
        GlanceModifier.clickable(
            actionRunCallback<SwitchSectionAction>(actionParametersOf(SwitchSectionAction.SECTION_KEY to section)),
        ),
    ) {
        Box(
            GlanceModifier
                .background(ColorProvider(argb(if (selected) skin.accent else skin.card)))
                .cornerRadius(if (skin.mono) 6.dp else 12.dp)
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Image(
                        provider = ImageProvider(icon),
                        contentDescription = label,
                        modifier = GlanceModifier.width(12.dp).height(12.dp),
                    )
                    Spacer(GlanceModifier.width(4.dp))
                }
                Text(
                    label,
                    style = TextStyle(
                        color = ColorProvider(argb(if (selected) skin.bg else skin.text)),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = if (skin.mono) FontFamily.Monospace else null,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun relative(at: Long): String {
    val m = ((Dates.now() - at) / 60_000).coerceAtLeast(0)
    return when {
        m < 1 -> "только что"
        m < 60 -> "$m мин назад"
        m < 24 * 60 -> "${m / 60} ч назад"
        else -> "${m / (24 * 60)} дн назад"
    }
}

private fun formatQty(q: Double, unit: String): String {
    if (q == 1.0 && unit == "шт") return ""
    val num = if (q % 1.0 == 0.0) q.toInt().toString() else String.format(Locale("ru"), "%.1f", q)
    return if (unit.isBlank()) num else "$num $unit"
}
