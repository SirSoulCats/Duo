package app.duo.home.vpn

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.duo.home.MainActivity
import app.duo.home.R
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.engine.DpiBypassProxyEngine
import app.duo.home.vpn.engine.TgWsProxyEngine
import app.duo.home.vpn.tun.TunTcpForwarder
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramSocket
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Системный сервис раздела «VPN» (`android.net.VpnService` + foreground service specialUse).
 *
 * В `VpnService.Builder`: сессия «Duo VPN», MTU 1280, адрес `10.111.222.1/24`, DNS `1.1.1.1` / `1.0.0.1`,
 * системный HTTP-прокси `127.0.0.1:10809` (TCP/HTTPS уходит в DpiBypassProxyEngine) и
 * `addDisallowedApplication` для российских банков, маркетплейсов, Яндекса, Госуслуг и самого Duo —
 * они ходят в сеть напрямую.
 *
 * В цикле `tun0`: все пакеты `UDP 443 (QUIC)` отбрасываются (клиенты уходят на TCP/TLS),
 * `UDP 53` форвардится на `1.1.1.1` через защищённый (`protect()`) сокет, остальное молча
 * отбрасывается — TCP перехватывается системным прокси, а не туннелем.
 */
class DuoVpnService : VpnService() {

    private var scope: CoroutineScope? = null
    private var tun: ParcelFileDescriptor? = null
    private var tunInput: FileInputStream? = null
    private var tunOutput: FileOutputStream? = null
    private var tunForwarder: TunTcpForwarder? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var tgEngine: TgWsProxyEngine? = null
    private var dpiEngine: DpiBypassProxyEngine? = null
    private var currentStrategy: BypassStrategy = BypassStrategy.TLS_RECORD_SPLIT

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Два экшена: ACTION_START (и любой повторный запуск) / ACTION_STOP
        if (intent?.action == ACTION_STOP) {
            shutdown() // закрывает fd, отменяет scope, гасит движки, stopForeground + VpnRuntime.onStopped
            stopSelf()
            return START_NOT_STICKY
        }

        val mode = VpnMode.byId(intent?.getStringExtra(EXTRA_MODE))
        val strategy = BypassStrategy.byId(intent?.getStringExtra(EXTRA_STRATEGY))
        currentStrategy = strategy
        // Повторный запуск с новыми параметрами — начинаем с чистого листа
        if (tun != null || dpiEngine != null) shutdown()

        // Если система не даёт поднять foreground service из фона (API 31+) — гасимся без краша
        val foreground = runCatching { startForegroundCompat(buildNotification(mode)) }
        if (foreground.isFailure) {
            VpnRuntime.log("Система не разрешила сервис из фона — открой Duo и включи VPN заново")
            stopSelf()
            return START_NOT_STICKY
        }
        VpnRuntime.onStarted(mode, strategy)
        // Protect()-хук для WARP-сканера (и любого UDP вне сервиса): пока сервис жив,
        // его DatagramSocket'ы исключаются из маршрута tun0
        datagramProtector = { ds -> protect(ds) }

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = newScope

        // Движки проксирования работают во всех режимах; protect() исключает их сокеты из tun0.
        // Порядок важен: апстрим WS Telegram-моста (10808) идёт через DPI-движок (10809).
        val protectSocket: (Socket) -> Unit = { s -> protect(s) }
        dpiEngine = DpiBypassProxyEngine(strategy = strategy, socketProtector = protectSocket).also { it.start() }
        tgEngine = TgWsProxyEngine(
            socketProtector = protectSocket,
            dpiProxyPort = DpiBypassProxyEngine.DEFAULT_PORT,
        ).also { it.start() }

        // «Турбо без смены IP» — только локальные прокси, туннель не поднимаем
        if (mode != VpnMode.TURBO) {
            if (!establishVpn()) {
                VpnRuntime.log("Согласие на VPN отозвано — останавливаемся")
                shutdown()
                stopSelf()
                return START_NOT_STICKY
            }
            startTunLoop(newScope)
        } else {
            VpnRuntime.log("Турбо-режим: туннель не поднимается, IP не меняется")
        }

