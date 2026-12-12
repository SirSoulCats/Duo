package app.duo.home.data.vpn

/**
 * Снимок живой статистики нативного движка: одна строка `k=v` из `DuoVpnNative.nativeStats()`
 * (сборщик — `duo_vpn_core.c`, блок «live stats & journal»). Абсолютные значения сбрасываются
 * при каждом `startTunnel`, поэтому Kotlin применяет их как есть, без накопления.
 */
data class NativeStats(
    val tunRxPkts: Long = 0,
    val tunRxBytes: Long = 0,
    val tunTxPkts: Long = 0,
    val tunTxBytes: Long = 0,
    val tcpCreated: Long = 0,
    val tcpActive: Long = 0,
    val tcpPeak: Long = 0,
    val tcpFin: Long = 0,
    val tcpRst: Long = 0,
    val tcpCfail: Long = 0,
    val tcpIdle: Long = 0,
    val dnsSeen: Long = 0,
    val dnsOk: Long = 0,
    val dnsErr: Long = 0,
    val quic: Long = 0,
    val socks: Long = 0,
    val socksOk: Long = 0,
    val socksFail: Long = 0,
    val tgSessions: Long = 0,
    val desync: Long = 0,
    /** TG-failover по портам 80 → 5222 → 8888 → 443: (попытки, успехи). */
    val tgPorts: List<Pair<Long, Long>> = List(4) { 0L to 0L },
    val tgErrno: Int = 0,
    val socksUp: Long = 0,
    val socksDown: Long = 0,
    /** MASQUE: флаг маршрутизации (0/1), src-IP (network order,0 — не задан). */
    val masqueEnabled: Int = 0,
    val masqueSrc: Long = 0,
    /** Срез mtcp-стола: живые сессии / SYN-SENT / ESTABLISHED / отказов «стол полон». */
    val mtcpAct: Int = 0,
    val mtcpSyn: Int = 0,
    val mtcpEst: Int = 0,
    val mtcpFull: Long = 0,
    /** Входящие от сервера, для которых не нашлась сессия (ответы теряются/битый4-tuple). */
    val mtcpUnmatched: Long = 0,
) {
    /** Всего байт через движок: tun в обе стороны + SOCKS-пайп. */
    val totalBytes: Long get() = tunRxBytes + tunTxBytes + socksUp + socksDown

    companion object {
        fun parse(line: String?): NativeStats {
            if (line.isNullOrBlank()) return NativeStats()
            val map = HashMap<String, String>(40)
            for (tok in line.trim().split(' ')) {
                val eq = tok.indexOf('=')
                if (eq > 0) map[tok.substring(0, eq)] = tok.substring(eq + 1)
            }
            fun l(k: String): Long = map[k]?.toLongOrNull() ?: 0L
            fun pair(k: String): Pair<Long, Long> {
                val parts = map[k]?.split('/') ?: return 0L to 0L
                return (parts.getOrNull(0)?.toLongOrNull() ?: 0L) to
                    (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
            }
            return NativeStats(
                tunRxPkts = l("tun_rx_pkts"),
                tunRxBytes = l("tun_rx_bytes"),
                tunTxPkts = l("tun_tx_pkts"),
                tunTxBytes = l("tun_tx_bytes"),
                tcpCreated = l("tcp_created"),
                tcpActive = l("tcp_active"),
                tcpPeak = l("tcp_peak"),
                tcpFin = l("tcp_fin"),
                tcpRst = l("tcp_rst"),
                tcpCfail = l("tcp_cfail"),
                tcpIdle = l("tcp_idle"),
                dnsSeen = l("dns_seen"),
                dnsOk = l("dns_ok"),
                dnsErr = l("dns_err"),
                quic = l("quic"),
                socks = l("socks"),
                socksOk = l("socks_ok"),
                socksFail = l("socks_fail"),
                tgSessions = l("tg_sess"),
                desync = l("desync"),
                tgPorts = listOf(pair("tg80"), pair("tg5222"), pair("tg8888"), pair("tg443")),
                tgErrno = l("tg_errno").toInt(),
                socksUp = l("socks_up"),
                socksDown = l("socks_down"),
                masqueEnabled = l("masque").toInt(),
                masqueSrc = l("masque_src"),
                mtcpAct = l("mtcp_act").toInt(),
                mtcpSyn = l("mtcp_syn").toInt(),
                mtcpEst = l("mtcp_est").toInt(),
                mtcpFull = l("mtcp_full"),
                mtcpUnmatched = l("mtcp_unmatched"),
            )
        }
    }
}

/**
 * Одна запись кольцевого журнала соединений нативного движка
 * (`DuoVpnNative.nativeJournal()`, строки `uptime|origin|ip|port|host|errno|ports|reason|up|down`).
 * [uptimeMs] — CLOCK_MONOTONIC; wall-время считается через [wallAt].
 */
data class JournalEntry(
    val uptimeMs: Long,
    val origin: Int,
    val ip: String,
    val port: Int,
    val host: String,
    val errno: Int,
    val portsMask: Int,
    val reason: Int,
    val bytesUp: Long,
    val bytesDown: Long,
) {
    /** Wall-время записи:nowWall − (nowUptime − записанное uptime). */
    fun wallAt(nowWallMs: Long, nowUptimeMs: Long): Long = nowWallMs - (nowUptimeMs - uptimeMs)

    val originLabel: String get() = if (origin == 1) "SOCKS" else "tun"

    val reasonLabel: String
        get() = when (reason) {
            0 -> "FIN"
            1 -> "RST"
            2 -> "connect fail"
            3 -> "idle"
            4 -> "стоп сервиса"
            5 -> "SOCKS закрыт"
            6 -> "SOCKS отказал"
            else -> "?$reason"
        }

    /** Пробованные порты failover: бит0=80, 1=5222, 2=8888, 3=443, 4=одиночный прямой. */
    val portsLabel: String
        get() {
            if (portsMask == 0) return "—"
            if (portsMask and (1 shl 4) != 0) return "прямой"
            val names = listOf("80", "5222", "8888", "443")
            val hit = names.filterIndexed { i, _ -> portsMask and (1 shl i) != 0 }
            return hit.joinToString(",")
        }

    val targetLabel: String get() = if (host.isNotEmpty()) host else ip

    companion object {
        fun parseAll(text: String?): List<JournalEntry> {
            if (text.isNullOrBlank()) return emptyList()
            return text.lineSequence().mapNotNull { line ->
                val p = line.split('|')
                if (p.size < 10) return@mapNotNull null
                JournalEntry(
                    uptimeMs = p[0].toLongOrNull() ?: return@mapNotNull null,
                    origin = p[1].toIntOrNull() ?: 0,
                    ip = p[2],
                    port = p[3].toIntOrNull() ?: 0,
                    host = p[4],
                    errno = p[5].toIntOrNull() ?: 0,
                    portsMask = p[6].toIntOrNull() ?: 0,
                    reason = p[7].toIntOrNull() ?: 0,
                    bytesUp = p[8].toLongOrNull() ?: 0,
                    bytesDown = p[9].toLongOrNull() ?: 0,
                )
            }.toList()
        }
    }
}
