package app.duo.home.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.ContentScale
import androidx.glance.LocalSize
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
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.duo.home.MainActivity
import app.duo.home.core.util.Dates
import app.duo.home.quick.QuickAction
import app.duo.home.quick.QuickActionActivity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Вкладки виджета. Выбор хранится в состоянии конкретного экземпляра виджета. */
enum class WidgetTab(val id: String, val emoji: String, val title: String, val deepLink: String) {
    PARTNER("partner", "💞", "Партнёр", "today"),
    TASKS("tasks", "✅", "Задачи", "tasks"),
    SHOPPING("shopping", "🛒", "Покупки", "kitchen"),
    HOME("home", "🏠", "Сводка", "today"),
    ;

    companion object {
        val KEY = stringPreferencesKey("tab")
        fun byId(id: String?) = entries.firstOrNull { it.id == id } ?: PARTNER
    }
}

/** Цвета двух скинов: «уютный» (тёплая бумага) и «Nothing» (чёрно-белый, точечный красный). */
private class Skin(val bg: Color, val card: Color, val text: Color, val muted: Color, val accent: Color, val signal: Color, val mono: Boolean) {
    companion object {
        fun of(nothing: Boolean, dark: Boolean): Skin = when {
            nothing && dark -> Skin(Color(0xFF000000), Color(0xFF141414), Color(0xFFF4F4F4), Color(0xFF8C8C8C), Color(0xFFF4F4F4), Color(0xFFD71921), mono = true)
            nothing -> Skin(Color(0xFFF2F2F2), Color(0xFFFFFFFF), Color(0xFF111111), Color(0xFF6E6E6E), Color(0xFF111111), Color(0xFFD71921), mono = true)
            dark -> Skin(Color(0xFF221B17), Color(0xFF2F2621), Color(0xFFF5E9DD), Color(0xFFB7A595), Color(0xFFE8A878), Color(0xFFE57373), mono = false)
            else -> Skin(Color(0xFFFFF6EC), Color(0xFFFFFFFF), Color(0xFF3A2C24), Color(0xFF8B7568), Color(0xFFC9825B), Color(0xFFD9534F), mono = false)
        }
    }
}

class DuoWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = DuoWidgetData.load(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val tab = WidgetTab.byId(prefs[WidgetTab.KEY])
            WidgetContent(snapshot, tab)
        }
    }

    companion object {
        val SMALL = androidx.compose.ui.unit.DpSize(110.dp, 60.dp)
        val MEDIUM = androidx.compose.ui.unit.DpSize(250.dp, 110.dp)
        val LARGE = androidx.compose.ui.unit.DpSize(250.dp, 220.dp)

        /** Обновить все экземпляры (после смены статуса, задач, покупок или из фоновой проверки). */
        suspend fun refresh(context: Context) {
            runCatching { DuoWidget().updateAll(context) }
        }
    }
}

class DuoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DuoWidget()
}

/** Переключение вкладки по тапу на заголовок. */
class SwitchTabAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val tab = parameters[TAB] ?: return
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { this[WidgetTab.KEY] = tab }
        }
        DuoWidget().update(context, glanceId)
    }

    companion object {
        val TAB = ActionParameters.Key<String>("tab")
    }
}

private val DEEP_LINK = ActionParameters.Key<String>(MainActivity.EXTRA_DEEP_LINK)
private val QUICK = ActionParameters.Key<String>(QuickActionActivity.EXTRA_ACTION)

private fun openApp(tab: String) = actionStartActivity<MainActivity>(actionParametersOf(DEEP_LINK to tab))
private fun quick(action: QuickAction) = actionStartActivity<QuickActionActivity>(actionParametersOf(QUICK to action.id))

