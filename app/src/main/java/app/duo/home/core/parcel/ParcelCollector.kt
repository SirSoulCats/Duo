package app.duo.home.core.parcel

import android.content.Context
import app.duo.home.data.model.Parcel
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.sync.NotificationSync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Авто-сбор посылок из СМС и уведомлений ПВЗ (Фаза 8) — напарник [app.duo.home.core.promo.PromoCollector]
 * на тех же источниках: слушатель уведомлений и входящие СМС (общая настройка «СМС от магазинов»).
 *
 * Правила: дедуп по трек-номеру (обновление существующей записи вместо дубля),
 * прибытие переводит статус «ожидается» → «забрать» и шлёт уведомление канала
 * «Посылка приехала». Обработка только на телефоне.
 */
@Singleton
class ParcelCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val dashboard: DashboardRepository,
    private val sync: NotificationSync,
    private val localState: LocalStatePreferences,
) {
    /** Пуш от другого приложения (обычно приложение магазина/ПВЗ). */
    suspend fun ingestNotification(packageName: String, title: String?, body: String?) {
        if (packageName == context.packageName) return
        val raw = listOfNotNull(title?.trim(), body?.trim()).filter { it.isNotEmpty() }.joinToString(" — ")
        if (raw.isEmpty()) return
        val appName = runCatching {
            context.packageManager.getApplicationInfo(packageName, 0)
                .loadLabel(context.packageManager).toString()
        }.getOrDefault(packageName)
        ingest(raw, appName)
    }

    /** Входящее СМС; работает только с включённой общей настройкой сбора из СМС. */
    suspend fun ingestSms(sender: String?, body: String) {
        if (body.isBlank()) return
        if (!localState.promoFromSms.first()) return
        ingest(body, sender ?: "ПВЗ")
    }

    private suspend fun ingest(raw: String, fallbackShop: String) {
        val parsed = ParcelParser.parse(raw, fallbackShop) ?: return
        val familyId = userRepository.observeMe().first()?.familyId?.takeIf { it.isNotBlank() } ?: return
        val existing = dashboard.observeParcels(familyId).first()

        val match = existing.firstOrNull { p ->
            (parsed.track.isNotBlank() && p.barcodeValue.equals(parsed.track, ignoreCase = true)) ||
                (parsed.pickupCode.isNotBlank() && p.pickupCodeDigits == parsed.pickupCode &&
                    (parsed.address.isBlank() || p.pickupAddress.isBlank() || p.pickupAddress == parsed.address))
        }
        if (match != null) {
            refresh(familyId, match, parsed)
            return
        }

        val parcel = Parcel(
            shop = parsed.shop,
            barcodeValue = parsed.track,
            pickupCodeDigits = parsed.pickupCode,
            pickupAddress = parsed.address,
            storageDeadline = parsed.storageDeadline,
            status = if (parsed.arrival) "забрать" else "ожидается",
            createdAt = System.currentTimeMillis(),
        )
        val added = dashboard.addParcel(familyId, parcel)
        if (added.isSuccess) {
            val key = parsed.track.ifBlank { parsed.pickupCode.ifBlank { raw.take(40) } }
            if (parsed.arrival) {
                sync.showOnce(
                    key = "parcel_arr:$key",
                    channelId = DuoNotificationChannels.PARCEL_READY,
                    title = "📦 Забирай посылку",
                    text = listOfNotNull(parsed.shop.takeIf { it.isNotBlank() }, parsed.address.takeIf { it.isNotBlank() })
                        .joinToString(" · ").ifBlank { "Посылка прибыла в пункт выдачи" },
                    deepLink = "house",
                )
            } else {
                sync.showOnce(
                    key = "parcel_new:$key",
                    channelId = DuoNotificationChannels.GENERAL,
                    title = "Посылка в списке 📦",
                    text = listOfNotNull(parsed.shop.takeIf { it.isNotBlank() }, parsed.track.takeIf { it.isNotBlank() })
                        .joinToString(" · ").ifBlank { "Добавлено из сообщения" },
                    deepLink = "house",
                )
            }
        }
    }

    /** Существующая посылка: заполняем пропущенные поля и, если прибытие, поднимаем статус. */
    private suspend fun refresh(familyId: String, match: Parcel, parsed: ParsedParcel) {
        val arrivedNow = parsed.arrival && match.status == "ожидается"
        val updated = match.copy(
            pickupAddress = parsed.address.ifBlank { match.pickupAddress },
            pickupCodeDigits = parsed.pickupCode.ifBlank { match.pickupCodeDigits },
            storageDeadline = parsed.storageDeadline ?: match.storageDeadline,
            shop = match.shop.ifBlank { parsed.shop },
            status = if (arrivedNow) "забрать" else match.status,
        )
        if (updated == match) return
        dashboard.saveParcel(familyId, updated)
        if (arrivedNow) {
            val key = match.barcodeValue.ifBlank { match.pickupCodeDigits.ifBlank { match.id } }
            sync.showOnce(
                key = "parcel_arr:$key",
                channelId = DuoNotificationChannels.PARCEL_READY,
                title = "📦 Забирай посылку",
                text = listOfNotNull(match.shop.takeIf { it.isNotBlank() }, updated.pickupAddress.takeIf { it.isNotBlank() })
                    .joinToString(" · ").ifBlank { "Посылка прибыла в пункт выдачи" },
                deepLink = "house",
            )
        }
    }
}
