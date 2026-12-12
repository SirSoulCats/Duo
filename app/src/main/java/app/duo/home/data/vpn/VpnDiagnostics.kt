package app.duo.home.data.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import app.duo.home.BuildConfig
import app.duo.home.vpn.DuoVpnService
import app.duo.home.vpn.VpnBlockcheck
import app.duo.home.vpn.masque.MasqueTunnel
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Одноклик-самодиагностика VPN (кнопка «📋 Скопировать лог самодиагностики» в VpnScreen):
 * self-test нативного движка (порт 10808, SOCKS5 RFC 1928), DNS и состояние сервиса,
 * структурированный отчёт, копирование в буфер обмена.
 */
object VpnDiagnostics {

    suspend fun runAndCopyDiagnostics(context: Context): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        sb.appendLine("=== DUO NATIVE VPN DIAGNOSTIC REPORT [${BuildConfig.VERSION_NAME} · ${BuildConfig.GIT_SHA}] ===")
        sb.appendLine("Timestamp: $time")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("--------------------------------------------")

        // 1. Native Port Check
        sb.appendLine("[1] NATIVE SOCKS5 PORT (127.0.0.1:10808):")
        sb.appendLine(checkPortListening(10808))

        // 2. SOCKS5 RFC 1928 Handshake
        sb.appendLine()
        sb.appendLine("[2] SOCKS5 RFC 1928 HANDSHAKE (googlevideo.com:443):")
        sb.appendLine(testSocks5Handshake())

        // 3. DNS Resolution
        sb.appendLine()
        sb.appendLine("[3] DNS RESOLUTION:")
        sb.appendLine(testDnsResolution("youtube.com"))
        sb.appendLine(testDnsResolution("discord.com"))
        sb.appendLine(testDnsResolution("telegram.org"))

        // 4. Native Engine Status
        sb.appendLine()
        sb.appendLine("[4] NATIVE TUNNEL STATE:")
        sb.appendLine("  - Is Running: ${DuoVpnService.isRunning}")
        sb.appendLine("  - Active Strategy: ${DuoVpnService.activeStrategyName}")

        // 5. Живая статистика нативного движка (nativeStats → NativeStats)
        val st = runCatching { NativeStats.parse(DuoVpnNative.nativeStats()) }
            .getOrDefault(NativeStats())
        sb.appendLine()
        sb.appendLine("[5] LIVE NATIVE STATS (tun + proxy):")
        sb.appendLine(formatNativeStats(st))

        // 6. Blockcheck: скачивание >40 КБ вместо пинга (методика zapret/blockcheck)
        // При masque=0 (окно реконнекта H2/после стопа) пробы идут direct под
        // блоком — вердикты «таймаут/завис» не показательны, помечаем явно.
        val bcNote = if (st.masqueEnabled == 0) ", masque ВЫКЛ — пробы direct под блоком" else ""
        sb.appendLine()
        sb.appendLine("[6] BLOCKCHECK (>40 КБ, 2 пробы, худший вердикт$bcNote):")
        VpnBlockcheck.run().forEach { r ->
            val extra = if (r.detail.isNotEmpty()) " (${r.detail})" else ""
            sb.appendLine("  ${r.emoji} ${r.label}: ${r.verdict}$extra")
        }

        // 7. Журнал соединений нативного движка (последние ~200 записей)
        sb.appendLine()
        sb.appendLine("[7] CONNECTION JOURNAL (tun-tcp и SOCKS, новые снизу):")
        sb.appendLine(formatJournal())

        sb.appendLine("[8] WARP MASQUE (второй транспорт, H2/TCP):")
        sb.appendLine(" ${masqueSummary()}")
        val mtcp = runCatching { DuoVpnNative.nativeMtcpSessions() }.getOrDefault("")
            .trim().trimEnd(';')
        sb.appendLine("  сессии: ${mtcp.ifEmpty { "(нет активных)" }}")

        sb.appendLine("============================================")

        val report = sb.toString()

