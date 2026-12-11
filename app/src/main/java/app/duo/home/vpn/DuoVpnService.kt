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
import app.duo.home.data.vpn.DuoVpnNative
import app.duo.home.data.vpn.NativeStats
import app.duo.home.notifications.DuoNotificationChannels
import app.duo.home.vpn.engine.BypassStrategy
import app.duo.home.vpn.masque.MasqueTunnel
import java.net.DatagramSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Системный сервис раздела «VPN» (`android.net.VpnService` + foreground service specialUse) —
 * обёртка над нативным C-движком [DuoVpnNative] (`libduovpn.so`, POSIX sockets + pthreads).
 *
 * Lifecycle: `Builder.establish()` → `detachFd()` → fd передаётся в JNI (`startTunnel`);
 * владение fd переходит нативному коду, `stopTunnel()` закрывает его на стороне C.
 *
 * В `VpnService.Builder`: сессия «Duo VPN», MTU 1280, адрес `10.111.222.1/24`, DNS `1.1.1.1` / `1.0.0.1`,
 * системный HTTP-прокси `127.0.0.1:10808` (нативный движок понимает и HTTP CONNECT, и SOCKS5) и
 * `addDisallowedApplication` для российских банков, маркетплейсов, Яндекса, Госуслуг и самого Duo —
 * они ходят в сеть напрямую.
 *
 * Нативный TUN reader дропает `UDP 443 (QUIC)` (клиенты уходят на TCP/TLS), DNS/53 уходит в
 * нативный релей на `8.8.8.8`, TCP приложений обрабатывает нативный NAT-движок (SYN→SYN-ACK,
 * форвардинг через защищённые сокеты с desync) либо системный прокси/локальный SOCKS5.
 * Раз в секунду сервис опрашивает `nativeStats()` и отражает числа в [VpnRuntime];
 * каждые ~5 минут и через 10 с после старта идёт blockcheck-страж ([VpnBlockcheck] >40 КБ).
 *
 * Стратегии обхода DPI (`BypassStrategy` → код нативного движка): OOB_URGENT_DESYNC → 0,
 * TLS_RECORD_SPLIT → 1, TCP_MULTI_SPLIT / CHUNKED_8B → 2 (2-байтовый сплит).
 */
class DuoVpnService : VpnService() {

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var vpnInterface: ParcelFileDescriptor? = null

    /** Жизненный цикл фоновых циклов сервиса (опрос статистики, страж blockcheck). */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var statsJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Два экшена: ACTION_START (и любой повторный запуск) / ACTION_STOP
        if (intent?.action == ACTION_STOP) {
            shutdown() // гасит нативный движок, снимает foreground + VpnRuntime.onStopped
            stopSelf()
            return START_NOT_STICKY
        }

        val mode = VpnMode.byId(intent?.getStringExtra(EXTRA_MODE))
        val strategy = BypassStrategy.byId(intent?.getStringExtra(EXTRA_STRATEGY))
        // Повторный запуск с новыми параметрами — начинаем с чистого листа
        if (VpnRuntime.state.value.enabled || DuoVpnNative.isTunnelRunning()) shutdown()

        // Если система не даёт поднять foreground service из фона (API 31+) — гасимся без краша
        val foreground = runCatching { startForegroundCompat(buildNotification(mode)) }
        if (foreground.isFailure) {
            VpnRuntime.log("Система не разрешила сервис из фона — открой Duo и включи VPN заново")
            stopSelf()
            return START_NOT_STICKY
        }
        VpnRuntime.onStarted(mode, strategy)
        vpnServiceRef = this
        // Protect()-хук для WARP-сканера (и любого UDP вне сервиса): пока сервис жив,
        // его DatagramSocket'ы исключаются из маршрута tun0
        datagramProtector = { ds -> protect(ds) }

        val strategyCode = nativeStrategyCode(strategy)
        if (mode == VpnMode.TURBO) {
            // «Турбо без смены IP» — только нативный прокси 10808, туннель не поднимаем
            val rc = DuoVpnNative.startTunnel(this, -1, strategyCode)
            VpnRuntime.log("Турбо-режим: нативный прокси без туннеля (rc=$rc)")
        } else {
            if (!establishVpn(strategyCode)) {
                VpnRuntime.log("Согласие на VPN отозвано — останавливаемся")
                shutdown()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        registerNetworkCallback()
        startStatsLoop()

        // MASQUE (второй транспорт): если пользователь включал тумблер — поднимаем H2-туннель.
        // Работает и в TURBO (через SOCKS-ветку mtcp), и в основном режиме (через tun0).
        if (MasqueTunnel.isWanted(this)) {
            MasqueTunnel.start(this) { s -> protect(s) }
        }
        return START_NOT_STICKY
    }

    /**
     * Опрос нативной статистики (~1 раз/с) → [VpnRuntime.applyNativeStats], плюс страж
     * blockcheck: через 10 с после старта и каждые ~5 минут ([VpnBlockcheck.runAndLog]).
     * Числа «Прокачано / QUIC / DNS / TG-сессий» на экране живут именно отсюда.
     */
    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var ticks = 0L
            // while(true) + отменяемый delay: выходим по cancel() без isActive-референсов
            while (true) {
                runCatching {
                    VpnRuntime.applyNativeStats(NativeStats.parse(DuoVpnNative.nativeStats()))
                }
                ticks++
                if (ticks == FIRST_BLOCKCHECK_TICKS || ticks % BLOCKCHECK_EVERY_TICKS == 0L) {
                    runCatching { VpnBlockcheck.runAndLog() }
                }
                delay(STATS_INTERVAL_MS)
            }
        }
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

