package app.duo.home.core.promo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Входящее СМС → [PromoCollector]: Duo разбирает промокоды из сообщений магазинов.
 * Требует разрешения RECEIVE_SMS (выдаётся в «Разрешения и фон») и включённой настройки;
 * чтение только входящих, локально.
 */
@AndroidEntryPoint
class SmsPromoReceiver : BroadcastReceiver() {

    @Inject lateinit var collector: PromoCollector
    @Inject lateinit var parcels: app.duo.home.core.parcel.ParcelCollector

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty()
        val body = messages.joinToString("") { it.messageBody.orEmpty() }.trim()
        if (body.isEmpty()) return
        val sender = messages.firstOrNull()?.originatingAddress
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                collector.ingestSms(sender, body)
                parcels.ingestSms(sender, body)
            }
            pending.finish()
        }
    }
}