        withContext(Dispatchers.Main) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Duo_VPN_Diagnostic_Log", report)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(context, "Лог диагностики скопирован в буфер обмена!", Toast.LENGTH_LONG).show()
        }

        report
    }

    private fun checkPortListening(port: Int): String {
        return try {
            Socket().use { socket ->
                val t0 = SystemClock.elapsedRealtime()
                socket.connect(InetSocketAddress("127.0.0.1", port), 400)
                val ms = SystemClock.elapsedRealtime() - t0
                "  ✅ NATIVE ENGINE LISTENING (Connected in ${ms}ms)"
            }
        } catch (e: Exception) {
            "  ❌ PORT CLOSED (${e.javaClass.simpleName}: ${e.message})"
        }
    }

    /** Секция [5]: строки статистики из nativeStats(). */
    private fun formatNativeStats(st: NativeStats): String {
        val tg = st.tgPorts
        fun pf(i: Int) = "${tg[i].first}/${tg[i].second}"
        return buildString {
            appendLine("  - Прокачано всего: ${st.totalBytes} Б (tun ↑${st.tunRxBytes}/↓${st.tunTxBytes}, SOCKS ↑${st.socksUp}/↓${st.socksDown})")
            appendLine("  - Пакеты tun: rx ${st.tunRxPkts} / tx ${st.tunTxPkts}")
            appendLine("  - TCP-сессии: активно ${st.tcpActive} (пик ${st.tcpPeak}) · создано ${st.tcpCreated} · закрыто: FIN ${st.tcpFin} · RST ${st.tcpRst} · connect-fail ${st.tcpCfail} · idle ${st.tcpIdle}")
            appendLine("  - DNS: видно ${st.dnsSeen} · перенаправлено ${st.dnsOk} · ошибок ${st.dnsErr}")
            appendLine("  - QUIC отброшен: ${st.quic}")
            appendLine("  - SOCKS/HTTP-клиенты: ${st.socks} (ok ${st.socksOk} · fail ${st.socksFail}) · desync-применений ${st.desync}")
            appendLine("  - TG-сессий: ${st.tgSessions} · failover 80=${pf(0)} 5222=${pf(1)} 8888=${pf(2)} 443=${pf(3)} · последний errno ${st.tgErrno}")
            appendLine("  - MASQUE-маршрут: enabled ${st.masqueEnabled} · src ${st.masqueSrc} · mtcp-стол ${st.mtcpAct} (syn ${st.mtcpSyn} · est ${st.mtcpEst}) · «стол полон» ${st.mtcpFull} · ответы без сессии ${st.mtcpUnmatched}")
        }
    }

    /** Секция [7]: журнал nativeJournal() с wall-временем (uptime → часы устройства). */
    private fun formatJournal(): String {
        val raw = runCatching { DuoVpnNative.nativeJournal() }.getOrDefault("")
        val entries = JournalEntry.parseAll(raw)
        if (entries.isEmpty()) return "  (пусто)"
        val nowWall = System.currentTimeMillis()
        val nowUptime = SystemClock.uptimeMillis()
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return buildString {
            entries.takeLast(60).forEach { e ->
                val time = fmt.format(Date(e.wallAt(nowWall, nowUptime)))
                val target = e.targetLabel + if (e.port > 0) ":${e.port}" else ""
                val bytes = "↑${e.bytesUp}/↓${e.bytesDown}"
                val errno = if (e.errno != 0) " errno=${e.errno}" else ""
                appendLine("  $time [${e.originLabel}] $target → ${e.reasonLabel} · порты ${e.portsLabel} · $bytes$errno")
            }
            if (entries.size > 60) appendLine("  … ещё ${entries.size - 60} записей (полный журнал — nativeJournal)")
        }
    }

    /** Секция [8]: состояние H2-туннеля MASQUE (второй транспорт). */
    private fun masqueSummary(): String {
        val st = MasqueTunnel.status.value
        val state = when (st.state) {
            MasqueTunnel.State.IDLE ->
                if (st.wanted) "выключен (включится со стартом VPN)" else "выключен"
            MasqueTunnel.State.REGISTERING ->
                "регистрация устройства WARP…" + st.phase.takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
            MasqueTunnel.State.CONNECTING -> "подключение…"
            MasqueTunnel.State.UP -> "ПОДНЯТ ${st.endpoint}"
            MasqueTunnel.State.RECONNECTING ->
                "реконнект #${st.reconnects}: ${st.lastError.ifEmpty { "…" }}"
        }
        return buildString {
            append(state)
            // Ошибка текущей/прошлой попытки: в RECONNECTING она уже в state, а в
            // REGISTERING (реконнект крутится по кругу) раньше была не видна вовсе
            if (st.lastError.isNotEmpty() &&
                (st.state == MasqueTunnel.State.REGISTERING ||
                    st.state == MasqueTunnel.State.CONNECTING)
            ) {
                append(" · последняя ошибка: ${st.lastError}")
            }
            if (st.tunnelV4.isNotEmpty()) append(" · туннельный IP ${st.tunnelV4}")
            if (st.packetsOut + st.packetsIn > 0) {
                append(" · пакеты ↑${st.packetsOut}/↓${st.packetsIn}")
                append(" · байты ↑${st.bytesUp}/↓${st.bytesDown}")
            }
        }
    }

    private fun testSocks5Handshake(): String {
        return try {
            Socket().use { socket ->
                socket.soTimeout = 2000
                socket.connect(InetSocketAddress("127.0.0.1", 10808), 1000)
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                // Step A: Greeting
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()

                val authResp = ByteArray(2)
                val readAuth = input.read(authResp)
                if (readAuth != 2 || authResp[0] != 0x05.toByte() || authResp[1] != 0x00.toByte()) {
                    return "  ❌ Greeting Failed"
                }

                // Step B: Connect domain
                val domain = "googlevideo.com".toByteArray()
                val req = ByteArray(7 + domain.size)
                req[0] = 0x05; req[1] = 0x01; req[2] = 0x00; req[3] = 0x03
                req[4] = domain.size.toByte()
                System.arraycopy(domain, 0, req, 5, domain.size)
                req[5 + domain.size] = 0x01.toByte()
                req[6 + domain.size] = 0xBB.toByte() // 443

                out.write(req)
                out.flush()

                val connResp = ByteArray(10)
                val readConn = input.read(connResp)
                if (readConn >= 4 && connResp[0] == 0x05.toByte() && connResp[1] == 0x00.toByte()) {
                    "  ✅ Native SOCKS5 Handshake & Upstream Established!"
                } else {
                    "  ❌ SOCKS5 Connect Rejected: Code ${connResp.getOrNull(1)}"
                }
            }
        } catch (e: Exception) {
            "  ❌ SOCKS5 Test Error: ${e.message}"
        }
    }

    private fun testDnsResolution(host: String): String {
        return try {
            val start = System.currentTimeMillis()
            val addresses = InetAddress.getAllByName(host)
            val took = System.currentTimeMillis() - start
            "  - $host -> [${addresses.joinToString { it.hostAddress ?: "" }}] (${took}ms)"
        } catch (e: Exception) {
            "  - $host -> ❌ FAILED (${e.message})"
        }
    }
}
