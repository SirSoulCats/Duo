package app.duo.home.data.vpn

import android.net.VpnService

/**
 * JNI-мост к нативному движку `libduovpn.so` (app/src/main/cpp/duo_vpn_core.c):
 * SOCKS5 + HTTP CONNECT прокси на 127.0.0.1:10808 с DPI-desync и TUN reader,
 * дропающий QUIC (UDP 443). Все сокеты движка исключаются из tun0 через
 * [VpnService.protect] — колбэк вызывается из pthread-потоков движка.
 */
object DuoVpnNative {
    init {
        System.loadLibrary("duovpn")
    }

    /** Поднять движок: [tunFd] >= 0 — с TUN reader'ом; -1 — только прокси (TURBO). 1 = ok, 0 = уже работает. */
    external fun startTunnel(vpnService: VpnService, tunFd: Int, strategy: Int): Int

    /** Остановить: закрыть listen-/tun-fd, разбудить потоки. 1 = остановлен, 0 = не был запущен. */
    external fun stopTunnel(): Int

    external fun isTunnelRunning(): Boolean

    /**
     * Живая статистика движка одной строкой `k=v` (tun-пакеты/байты, TCP-сессии, DNS,
     * QUIC, SOCKS, TG-failover). Абсолютные значения, сбрасываются в `startTunnel`.
     * Парсинг — [NativeStats.parse].
     */
    external fun nativeStats(): String

    /** Кольцевой журнал соединений (последние ~200): `uptime|origin|ip|port|host|errno|ports|reason|up|down`. */
    external fun nativeJournal(): String

    /** Подробный срез mtcp-сессий MASQUE: `ip:port via state age …; ` (для секции [8]). */
    external fun nativeMtcpSessions(): String

    // ------------------------------------------------- MASQUE (v0.8.5, второй транспорт)

    /** H2-туннель доставил IP-пакет от Cloudflare → mtcp-движок. */
    external fun masquePacket(pkt: ByteArray)

    /**
     * Маршрутизация чёрных дыр (Telegram DC) в WARP-туннель вкл/выкл;
     * [tunnelV4] — туннельный IPv4 адрес устройства (src северных пакетов).
     * Выключение сбрасывает все mtcp-сессии (RST приложениям).
     */
    external fun configureMasque(enabled: Boolean, tunnelV4: String)
}