        registerNetworkCallback()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    /** Система отозвала доступ к VPN (другой VPN, политика MDM) — та же логика остановки. */
    override fun onRevoke() {
        VpnRuntime.log("Доступ к VPN отозван системой")
        shutdown()
        stopSelf()
        super.onRevoke()
    }

    // ------------------------------------------------------------ VPN-интерфейс

    private fun establishVpn(): Boolean {
        val builder = Builder()
            .setSession(SESSION)
            .setMtu(MTU)
            .addAddress(ADDRESS, PREFIX)
            // Весь IP-трафик уходит в tun0 — там его разбирает TunTcpForwarder
            // (QUIC дропается, DNS форвардится, TCP уходит наружу через движки обхода)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("1.0.0.1")

        // Системный HTTP-прокси приложений → локальный DPI-диспетчер. setHttpProxy появился
        // в API 29, minSdk=26 — ниже Q оставляем обычный путь через tun0.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", DpiBypassProxyEngine.DEFAULT_PORT))
        }

        // Банки, маркетплейсы, Яндекс, Госуслуги и Duo ходят в сеть напрямую (wildcards в манифесте
        // не существуют — перечисляем реальные пакеты; отсутствующие просто пропускаем)
        DISALLOWED_PACKAGES.forEach { pkg ->
            runCatching { builder.addDisallowedApplication(pkg) }
                .onFailure { Log.d(TAG, "пакет $pkg не установлен — ок") }
        }

