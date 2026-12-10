package app.duo.home.sync

import app.duo.home.core.util.Dates
import app.duo.home.data.model.Member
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
    /** «Тык» адресован мне, не старше [POKE_TTL_MS]. */
    suspend fun handlePokes(me: Member, pokes: List<Poke>, members: List<Member>) {
        val now = Dates.now()
        pokes
            .filter { it.toUid == me.uid && it.fromUid != me.uid && it.id.isNotBlank() && now - it.createdAt < POKE_TTL_MS }
            .sortedBy { it.createdAt }
            .forEach { poke ->
                val key = "poke:${poke.id}"
                if (localState.isNotificationSeen(key)) return@forEach
                val senderName = members.displayNameOf(poke.fromUid) ?: "Партнёр"
                val shown = notifier.show(
                    id = poke.id.notificationId(),
                    channelId = DuoNotificationChannels.forPoke(poke.kind),
                    title = "$senderName ${poke.emoji}",
                    text = poke.text,
                    deepLink = "today",
                )
                if (shown) localState.markNotificationSeen(key)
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
                val key = "nudge:${task.id}:${task.nudgedAt}"
                if (localState.isNotificationSeen(key)) return@forEach
                val senderName = members.displayNameOf(task.nudgedByUid)
                val shown = notifier.show(
                    id = task.id.notificationId(),
                    channelId = DuoNotificationChannels.NUDGE_URGENT,
                    title = if (senderName != null) "$senderName подпихивает 👉" else "Подпихнули 👉",
                    text = task.title + if (task.assigneeUid.isBlank()) " — это общая задача" else "",
                    deepLink = "tasks",
                )
                if (shown) localState.markNotificationSeen(key)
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
            if (localState.isNotificationSeen(key)) return@forEach
            val r = rem.payment
            val whenText = when (rem.daysLeft) {
                0 -> "Сегодня"
                1 -> "Завтра"
                in 2..4 -> "Через ${rem.daysLeft} дня"
                else -> "Через ${rem.daysLeft} дней"
            }
            val details = listOfNotNull(
                rem.dueDate.format(dueFormatter),
                if (r.amount > 0) FinanceMath.money(r.amount) else null,
                members.displayNameOf(r.lastPaidByUid)?.let { "в прошлый раз платил(а) $it" },
            )
            val shown = notifier.show(
                id = ("payment:" + r.id + ":" + rem.period).notificationId(),
                channelId = DuoNotificationChannels.PAYMENTS,
                title = "$whenText: ${r.title}",
                text = details.joinToString(" · "),
                deepLink = "finance",
            )
            if (shown) localState.markNotificationSeen(key)
        }
    }

    private fun List<Member>.displayNameOf(uid: String): String? =
        if (uid.isBlank()) null else firstOrNull { it.uid == uid }?.let { it.customNicknameByPartner.ifBlank { it.displayName } }?.takeIf { it.isNotBlank() }

    private fun String.notificationId(): Int = hashCode() and 0x7fffffff

    companion object {
        const val POKE_TTL_MS = 6 * 60 * 60_000L
        const val NUDGE_TTL_MS = 12 * 60 * 60_000L
        val QUIET_UNTIL: LocalTime = LocalTime.of(9, 0)
        val QUIET_FROM: LocalTime = LocalTime.of(22, 0)
        private val dueFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale("ru"))
    }
}
