package app.duo.home.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.duo.home.service.DuoNotificationChannels
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import app.duo.home.domain.repository.DeviceRepository
import app.duo.home.util.FirebaseStatus

/**
 * После перезагрузки телефона Android сбрасывает «живые» процессы: восстанавливаем
 * наши каналы уведомлений и заново отмечаем это устройство активным, чтобы статусы
 * не «залипали» на старом телефоне.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var deviceRepository: DeviceRepository

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        DuoNotificationChannels.createAll(context)
        if (!FirebaseStatus.isConfigured(context)) return

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val id = deviceRepository.deviceId()
                deviceRepository.markActive(id)
            } finally {
                pending.finish()
            }
        }
    }
}