        val fd = runCatching { builder.establish() }.getOrNull() ?: return false
        tun = fd
        tunInput = FileInputStream(fd.fileDescriptor)
        tunOutput = FileOutputStream(fd.fileDescriptor)
        return true
    }

    /**
     * Запуск [TunTcpForwarder]: весь IP-трафик из tun0 разбирается здесь —
     * QUIC дропается, DNS форвардится на 1.1.1.1, TCP уходит наружу через защищённые
     * сокеты (первый TLS ClientHello — через стратегию обхода DPI).
     */
    private fun startTunLoop(newScope: CoroutineScope) {
        val input = tunInput ?: return
        val output = tunOutput ?: return
        val forwarder = TunTcpForwarder(
            tunInput = input,
            tunOutput = output,
            protectSocket = { s -> protect(s) },
            protectDatagram = { ds -> protect(ds) },
            strategy = { currentStrategy },
            dpiEngine = { dpiEngine },
        )
        tunForwarder = forwarder
        forwarder.start(newScope)
    }

    // ------------------------------------------------------------ сеть и уведомление

    private fun registerNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = cm.getNetworkCapabilities(network)
                val kind = when {
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "мобильная"
                    else -> "сеть"
                }
                VpnRuntime.log("Сеть: доступна ($kind)")
            }

            override fun onLost(network: Network) {
                VpnRuntime.log("Сеть: потеряна — переподключаемся")
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
            .onSuccess { networkCallback = callback }
            .onFailure { Log.w(TAG, "network callback: $it") }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(mode: VpnMode): Notification {
        DuoNotificationChannels.ensureCreated(this)
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // Кнопка «Выключить» прямо из уведомления → onStartCommand(ACTION_STOP)
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DuoVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, DuoNotificationChannels.VPN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Duo VPN · ${mode.emoji} ${mode.title}")
            .setContentText("Защита активна · Telegram, YouTube, Instagram, Discord доступны")
            .setContentIntent(openApp)
            .addAction(R.drawable.ic_tile_vpn, "Выключить", stopIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    // ------------------------------------------------------------ остановка

    /**
     * Единая логика остановки для ACTION_STOP, onDestroy() и onRevoke():
     * закрыть tun-fd, отменить scope, погасить движки, снять foreground, обновить VpnRuntime.
     * Идемпотентна — повторные вызовы безопасны.
     */
    private fun shutdown() {
        tunForwarder?.stop()
        tunForwarder = null
        runCatching { tunInput?.close() }
        runCatching { tunOutput?.close() }
        runCatching { tun?.close() }
        tunInput = null
        tunOutput = null
        tun = null

        tgEngine?.stop()
        tgEngine = null
        dpiEngine?.stop()
        dpiEngine = null

        networkCallback?.let { cb ->
            runCatching {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null

        datagramProtector = null
        scope?.cancel()
        scope = null
        runCatching { stopForeground(Service.STOP_FOREGROUND_REMOVE) }
        VpnRuntime.onStopped()
    }

    companion object {
        const val ACTION_START = "app.duo.home.vpn.START"
        const val ACTION_STOP = "app.duo.home.vpn.STOP"

        /**
         * Protect()-хук для DatagramSocket вне процесса сервиса — им пользуется
         * [app.duo.home.vpn.warp.WarpEndpointScanner]; `null`, пока сервис не запущен.
         */
        @Volatile
        var datagramProtector: ((DatagramSocket) -> Unit)? = null

        // ------------------------------------------------------------ одноклик-диагностика (VpnDiagnostics)

        /** Живое состояние сервиса — читается без инстанса (кнопка самодиагностики). */
        val isRunning: Boolean get() = VpnRuntime.state.value.enabled

        /** Имя активной стратегии обхода (напрямую из снимка [VpnRuntime]). */
        val activeStrategyName: String get() = VpnRuntime.state.value.strategy.name

        /** Пакеты tun0: прочитано / записано (сбрасываются при старте сессии). */
        val rxPackets: Long get() = VpnRuntime.rxPackets
        val txPackets: Long get() = VpnRuntime.txPackets

        /** Сброшенный QUIC: принудительно выгружаем буфер счётчиков перед чтением. */
        val droppedQuic: Long
            get() {
                VpnRuntime.flushStats(true)
                return VpnRuntime.state.value.quicDropped
            }

        /** Живой размер таблицы TCP-сессий tun-стека (TunTcpForwarder) — для диагностики. */
        val activeTcpSessions: Int get() = VpnRuntime.tcpSessions

        private const val EXTRA_MODE = "mode"
        private const val EXTRA_STRATEGY = "strategy"
        private const val NOTIFICATION_ID = 8330
        private const val SESSION = "Duo VPN"
        private const val MTU = 1280
        private const val ADDRESS = "10.111.222.1"
        private const val PREFIX = 24
        private const val TAG = "DuoVpn"

        /** Пакеты, которые НЕ должны идти через VPN (диктует семья: банки и «родные» сервисы РФ). */
        val DISALLOWED_PACKAGES = listOf(
            // Банки
            "ru.sberbankmobile",
            "com.idamob.tinkoff.android",
            "ru.vtb24.mobapp",
            "ru.alfabank.mobile",
            // Маркетплейсы
            "ru.ozon.app.android",
            "com.wildberries",
            // Яндекс
            "com.yandex.browser",
            "ru.yandex.searchplugin",
            "ru.yandex.taxi",
            // Госуслуги и само Duo (его трафик — петля, если пустить через tun)
            "ru.gosuslugi.android",
            "app.duo.home",
            "app.duo.home.debug",
        )

        fun start(context: Context, mode: VpnMode, strategy: BypassStrategy) {
            val intent = Intent(context, DuoVpnService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_MODE, mode.id)
                .putExtra(EXTRA_STRATEGY, strategy.id)
            ContextCompat.startForegroundService(context, intent)
        }

        /**
         * Остановка через Intent ACTION_STOP (onStartCommand закрывает fd, гасит движки,
         * снимает foreground и вызывает stopSelf). Если сервис уже мёртв или система
         * не пускает фоновый startService — откатываемся на гарантированный stopService.
         */
        fun stop(context: Context) {
            val intent = Intent(context, DuoVpnService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
                .onFailure { context.stopService(Intent(context, DuoVpnService::class.java)) }
        }
    }
}
