package app.duo.home.quick

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Плитки шторки. Каждая открывает [QuickActionActivity] с нужным действием.
 * Три сервиса — три плитки: «Статус», «Быстро добавить», «Захват буфера».
 */
abstract class DuoTileService(private val action: QuickAction) : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = action.title
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = "Duo"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = action.intent(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(this, action.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

class StatusTileService : DuoTileService(QuickAction.STATUS)
class QuickAddTileService : DuoTileService(QuickAction.QUICK_ADD)
class CaptureTileService : DuoTileService(QuickAction.CAPTURE)
