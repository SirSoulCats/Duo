package app.duo.home.vpn

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.duo.home.MainActivity
import app.duo.home.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Быстрая плитка в шторке Android: включение/выключение VPN в 1 тап
 * с активным режимом в `subtitle` («🌟 Всё сразу…», «🎬 Турбо…», «👨‍👩‍👧 Семейный ключ»).
 */
class DuoVpnTileService : TileService() {

    private var uiScope: CoroutineScope? = null
    private var collectJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        render()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        uiScope = scope
        collectJob = scope.launch {
            VpnRuntime.state.collect { render() }
        }
    }

    override fun onStopListening() {
        collectJob?.cancel()
        collectJob = null
        uiScope?.cancel()
        uiScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (VpnRuntime.state.value.enabled) {
            DuoVpnService.stop(this)
            render()
            return
        }

        val consent = VpnService.prepare(this)
        if (consent != null) {
            // Система ещё не давала согласия — открываем приложение: экран VPN доведёт до старта
            VpnRuntime.requestStart()
            openApp()
        } else {
            val runtime = VpnRuntime.state.value
            runCatching {
                DuoVpnService.start(this, runtime.mode, runtime.strategy)
            }.onFailure {
                // Нет права поднять foreground service из фона — откроем приложение, там стартуем
                VpnRuntime.requestStart()
                openApp()
            }
        }
        render()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_START_VPN, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = android.app.PendingIntent.getActivity(
                this,
                1,
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render() {
        val state = VpnRuntime.state.value
        val tile = qsTile ?: return
        tile.state = if (state.enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_vpn)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (state.enabled) {
                "${state.mode.emoji} ${state.mode.title}"
            } else {
                "Защита выключена"
            }
        }
        tile.updateTile()
    }
}
