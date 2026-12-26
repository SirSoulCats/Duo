package app.duo.home.widget

import android.content.Context
import android.graphics.Bitmap
import app.duo.home.core.util.Dates
import app.duo.home.data.model.CoupleDoodle
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.ShoppingItem
import app.duo.home.data.model.Task
import app.duo.home.data.preferences.AppearancePreferences
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.ShoppingRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.PartnerPush
import app.duo.home.domain.repository.PokeRepository
import app.duo.home.domain.usecase.StatusUpdater
import app.duo.home.ui.home.DashboardViewModel
import app.duo.home.ui.home.UpcomingEvent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/** Снимок данных для виджета — одно чтение, без живых подписок. */
data class WidgetSnapshot(
    val signedIn: Boolean,
    val me: Member? = null,
    val partner: Member? = null,
    val family: Family? = null,
    val partnerStatus: PartnerStatus? = null,
    val myStatus: PartnerStatus? = null,
    val tasks: List<Task> = emptyList(),
    val shopping: List<ShoppingItem> = emptyList(),
    val events: List<UpcomingEvent> = emptyList(),
    val nothingSkin: Boolean = false,
    val dark: Boolean = false,
    /** ✏️ Живая записка пары (модель) + её уменьшенная миниатюра для виджета. */
    val doodle: CoupleDoodle? = null,
    val doodleThumb: Bitmap? = null,
    /** Аватарка партнёра, ужатая до 96×96 px (бюджет RemoteViews). */
    val avatarThumb: Bitmap? = null,
    /** Активные посылки ПВЗ для вкладки «Дом». */
    val parcels: List<Parcel> = emptyList(),
    /** Блюдо на сегодня из меню (ужин → обед → завтрак) и его рецепт. */
    val todayDish: String? = null,
    val dishRecipeId: String? = null,
) {
    val partnerName: String get() = partner?.let { it.customNicknameByPartner.ifBlank { it.displayName } }?.ifBlank { "Партнёр" } ?: "Партнёр"

    /** Шапка «Пара»: партнёра показываем как `Прозвище (Имя)`. */
    val partnerLine: String
        get() = partner?.let { p ->
            val nick = p.customNicknameByPartner.ifBlank { p.displayName }
            if (p.displayName.isNotBlank() && p.customNicknameByPartner.isNotBlank()) "$nick (${p.displayName})" else nick
        }?.ifBlank { "Партнёр" } ?: "Партнёр"

    /** Себя показываем как `Имя (Прозвище)` — прозвище, которое дал партнёр. */
    val meLine: String
        get() = me?.let { m ->
            val nick = m.customNicknameByPartner
            if (m.displayName.isNotBlank() && nick.isNotBlank()) "${m.displayName} ($nick)" else m.displayName.ifBlank { nick }
        }?.ifBlank { "Вы" } ?: "Вы"

    val todayTasks: List<Task> get() {
        val start = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val end = start + 24 * 60 * 60 * 1000
        return tasks.filter { !it.done && it.dueDate != null && it.dueDate < end }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun userRepository(): UserRepository
    fun familyRepository(): FamilyRepository
    fun dashboardRepository(): DashboardRepository
    fun shoppingRepository(): ShoppingRepository
    fun appearancePreferences(): AppearancePreferences
    fun widgetPreferences(): WidgetPreferences
    fun pokeRepository(): PokeRepository
    fun partnerPush(): PartnerPush
    fun statusUpdater(): StatusUpdater
}

object DuoWidgetData {
    suspend fun load(context: Context): WidgetSnapshot {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        val appearance = runCatching { withTimeoutOrNull(2_000) { ep.appearancePreferences().settings.first() } }.getOrNull()
        val nothing = appearance?.nothingMode == true
        val dark = when (appearance?.themeMode) {
            app.duo.home.core.theme.ThemeMode.DARK -> true
            app.duo.home.core.theme.ThemeMode.LIGHT -> false
            else -> (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val me = runCatching { withTimeoutOrNull(4_000) { ep.userRepository().getMe() } }.getOrNull()
        if (me == null || me.familyId.isBlank()) return WidgetSnapshot(signedIn = me != null, me = me, nothingSkin = nothing, dark = dark)
        val fid = me.familyId
        suspend fun <T> read(default: T, block: suspend () -> T): T = runCatching { withTimeoutOrNull(5_000) { block() } }.getOrNull() ?: default
        val members = read(emptyList()) { ep.familyRepository().observeMembers(fid).first() }
        val partner = members.firstOrNull { it.uid != me.uid }
        val family = read(null) { ep.familyRepository().observeFamily(fid).first() }
        val statuses = read(emptyList()) { ep.dashboardRepository().observeStatuses(fid).first() }
        val tasks = read(emptyList()) { ep.dashboardRepository().observeOpenTasks(fid).first() }
        val shopping = read(emptyList()) { ep.shoppingRepository().observeItems(fid).first() }
        val dates = read(emptyList()) { ep.dashboardRepository().observeImportantDates(fid).first() }
        val doodle = read(null) { ep.dashboardRepository().observeDoodle(fid).first() }
        // B1: виджету нужны статус/дата — lean без скриншотов.
        val parcels = read(emptyList()) { ep.dashboardRepository().observeParcelsLight(fid).first() }
            .filter { it.status != "забрано" }
            .sortedByDescending { it.createdAt }
        // Меню на сегодня + названия рецептов — для вкладки «Дом» (клик открывает рецепт).
        val todayIso = Dates.toIso(LocalDate.now())
        val menu = read(emptyList()) { ep.dashboardRepository().observeMenuPlan(fid, todayIso).first() }
        val dishEntry = listOf("dinner", "lunch", "breakfast").firstNotNullOfOrNull { meal -> menu.firstOrNull { it.mealType == meal } }
        val dishTitle = when {
            dishEntry == null -> null
            dishEntry.title.isNotBlank() -> dishEntry.title
            else -> read<String?>(null) { ep.dashboardRepository().observeRecipesLight(fid).first().firstOrNull { it.id == dishEntry.recipeId }?.title }
        }
        return WidgetSnapshot(
            signedIn = true,
            me = me,
            partner = partner,
            family = family,
            partnerStatus = statuses.firstOrNull { it.uid == partner?.uid },
            myStatus = statuses.firstOrNull { it.uid == me.uid },
            tasks = tasks.sortedWith(compareBy<Task> { it.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.priority }),
            shopping = shopping.filter { !it.checked }.sortedBy { it.category },
            events = DashboardViewModel.upcomingEvents(LocalDate.now(), me, partner, family, dates),
            nothingSkin = nothing,
            dark = dark,
            doodle = doodle,
            doodleThumb = WidgetThumbs.doodle(doodle?.imageBase64Webp),
            avatarThumb = WidgetThumbs.avatar(partner?.avatarBase64Webp),
            parcels = parcels,
            todayDish = dishTitle,
            dishRecipeId = dishEntry?.recipeId?.takeIf { it.isNotBlank() },
        )
    }
}
