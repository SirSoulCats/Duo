package app.duo.home.sync

import app.duo.home.core.util.Dates
import app.duo.home.data.model.CoupleDoodle
import app.duo.home.data.model.DocumentCategories
import app.duo.home.data.model.FamilyDocument
import app.duo.home.data.model.ImportantDate
import app.duo.home.data.model.MaintenanceItem
import app.duo.home.data.model.Member
import app.duo.home.data.model.PartnerStatus
import app.duo.home.data.model.Poke
import app.duo.home.data.model.RecurringPayment
import app.duo.home.data.model.Task
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.usecase.FinanceMath
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.notifications.DuoNotifier
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import android.util.Log

/**
 * Единая точка принятия решения «показать ли уведомление»: её вызывают и foreground-слушатели
 * (Firestore snapshot, пока процесс жив), и фоновая проверка [NotificationPollWorker].
 *
 * Правила:
 * - каждое событие имеет ключ; показанные ключи хранятся в [LocalStatePreferences] и помечаются
 *   только ПОСЛЕ успешной отправки системе — без разрешения событие не теряется;
 * - показываем все непоказанные события, а не только последнее (два «тыка» подряд — два уведомления).
 */
@Singleton
class NotificationSync @Inject constructor(
    private val localState: LocalStatePreferences,
    private val notifier: DuoNotifier,
) {
    /**
     * Показать уведомление ровно один раз на ключ — общая точка для watcher-ов, фоновой проверки и FCM-приёмника.
     * Возвращает true, если уведомление показано сейчас (false — уже показывали или нет разрешения).
     */
    suspend fun showOnce(key: String, channelId: String, title: String, text: String, deepLink: String?, id: Int = key.notificationId()): Boolean {
        if (localState.isNotificationSeen(key)) return false
        val shown = notifier.show(id = id, channelId = channelId, title = title, text = text, deepLink = deepLink)
        if (shown) localState.markNotificationSeen(key)
        return shown
    }

    /**
     * Статусы партнёра: «Еду домой» (ETA) и «батарея села» — всегда; смена любого статуса — если включено в настройках.
     */
    suspend fun handleStatuses(me: Member, statuses: List<PartnerStatus>, members: List<Member>, statusChangeAlerts: Boolean) {
        val now = Dates.now()
        statuses.filter { it.uid != me.uid && it.uid.isNotBlank() }.forEach { st ->
            val name = members.displayNameOf(st.uid) ?: "Партнёр"
            val arriveAt = st.etaArriveAt
            val etaFresh = arriveAt != null && st.etaMinutes != null && now - st.updatedAt < STATUS_TTL_MS
            if (!etaFresh) {
                notifier.cancel(etaPillId(st.uid))
                // ETA закончилась/устарела — прогресс на глифе сам не гаснет (25.12.2026).
                if (arriveAt != null) app.duo.home.core.nothing.DuoGlyphManager.clearProgress()
            }
            if (etaFresh && arriveAt != null) {
                if (now >= arriveAt) {
                    // Партнёр уже дома — снимаем живую капсулу с обратным отсчётом и глиф-прогресс:
                    // раньше капсула снималась, а кольцо оставалось гореть на последнем значении.
                    notifier.cancel(etaPillId(st.uid))
                    app.duo.home.core.nothing.DuoGlyphManager.clearProgress()
                } else {
                    // Live Pill: постоянная капсула с хронометром до прибытия (Android 15/16),
                    // на старых версиях — обычное уведомление с таймером.
                    notifier.showLive(
                        id = etaPillId(st.uid),
                        channelId = DuoNotificationChannels.ETA_HOME,
                        title = etaTitle(name),
                        text = etaText(st),
                        whenMillis = arriveAt,
                        countdown = true,
                        category = android.app.Notification.CATEGORY_NAVIGATION,
                        shortCritical = "ETA",
                        deepLink = "today",
                    )
                    // Glyph Progress на Nothing Phone: сколько диодов из 24 залито на маршруте.
                    runCatching {
                        val total = st.etaMinutes ?: 0
                        if (total > 0) {
                            val left = ((arriveAt - now) / 60_000L).toInt().coerceIn(0, total)
                            app.duo.home.core.nothing.DuoGlyphManager.setProgress(
                                ((total - left) * app.duo.home.core.nothing.DuoGlyphManager.LED_COUNT) / total,
                            )
                        }
                    }
                        .onFailure { Log.w(TAG, "Glyph progress пропущен: ${it.message}") }
                }
            } else if (statusChangeAlerts && st.statusText.isNotBlank() && now - st.updatedAt < STATUS_TTL_MS) {
                showOnce(
                    key = "status:${st.uid}:${st.updatedAt}",
                    channelId = DuoNotificationChannels.GENERAL,
                    title = "$name: ${st.emoji} ${st.statusText}".trim(),
                    text = st.sourceDeviceName.ifBlank { "Статус обновлён" },
                    deepLink = "today",
                )
            }
            if (st.lowBatteryAt > 0 && now - st.lowBatteryAt < STATUS_TTL_MS) {
                showOnce(
                    key = "lowbat:${st.uid}:${st.lowBatteryAt}",
                    channelId = DuoNotificationChannels.GENERAL,
                    title = "🔋 У $name садится телефон",
                    text = "Осталось ${st.batteryLevel ?: "мало"}% — если что-то важное, лучше написать сейчас.",
                    deepLink = "today",
                )
            }
        }
    }

    /** ✏️ Новый рисунок/записка от партнёра (не старше [STATUS_TTL_MS]) — один раз на рисунок. */
    suspend fun handleDoodle(me: Member, doodle: CoupleDoodle?, members: List<Member>) {
        val d = doodle ?: return
        if (d.authorUid.isBlank() || d.authorUid == me.uid || Dates.now() - d.createdAt > STATUS_TTL_MS) return
        val name = members.displayNameOf(d.authorUid) ?: "Партнёр"
        val shown = showOnce(
            key = doodleKey(d.authorUid, d.createdAt),
            channelId = DuoNotificationChannels.POKE_LOVE,
            title = doodleTitle(name),
            text = d.caption.ifBlank { "Откройте Duo — на Главной вас ждёт рисунок от руки ❤️" },
            deepLink = "today",
        )
        // Световая волна по краям экрана + Glyph-импульс (только когда приложение открыто).
        if (shown) app.duo.home.core.effects.EdgeGlowBus.emit()
    }

    /** «Тык» адресован мне, не старше [POKE_TTL_MS]. */
    suspend fun handlePokes(me: Member, pokes: List<Poke>, members: List<Member>) {
        val now = Dates.now()
        pokes
            .filter { it.toUid == me.uid && it.fromUid != me.uid && it.id.isNotBlank() && now - it.createdAt < POKE_TTL_MS }
            .sortedBy { it.createdAt }
            .forEach { poke ->
                val senderName = members.displayNameOf(poke.fromUid) ?: "Партнёр"
                val shown = showOnce(
                    key = pokeKey(poke.id),
                    id = poke.id.notificationId(),
                    channelId = DuoNotificationChannels.forPoke(poke.kind),
                    title = pokeTitle(senderName, poke.emoji),
                text = poke.text,
                // 📦 посылка — сразу в раздел «Посылки», остальные «тыки» — на «Сегодня».
                deepLink = if (poke.emoji == "📦") "house" else "today",
            )
                // «❤️ Обнимашки» (kind=love): световая волна по краям + Glyph-сердцебиение.
                if (shown && poke.kind == "love") app.duo.home.core.effects.EdgeGlowBus.emit()
            }
    }

    /** «Подпих» по задаче, назначенной мне (или общей), не старше [NUDGE_TTL_MS]. */
    suspend fun handleNudges(me: Member, tasks: List<Task>, members: List<Member>) {
        val now = Dates.now()
        tasks
            .filter { !it.done && it.nudgedAt != null && it.nudgedByUid.isNotBlank() && it.nudgedByUid != me.uid }
            .filter { it.assigneeUid == me.uid || it.assigneeUid.isBlank() }
            .filter { now - (it.nudgedAt ?: 0L) < NUDGE_TTL_MS }
            .sortedBy { it.nudgedAt }
            .forEach { task ->
                val senderName = members.displayNameOf(task.nudgedByUid)
                showOnce(
                    key = nudgeKey(task.id, task.nudgedAt ?: 0L),
                    id = task.id.notificationId(),
                    channelId = DuoNotificationChannels.NUDGE_URGENT,
                    title = nudgeTitle(senderName),
                    text = nudgeText(task.title, task.assigneeUid.isBlank()),
                    deepLink = "tasks",
                )
            }
    }

    /**
     * Напоминания о регулярных платежах за 5, 3, 2, 1 день и в день срока. Одно напоминание на
     * (платёж, период, дней-до-срока); не раньше [QUIET_UNTIL] и не позже [QUIET_FROM], чтобы не будить ночью.
     */
    suspend fun handlePaymentReminders(
        payments: List<RecurringPayment>,
        members: List<Member>,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
    ) {
        if (now < QUIET_UNTIL || now >= QUIET_FROM) return
        FinanceMath.remindersFor(payments, today).forEach { rem ->
            val key = "payment:${rem.key}"
            val r = rem.payment
            val whenText = when (rem.daysLeft) {
                0 -> "Сегодня"
                1 -> "Завтра"
                in 2..4 -> "Через ${rem.daysLeft} дня"
                else -> "Через ${rem.daysLeft} дней"
            }
            val details = listOfNotNull(
                rem.dueDate.format(dueFormatter),
                if (r.amountK > 0) FinanceMath.moneyExactK(r.amountK) else null,
                members.displayNameOf(r.lastPaidByUid)?.let { "в прошлый раз платил(а) $it" },
            )
            showOnce(
                key = key,
                id = ("payment:" + r.id + ":" + rem.period).notificationId(),
                channelId = DuoNotificationChannels.PAYMENTS,
                title = "$whenText: ${r.title}",
                text = details.joinToString(" · "),
                deepLink = "finance",
            )
        }
    }

    /**
     * Радар дат и ТО дома: дата — за [ImportantDate.remindDaysBefore] дней и в сам день (ключ на дату наступления),
     * дело по дому — в день срока и раз в неделю, пока не сделано (ключ на срок + неделя). Тоже не ночью.
     */
    suspend fun handleHouseReminders(
        dates: List<ImportantDate>,
        maintenance: List<MaintenanceItem>,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
    ) {
        if (now < QUIET_UNTIL || now >= QUIET_FROM) return
        dates.forEach { d ->
            val base = Dates.fromIso(d.date) ?: return@forEach
            val next = app.duo.home.ui.home.DashboardViewModel.nextOccurrence(today, base, d.repeatYearly) ?: return@forEach
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, next).toInt()
            val emoji = app.duo.home.ui.house.DateKind.of(d.kind).emoji
            val stage = when {
                days == 0 -> "today"
                days in 1..d.remindDaysBefore && d.remindDaysBefore > 0 -> "before"
                else -> return@forEach
            }
            showOnce(
                key = "date:${d.id}:${next}:$stage",
                channelId = DuoNotificationChannels.HOUSE,
                title = if (days == 0) "$emoji Сегодня: ${d.title}" else "$emoji ${d.title} — через ${Dates.pluralDays(days.toLong())}",
                text = listOfNotNull(next.format(dueFormatter), d.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                deepLink = "house",
            )
        }
        maintenance.forEach { m ->
            val due = m.nextDueOn ?: return@forEach
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, due)
            if (days > 0) return@forEach
            val week = (-days) / 7
            showOnce(
                key = "maint:${m.id}:${m.nextDueAt}:$week",
                channelId = DuoNotificationChannels.HOUSE,
                title = if (days == 0L) "🧰 Пора: ${m.title}" else "🧰 Давно пора: ${m.title}",
                text = (if (days == 0L) "Сегодня по плану" else "Просрочено на ${Dates.pluralDays(-days)}") + " · " + app.duo.home.ui.house.HouseViewModel.intervalLabel(m.intervalDays),
                deepLink = "house",
            )
        }
    }

    /**
     * Гарантии и чеки: за [WARRANTY_REMIND_DAYS] дней до конца гарантии и в последний день — одно напоминание на
     * (документ, дата окончания, стадия). Тоже не ночью.
     */
    suspend fun handleWarrantyReminders(documents: List<FamilyDocument>, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()) {
        if (now < QUIET_UNTIL || now >= QUIET_FROM) return
        warrantyReminders(documents, today).forEach { (doc, days) ->
            showOnce(
                key = "warranty:${doc.id}:${doc.expiryDate}:${if (days == 0L) "last" else "before"}",
                channelId = DuoNotificationChannels.HOUSE,
                title = if (days == 0L) "🧾 Сегодня кончается гарантия: ${doc.title}" else "🧾 Гарантия на «${doc.title}» — ещё ${Dates.pluralDays(days)}",
                text = listOfNotNull(doc.expiresOn?.format(dueFormatter)?.let { "до $it" }, doc.notes.takeIf { it.isNotBlank() }?.take(80)).joinToString(" · ").ifBlank { "Проверьте, всё ли работает, пока можно обратиться по гарантии" },
                deepLink = "house",
            )
        }
    }

    /**
     * Срок хранения посылки в ПВЗ: сегодня последний день или просрочка (≤ 0 дней) —
     * раз в день на посылку, пока статус не «забрано». Тихие часы — не показываем.
     */
    suspend fun handleParcelReminders(
        parcels: List<app.duo.home.data.model.Parcel>,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
    ) {
        if (now < QUIET_UNTIL || now >= QUIET_FROM) return
        app.duo.home.core.parcel.ParcelParser.storageReminders(parcels, today).forEach { (p, days) ->
            val deadlineDay = Dates.toIso(Dates.epochMillisToLocalDate(p.storageDeadline ?: return@forEach))
            showOnce(
                key = "parcel_store:${p.id}:$deadlineDay:$today",
                channelId = DuoNotificationChannels.PARCEL_READY,
                title = if (days == 0L) {
                    "📦 Сегодня последний день хранения: ${p.shop.ifBlank { "посылка" }}"
                } else {
                    "📦 Срок хранения истёк: ${p.shop.ifBlank { "посылка" }}"
                },
                text = listOfNotNull(
                    p.pickupAddress.takeIf { it.isNotBlank() },
                    p.pickupCodeDigits.takeIf { it.isNotBlank() }?.let { "код $it" },
                ).joinToString(" · ").ifBlank { "Заберите посылку, иначе её вернут" },
                deepLink = "house",
            )
        }
    }

    private fun List<Member>.displayNameOf(uid: String): String? =
        if (uid.isBlank()) null else firstOrNull { it.uid == uid }?.let { it.customNicknameByPartner.ifBlank { it.displayName } }?.takeIf { it.isNotBlank() }

    private fun String.notificationId(): Int = hashCode() and 0x7fffffff

    /** Фиксированный id живой капсулы ETA на пользователя: новая поездка перезаписывает старую. */
    private fun etaPillId(uid: String): Int = "etalive:$uid".notificationId()

    companion object {
        private const val TAG = "NotificationSync"
        const val POKE_TTL_MS = 6 * 60 * 60_000L
        const val NUDGE_TTL_MS = 12 * 60 * 60_000L
        const val STATUS_TTL_MS = 3 * 60 * 60_000L

        // Ключи и тексты общие для получателя (Firestore) и отправителя (FCM push), чтобы совпадали 1:1.
        fun pokeKey(pokeId: String) = "poke:$pokeId"
        fun doodleKey(authorUid: String, createdAt: Long) = "doodle:$authorUid:$createdAt"
        fun doodleTitle(name: String) = "✏️ $name оставил(а) вам рисунок"
        fun nudgeKey(taskId: String, nudgedAt: Long) = "nudge:$taskId:$nudgedAt"
        fun etaKey(uid: String, updatedAt: Long) = "eta:$uid:$updatedAt"
        fun etaTitle(name: String) = "$name едет домой 🚗"
        fun pokeTitle(senderName: String, emoji: String) = "$senderName $emoji"
        fun nudgeTitle(senderName: String?) = if (senderName != null) "$senderName подпихивает 👉" else "Подпихнули 👉"
        fun nudgeText(taskTitle: String, shared: Boolean) = taskTitle + if (shared) " — это общая задача" else ""
        fun etaText(st: PartnerStatus): String {
            val left = st.etaLeftMinutes ?: st.etaMinutes ?: 0
            return when {
                left <= 0 -> "Уже должен(на) быть дома"
                left == 1 -> "Будет через минуту"
                else -> "Будет через $left мин"
            }
        }
        const val WARRANTY_REMIND_DAYS = 14L

        /** Документы «Гарантии и чеки», до конца гарантии которых ровно [WARRANTY_REMIND_DAYS] дней или меньше (но ≥ 0): пара (документ, дней осталось). */
        fun warrantyReminders(documents: List<FamilyDocument>, today: LocalDate): List<Pair<FamilyDocument, Long>> =
            documents.filter { it.category == DocumentCategories.WARRANTY }
                .mapNotNull { d -> d.expiresOn?.let { d to java.time.temporal.ChronoUnit.DAYS.between(today, it) } }
                .filter { (_, days) -> days in 0..WARRANTY_REMIND_DAYS }
                .sortedBy { it.second }

        val QUIET_UNTIL: LocalTime = LocalTime.of(9, 0)
        val QUIET_FROM: LocalTime = LocalTime.of(22, 0)
        private val dueFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
    }
}
