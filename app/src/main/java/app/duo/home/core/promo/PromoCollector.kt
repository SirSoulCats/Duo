package app.duo.home.core.promo

import android.content.Context
import android.util.Log
import app.duo.home.core.util.SmartClipboard
import app.duo.home.data.model.Promocode
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotifier
import app.duo.home.notifications.DuoNotificationChannels
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Авто-сбор промокодов из чужих уведомлений (слушатель) и входящих СМС.
 *
 * Текст разбирается ЛОКАЛЬНО через [SmartClipboard]; в список сохраняются только явные
 * промокоды, дедупликация — по коду (существующие не трогаем). Ничего наружу не отправляется:
 * ни коллектор, ни его источники не делают сетевых вызовов, кроме обычной синхронизации
 * с Firestore, которая уже есть в [DashboardRepository].
 */
@Singleton
class PromoCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val dashboard: DashboardRepository,
    private val notifier: DuoNotifier,
    private val localState: LocalStatePreferences,
) {
    /** Пуш от другого приложения: заголовок + текст. Вызывается из слушателя уведомлений. */
    suspend fun ingestNotification(packageName: String, title: String?, body: String?) {
        if (packageName == context.packageName) return
        // Тумблер «Промокоды из уведомлений» (решение владельца 25.12.2026): без него
        // слушатель игнорируется, даже если доступ в системных настройках выдан.
        if (!localState.promoFromNotifications.first()) return
        val raw = app.duo.home.core.util.NotificationText.joinTitleBody(title, body)
        if (raw.isEmpty()) return
        val appName = runCatching {
            context.packageManager.getApplicationInfo(packageName, 0)
                .loadLabel(context.packageManager).toString()
        }.getOrElse { Log.w(TAG, "Не вышло имя приложения $packageName: ${it.message}"); packageName }
        save(raw, source = "notif:$packageName", fallbackShop = appName)
    }

    /** Входящее СМС от магазина; работает только с включённой настройкой. */
    suspend fun ingestSms(sender: String?, body: String) {
        if (body.isBlank()) return
        if (!localState.promoFromSms.first()) return
        save(body, source = "sms:${sender ?: "?"}", fallbackShop = sender ?: "СМС")
    }

    private suspend fun save(raw: String, source: String, fallbackShop: String) {
        val promo = buildPromo(raw, fallbackShop, source) ?: return
        val familyId = userRepository.observeMe().first()?.familyId?.takeIf { it.isNotBlank() } ?: return
        // B2: дедуп одним точечным запросом по коду (коды хранятся в верхнем регистре),
        // а не чтением всей коллекции на каждый пуш. Страховка equals(ignoreCase) — на результате.
        val existing = dashboard.findPromocodeByCode(familyId, promo.code)
        if (existing != null && existing.code.equals(promo.code, ignoreCase = true)) return
        val saved = dashboard.savePromocode(familyId, promo)
        if (saved.isSuccess) {
            val details = listOf(promo.shop, promo.discount).filter { it.isNotBlank() }.joinToString(" · ")
            notifier.show(
                NOTIFICATION_ID,
                DuoNotificationChannels.GENERAL,
                "Промокод ${promo.code} сохранён",
                if (details.isBlank()) "Из ${sourceLabel(source)}" else details,
            )
        }
    }

    private fun sourceLabel(source: String): String = when {
        source.startsWith("sms:") -> "СМС"
        source.startsWith("notif:") -> "уведомления"
        else -> source
    }

    companion object {
        private const val TAG = "PromoCollector"
        internal const val NOTIFICATION_ID = 94073

        /** Чистая сборка промокода из сырого текста; `null` — явного промокода в тексте нет. */
        internal fun buildPromo(
            raw: String,
            fallbackShop: String,
            source: String,
            today: LocalDate = LocalDate.now(),
        ): Promocode? {
            val insight = SmartClipboard.analyze(raw, today) as? SmartClipboard.Insight.Promo ?: return null
            if (insight.code.isBlank()) return null
            return Promocode(
                shop = insight.shop.ifBlank { fallbackShop },
                code = insight.code,
                discount = insight.discount,
                expiresAt = insight.expiresAt,
                sourcePackage = source,
                createdAt = System.currentTimeMillis(),
            )
        }
    }
}
