package app.duo.home.core.parcel

import android.content.Context
import android.util.Log
import app.duo.home.data.model.Parcel
import app.duo.home.data.model.Member
import app.duo.home.data.model.Poke
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.DashboardRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.PokeRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.sync.NotificationSync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Авто-сбор посылок из СМС и уведомлений ПВЗ — напарник [app.duo.home.core.promo.PromoCollector]
 * на тех же источниках: слушатель уведомлений и входящие СМС (общая настройка «СМС от магазинов»).
 *
 * Правила: дедуп по трек-номеру (обновление существующей записи вместо дубля),
 * прибытие переводит статус «ожидается» → «забрать» и шлёт уведомление канала
 * «Посылка приехала». Обработка только на телефоне.
 *
 * С 25.12.2026 (решение владельца): пуши разбираются только с включённой настройкой
 * «Посылки из уведомлений» и только от известных сервисов доставки ([ParcelApps]) —
 * раньше любой 13-значный номер в любом пуше создавал посылку. Уведомление о себе
 * шлём только при прибытии; тихое добавление в список — без шума.
 */
@Singleton
class ParcelCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val pokes: PokeRepository,
    private val dashboard: DashboardRepository,
    private val sync: NotificationSync,
    private val localState: LocalStatePreferences,
) {
    private companion object {
        const val TAG = "ParcelCollector"
    }

    /** Пуш от другого приложения (обычно приложение магазина/ПВЗ). */
    suspend fun ingestNotification(packageName: String, title: String?, body: String?) {
        if (packageName == context.packageName) return
        if (!localState.parcelFromNotifications.first()) return
        val raw = app.duo.home.core.util.NotificationText.joinTitleBody(title, body)
        if (raw.isEmpty()) return
        val appName = runCatching {
            context.packageManager.getApplicationInfo(packageName, 0)
                .loadLabel(context.packageManager).toString()
        }.getOrElse { Log.w(TAG, "Не вышло имя приложения $packageName: ${it.message}"); packageName }
        // Только известные сервисы доставки/маркетплейсов: RuStore, игры и мессенджеры
        // в посылки не разбираются, что бы ни было в тексте пуша.
        if (!ParcelApps.isDeliveryApp(packageName, appName)) return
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
        // B2: точечные запросы вместо чтения всей коллекции на каждый пуш. Полные записи
        // (find* отдают документы целиком) — refresh() сохраняет их обратно без потерь.
        val now = System.currentTimeMillis()
        val byTrack = if (parsed.track.isNotBlank()) dashboard.findParcelsByTrack(familyId, parsed.track) else emptyList()
        val byCode = if (parsed.pickupCode.isNotBlank()) dashboard.findParcelsByPickupCode(familyId, parsed.pickupCode) else emptyList()
        val match = ParcelParser.findMatch(byTrack + byCode, parsed)
        if (match != null) {
            refresh(familyId, match, parsed)
            return
        }

        // QR записан раньше → свежую запись без адреса дополняем, а не плодим дубль.
        // Кандидаты окна слияния — только свежие посылки (72 ч), не вся коллекция.
        val recent = dashboard.fetchRecentParcels(familyId, now - ParcelParser.MERGE_WINDOW_MS)
        ParcelParser.findForwardTarget(recent, parsed, now)?.let { target ->
            refresh(familyId, target, parsed)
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
            if (parsed.arrival) {
                val me = userRepository.observeMe().first()
                if (me != null) {
                    pingPartner(
                        familyId, me,
                        title = "📦 ${parsed.shop.ifBlank { "Посылка" }} прибыла",
                        detail = parsed.address.ifBlank { "Забери в пункте выдачи" },
                    )
                }
            }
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
            }
            // Без прибытия — тихо: запись в списке без уведомления себе (25.12.2026).
            // Раньше каждый авто-добавленный мусор спамил «Посылка в списке 📦».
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
            val me = userRepository.observeMe().first()
            if (me != null) {
                pingPartner(
                    familyId, me,
                    title = "📦 ${match.shop.ifBlank { "Посылка" }} прибыла",
                    detail = updated.pickupAddress.ifBlank { "Забери в пункте выдачи" },
                )
            }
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

    /**
     * «Тык» партнёру «📦 посылка ждёт забора»: пишется в Firestore, телефон партнёра
     * покажет уведомление своим watcher-ом — FCM-ключ не нужен (как у обычных «тыков»).
     * true — уведомление поставлено.
     */
    suspend fun pingPartner(familyId: String, from: Member, title: String, detail: String): Boolean {
        val members = runCatching { familyRepository.observeMembers(familyId).first() }
            .getOrElse { Log.w(TAG, "Не вышло прочитать участников для пинга партнёра: ${it.message}"); emptyList() }
        val partner = members.firstOrNull { it.uid.isNotBlank() && it.uid != from.uid } ?: return false
        val text = listOf(title, detail).filter { it.isNotBlank() }.joinToString(" — ")
        return pokes.send(
            familyId,
            Poke(fromUid = from.uid, toUid = partner.uid, emoji = "📦", text = text, kind = "attention"),
        ).isSuccess
    }
}