@Composable
private fun WidgetContent(s: WidgetSnapshot, tab: WidgetTab) {
    val skin = Skin.of(s.nothingSkin, s.dark)
    val size = LocalSize.current
    val compact = size.height < 100.dp
    GlanceTheme {
        Column(
            GlanceModifier.fillMaxSize().background(ColorProvider(skin.bg)).cornerRadius(if (skin.mono) 12.dp else 22.dp).padding(10.dp)
                .clickable(openApp(tab.deepLink)),
        ) {
            if (!s.signedIn || s.me?.familyId.isNullOrBlank()) {
                Text("Duo", style = TextStyle(color = ColorProvider(skin.text), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Text(if (!s.signedIn) "Войдите в приложение" else "Создайте пару в Duo", style = TextStyle(color = ColorProvider(skin.muted), fontSize = 12.sp))
                return@Column
            }
            TabBar(tab, skin, compact)
            Spacer(GlanceModifier.height(6.dp))
            when (tab) {
                WidgetTab.PARTNER -> PartnerTab(s, skin, compact)
                WidgetTab.TASKS -> TasksTab(s, skin, compact, size.height)
                WidgetTab.SHOPPING -> ShoppingTab(s, skin, compact, size.height)
                WidgetTab.HOME -> HomeTab(s, skin, compact)
            }
        }
    }
}

@Composable
private fun TabBar(current: WidgetTab, skin: Skin, compact: Boolean) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WidgetTab.entries.forEach { t ->
            val selected = t == current
            Box(
                GlanceModifier.padding(end = 6.dp).clickable(actionRunCallback<SwitchTabAction>(actionParametersOf(SwitchTabAction.TAB to t.id))),
            ) {
                Box(
                    GlanceModifier.background(ColorProvider(if (selected) skin.accent else skin.card)).cornerRadius(if (skin.mono) 6.dp else 12.dp).padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        if (compact || !selected) t.emoji else "${t.emoji} ${t.title}",
                        style = TextStyle(color = ColorProvider(if (selected) skin.bg else skin.text), fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFamily = if (skin.mono) FontFamily.Monospace else null),
                    )
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Box(GlanceModifier.clickable(quick(QuickAction.QUICK_ADD))) {
            Box(GlanceModifier.background(ColorProvider(skin.card)).cornerRadius(if (skin.mono) 6.dp else 12.dp).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Text("+", style = TextStyle(color = ColorProvider(skin.text), fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun Headline(text: String, skin: Skin) =
    Text(text, style = TextStyle(color = ColorProvider(skin.text), fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = if (skin.mono) FontFamily.Monospace else null), maxLines = 1)

@Composable
private fun Line(text: String, skin: Skin, muted: Boolean = false, signal: Boolean = false) =
    Text(text, style = TextStyle(color = ColorProvider(if (signal) skin.signal else if (muted) skin.muted else skin.text), fontSize = 12.sp), maxLines = 1)

@Composable
private fun PartnerTab(s: WidgetSnapshot, skin: Skin, compact: Boolean) {
    val st = s.partnerStatus
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Headline(if (st == null || st.emoji.isBlank()) "${s.partnerName}: статуса пока нет" else "${st.emoji} ${s.partnerName}: ${st.statusText}", skin)
            if (st != null && st.emoji.isNotBlank()) {
                val eta = st.etaLeftMinutes
                val parts = buildList {
                    if (eta != null) add(if (eta > 0) "дома через $eta мин" else "уже дома?")
                    st.batteryLevel?.let { add(if (st.charging == true) "🔌 $it%" else "🔋 $it%") }
                    if (st.updatedAt > 0) add(relative(st.updatedAt))
                }
                if (parts.isNotEmpty()) Line(parts.joinToString(" · "), skin, muted = true, signal = (st.batteryLevel ?: 100) <= 15 && st.charging != true)
            }
            if (!compact) {
                Spacer(GlanceModifier.height(6.dp))
                val mine = s.myStatus
                Line(if (mine == null || mine.emoji.isBlank()) "Мой статус: не задан — нажмите, чтобы выбрать" else "Мой статус: ${mine.emoji} ${mine.statusText}", skin, muted = true)
            }
        }
        if (!compact) {
            Box(GlanceModifier.padding(start = 6.dp).clickable(quick(QuickAction.STATUS))) {
                Box(GlanceModifier.background(ColorProvider(skin.accent)).cornerRadius(if (skin.mono) 8.dp else 14.dp).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("Статус", style = TextStyle(color = ColorProvider(skin.bg), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun TasksTab(s: WidgetSnapshot, skin: Skin, compact: Boolean, height: androidx.compose.ui.unit.Dp) {
    val open = s.tasks.filter { !it.done }
    val today = s.todayTasks
    Headline(if (open.isEmpty()) "Задач нет — отдыхайте 🌿" else "Задачи: ${open.size}${if (today.isNotEmpty()) " · сегодня ${today.size}" else ""}", skin)
    if (compact) return
    val rows = ((height - 60.dp) / 18.dp).toInt().coerceIn(1, 8)
    val now = LocalDate.now()
    (today + open.filter { it !in today }).take(rows).forEach { t ->
        val due = t.dueDate?.let { Dates.epochMillisToLocalDate(it) }
        val overdue = due != null && due.isBefore(now)
        val who = when (t.assigneeUid) { s.me?.uid -> "я" ; s.partner?.uid -> s.partnerName.take(8); else -> "вместе" }
        Line("${if (overdue) "⚠️" else "○"} ${t.title} · $who", skin, signal = overdue)
    }
}

@Composable
private fun ShoppingTab(s: WidgetSnapshot, skin: Skin, compact: Boolean, height: androidx.compose.ui.unit.Dp) {
    val items = s.shopping
    Headline(if (items.isEmpty()) "Список покупок пуст 🧺" else "Купить: ${items.size}", skin)
    if (compact) return
    val rows = ((height - 60.dp) / 18.dp).toInt().coerceIn(1, 8)
    items.take(rows).forEach { i ->
        val qty = if (i.quantity != 1.0 || i.unit != "шт") " · ${formatQty(i.quantity)} ${i.unit}" else ""
        Line("• ${i.name}$qty", skin)
    }
    if (items.size > rows) Line("ещё ${items.size - rows}…", skin, muted = true)
}

@Composable
private fun HomeTab(s: WidgetSnapshot, skin: Skin, compact: Boolean) {
    val fmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))
    Headline(LocalDate.now().format(fmt).replaceFirstChar { it.uppercase() }, skin)
    if (compact) return
    // ✏️ Живая записка: рисунок партнёра прямо на рабочем столе (свой — тоже, с пометкой).
    val doodle = s.doodle
    val bmp = s.doodleBitmap
    if (doodle != null && bmp != null) {
        val fromPartner = doodle.authorUid != s.me?.uid
        Spacer(GlanceModifier.height(4.dp))
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                provider = ImageProvider(bmp),
                contentDescription = if (fromPartner) "Рисунок от ${s.partnerName}" else "Ваш рисунок",
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.width(96.dp).height(60.dp).cornerRadius(if (skin.mono) 6.dp else 10.dp).clickable(openApp("today")),
            )
            Column(GlanceModifier.padding(start = 8.dp).defaultWeight()) {
                Line(if (fromPartner) "✏️ ${s.partnerName} нарисовал(а):" else "✏️ Ваш рисунок у ${s.partnerName}", skin, muted = !fromPartner)
                if (doodle.caption.isNotBlank()) Line("«${doodle.caption}»", skin)
                Box(GlanceModifier.padding(top = 4.dp).clickable(openApp("today"))) {
                    Text(if (fromPartner) "Ответить рисунком" else "Нарисовать ещё", style = TextStyle(color = ColorProvider(skin.accent), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
        Spacer(GlanceModifier.height(4.dp))
    }
    Dates.daysTogether(s.family?.relationshipStartDate)?.let { Line("💞 Вместе $it ${Dates.pluralDays(it)}", skin) }
    s.events.take(2).forEach { e ->
        Line("${e.emoji} ${e.title} — ${if (e.daysLeft == 0L) "сегодня!" else "через ${e.daysLeft} ${Dates.pluralDays(e.daysLeft)}"}", skin, signal = e.daysLeft == 0L)
    }
    val today = s.todayTasks.size
    val shop = s.shopping.size
    Line("✅ на сегодня: $today · 🛒 купить: $shop", skin, muted = true)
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

private fun formatQty(q: Double): String = if (q % 1.0 == 0.0) q.toInt().toString() else String.format(Locale("ru"), "%.1f", q)
