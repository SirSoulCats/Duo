package app.duo.home.quick

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import app.duo.home.MainActivity
import app.duo.home.widget.WidgetNav

/**
 * Плитки шторки (v0.8.3 — четыре): «Статус», «Быстро добавить», «Захват буфера»
 * и «QR посылки». Первые три открывают [QuickActionActivity] поверх любого приложения,
 * четвёртая делает снимок экрана через службу специальных возможностей и распознаёт QR.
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

    // PendingIntent-перегрузка startActivityAndCollapse есть только с API 34; на 26…33
    // доступна лишь Intent-версия, поэтому deprecated-ветка неизбежна (lint подавлен явно).
    @SuppressLint("StartActivityAndCollapseDeprecated")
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

class DuoStatusTileService : DuoTileService(QuickAction.STATUS)
class DuoQuickAddTileService : DuoTileService(QuickAction.QUICK_ADD)
class DuoCaptureTileService : DuoTileService(QuickAction.CAPTURE)

/**
 * 📦 QR посылки: снимок экрана через [DuoHardwareKeyService] (задержка 250 мс) →
 * ML-распознавание QR → раздел «Посылки и Промо» с готовой записью.
 * Если служба спец. возможностей выключена — открываем приложение с подсказкой.
 */
class DuoParcelQrTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "QR посылки"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = "Duo"
            updateTile()
        }
    }

    // См. DuoTileService.onClick: Intent-версия неизбежна ниже API 34.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val captured = DuoHardwareKeyService.requestParcelQrCapture()
        if (captured) return
        Toast.makeText(
            this,
            "Включите службу специальных возможностей Duo — она нужна для снимка экрана с QR",
            Toast.LENGTH_LONG,
        ).show()
        val intent = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(android.net.Uri.parse(WidgetNav.uri("house/parcels")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(this, 42, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