    /** Поднимает tun0, передаёт его fd нативному движку. false — consent отозван. */
    private fun establishVpn(strategyCode: Int): Boolean {
        val builder = Builder()
            .setSession(SESSION)
            .setMtu(MTU)
            .addAddress(ADDRESS, PREFIX)
            // Весь IP-трафик уходит в tun0 — там его читает нативный TUN reader
            // (QUIC дропается; TCP приложений уходит через системный прокси 10808)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("1.0.0.1")

        // Системный HTTP-прокси приложений → нативный движок (он понимает HTTP CONNECT
        // и SOCKS5 на одном порту 10808). setHttpProxy появился в API 29, minSdk=26 —
        // ниже Q оставляем обычный путь через tun0.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", NATIVE_PROXY_PORT))
        }

        // Банки, маркетплейсы, Яндекс, Госуслуги и Duo ходят в сеть напрямую (wildcards в манифесте
        // не существуют — перечисляем реальные пакеты; отсутствующие просто пропускаем)
        DISALLOWED_PACKAGES.forEach { pkg ->
            runCatching { builder.addDisallowedApplication(pkg) }
                .onFailure { Log.d(TAG, "пакет $pkg не установлен — ок") }
        }

        val pfd = runCatching { builder.establish() }.getOrNull() ?: return false
        vpnInterface = pfd
        // Владение fd переходит нативному коду: stopTunnel() закроет его на стороне C
        val fd = pfd.detachFd()
        val rc = DuoVpnNative.startTunnel(this, fd, strategyCode)
        if (rc != 1) {
            Log.w(TAG, "startTunnel вернул $rc (движок уже запущен?)")
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
        }
        Log.d(TAG, "Native VPN Tunnel established on fd $fd (strategy=$strategyCode)")
        return true
    }

    /** Код стратегии для native `g_strategy` (см. duo_vpn_core.c). */
    private fun nativeStrategyCode(strategy: BypassStrategy): Int = when (strategy) {
        BypassStrategy.OOB_URGENT_DESYNC -> 0
        BypassStrategy.TLS_RECORD_SPLIT -> 1
        BypassStrategy.DOH_RECORD_SPLIT -> 1 // «разрез записи» — тот же TLS-сплит
        BypassStrategy.TCP_MULTI_SPLIT -> 2 // нативный TCP_SPLIT
        BypassStrategy.CHUNKED_8B -> 2 // в C — 2-байтовый сплит первого блока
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
     * погасить нативный движок (закрывает свои fd), снять foreground, обновить VpnRuntime.
     * Идемпотентна — повторные вызовы безопасны.
     */
    private fun shutdown() {
        statsJob?.cancel()
        statsJob = null
        runCatching { MasqueTunnel.stop() } // гасит H2-туннель + RST всех mtcp-сессий
        vpnServiceRef = null
        runCatching { DuoVpnNative.stopTunnel() }
        runCatching { vpnInterface?.close() } // после detachFd — no-op, страховка
        vpnInterface = null

        networkCallback?.let { cb ->
            runCatching {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null

        datagramProtector = null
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

        /**
         * Живая ссылка на сервис — нужна [MasqueTunnel] для `protect()` сокета
         * при включении тумблера из UI, пока сервис уже запущен. `null` после shutdown.
         */
        @Volatile
        var vpnServiceRef: DuoVpnService? = null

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

        /** Живой размер таблицы TCP-сессий (легаси-счётчик туннельного стека). */
        val activeTcpSessions: Int get() = VpnRuntime.tcpSessions

        private const val EXTRA_MODE = "mode"
        private const val EXTRA_STRATEGY = "strategy"
        private const val NOTIFICATION_ID = 8330
        private const val SESSION = "Duo VPN"
        private const val MTU = 1280
        private const val ADDRESS = "10.111.222.1"
        private const val PREFIX = 24
        private const val TAG = "DuoVpn"

        /** Опрос nativeStats() раз в секунду. */
        private const val STATS_INTERVAL_MS = 1_000L
        private const val FIRST_BLOCKCHECK_TICKS = 10L
        private const val BLOCKCHECK_EVERY_TICKS = 300L // 5 минут

        /** Порт нативного прокси (SOCKS5 + HTTP CONNECT) — system proxy и Telegram. */
        const val NATIVE_PROXY_PORT = 10808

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
         * Остановка через Intent ACTION_STOP (onStartCommand гасит нативный движок,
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
