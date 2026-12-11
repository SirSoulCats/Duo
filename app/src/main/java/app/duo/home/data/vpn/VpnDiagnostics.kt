package app.duo.home.data.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import app.duo.home.vpn.DuoVpnService
import app.duo.home.vpn.engine.ProxyProto
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Одноклик-самодиагностика VPN (кнопка «📋 Скопировать лог самодиагностики» в VpnScreen):
 * сквозной self-test всех подсистем, структурированный отчёт с hex-дампами, копирование
 * в буфер обмена.
 *
 * Сокетные проверки — на [Dispatchers.IO] с жёсткими таймаутами; сборка отчёта вынесена в
 * чистую функцию [buildReport] (без сети и Android — юнит-тест [VpnDiagnosticsTest]).
 */
object VpnDiagnostics {

    /** Собрать отчёт, скопировать его в буфер обмена (главный поток) и вернуть текст. */
    suspend fun runAndCopyDiagnostics(context: Context): String = withContext(Dispatchers.IO) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        val device = "${Build.MANUFACTURER} ${Build.MODEL} " +
            "(Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})"

        // 1..4 — локальные сокетные проверки движков
        val port10808 = checkPortListening(10808)
        val port10809 = checkPortListening(10809)
        val socks5 = testSocks5Handshake()
        val upstream = testTelegramUpstream()
        val dpi = testDpiBypassEngine()

        // 5 — DNS
        val dns = listOf("youtube.com", "discord.com", "web.telegram.org").map { testDnsResolution(it) }

        // 6 — состояние сервиса (геттер droppedQuic принудительно выгружает буфер счётчиков)
        val report = buildReport(
            timestamp = timestamp,
            device = device,
            port10808 = port10808,
            port10809 = port10809,
            socks5 = socks5,
            upstream = upstream,
            dpi = dpi,
            dns = dns,
            running = DuoVpnService.isRunning,
            strategy = DuoVpnService.activeStrategyName,
            rx = DuoVpnService.rxPackets,
            tx = DuoVpnService.txPackets,
            quic = DuoVpnService.droppedQuic,
        )

        withContext(Dispatchers.Main) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Duo_VPN_Diagnostic_Log", report))
            Toast.makeText(context, "Лог диагностики скопирован в буфер обмена!", Toast.LENGTH_LONG).show()
        }
        report
    }

    /**
     * Чистая сборка отчёта из уже полученных строк-результатов — без сокетов и Android-API
     * (единственный метод, который трогает юнит-тест).
     */
    internal fun buildReport(
        timestamp: String,
        device: String,
        port10808: String,
        port10809: String,
        socks5: String,
        upstream: String,
        dpi: String,
        dns: List<String>,
        running: Boolean,
        strategy: String,
        rx: Long,
        tx: Long,
        quic: Long,
    ): String = buildString {
        appendLine("=== DUO VPN DIAGNOSTIC REPORT [v0.8.3.3] ===")
        appendLine("Timestamp: $timestamp")
        appendLine("Device: $device")
        appendLine("--------------------------------------------")
        appendLine("[1] LOCAL PORTS BINDING:")
        appendLine("  - TG WS Proxy (10808): $port10808")
        appendLine("  - DPI Bypass (10809): $port10809")
        appendLine()
        appendLine("[2] SOCKS5 RFC 1928 HANDSHAKE (127.0.0.1:10808):")
        appendLine(socks5)
        appendLine()
        appendLine("[3] TELEGRAM WS UPSTREAM (wss://kws2.web.telegram.org/apiws):")
        appendLine(upstream)
        appendLine()
        appendLine("[4] DPI BYPASS ENGINE (127.0.0.1:10809):")
        appendLine(dpi)
        appendLine()
        appendLine("[5] DNS RESOLUTION:")
        dns.forEach { appendLine(it) }
        appendLine()
        appendLine("[6] VPN SERVICE STATUS:")
        appendLine("  - Is Running: $running")
        appendLine("  - Active Strategy: $strategy")
        appendLine("  - Forwarder Packets: RX=$rx, TX=$tx, Dropped QUIC=$quic")
        appendLine("============================================")
    }

    /** Hex-дамп байтов: «05 00 00 01 …» — без знаковых сюрпризов (0xFF → FF). */
    internal fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    // ------------------------------------------------------------ сокетные проверки

    private fun checkPortListening(port: Int): String {
        return try {
            val started = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 400)
                "✅ LISTENING (Connected in ${System.currentTimeMillis() - started}ms)"
            }
        } catch (e: Exception) {
            "❌ CLOSED / NOT BOUND (${e.javaClass.simpleName}: ${e.message})"
        }
    }

    /**
     * Полный RFC 1928-handshake через локальный прокси 10808: приветствие → немедленный
     * `05 00` → CONNECT 149.154.167.50:443 (DC2) → немедленный success-ответ до пайпа.
     */
    private fun testSocks5Handshake(): String {
        return try {
            Socket().use { socket ->
                socket.soTimeout = 1500
                socket.connect(InetSocketAddress("127.0.0.1", 10808), 1000)
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                // A: приветствие [05 01 00] → [05 00]
                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val greeting = ProxyProto.readFully(input, 2)
                if (greeting == null || greeting[0].toInt() != 0x05 || greeting[1].toInt() != 0x00) {
                    return "  ❌ Greeting Failed. Got ${hex(greeting ?: byteArrayOf())} (Expected: 05 00)"
                }

                // B: CONNECT 149.154.167.50:443 (ATYP=IPv4, порт 0x01BB)
                val connectReq = byteArrayOf(
                    0x05, 0x01, 0x00, 0x01,
                    149.toByte(), 154.toByte(), 167.toByte(), 50.toByte(),
                    0x01.toByte(), 0xBB.toByte(),
                )
                out.write(connectReq)
                out.flush()
                val reply = ProxyProto.readFully(input, 10)
                if (reply != null && reply[0].toInt() == 0x05 && reply[1].toInt() == 0x00) {
                    "  ✅ RFC 1928 Handshake Success! Response: ${hex(reply)}"
                } else {
                    "  ❌ Connect Failed. Data=${hex(reply ?: byteArrayOf())}"
                }
            }
        } catch (e: Exception) {
            "  ❌ Handshake Error: ${e.javaClass.simpleName} - ${e.message}"
        }
    }

    /**
     * Доступность облака Telegram **тем же путём, что и апстрим WS** — через локальный
     * DPI-движок `127.0.0.1:10809` (прямое подключение к kws-подсетям режется ТСПУ).
     */
    private fun testTelegramUpstream(): String {
        return try {
            val start = System.currentTimeMillis()
            val client = OkHttpClient.Builder()
                .proxy(java.net.Proxy(java.net.Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 10809)))
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url("https://kws2.web.telegram.org/apiws")
                .header("Sec-WebSocket-Protocol", "binary")
                .build()
            client.newCall(request).execute().use { response ->
                val took = System.currentTimeMillis() - start
                "  ✅ Cloud Reachable via DPI Bypass in ${took}ms (HTTP ${response.code} ${response.message})"
            }
        } catch (e: Exception) {
            "  ❌ Upstream Failed: ${e.javaClass.simpleName} - ${e.message}"
        }
    }

    /** HTTP CONNECT через DPI-движок 10809: «200 Connection Established» = движок жив. */
    private fun testDpiBypassEngine(): String {
        return try {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.soTimeout = 2500
                socket.connect(InetSocketAddress("127.0.0.1", 10809), 1000)
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                val req = "CONNECT googlevideo.com:443 HTTP/1.1\r\nHost: googlevideo.com:443\r\n\r\n"
                out.write(req.toByteArray(Charsets.US_ASCII))
                out.flush()

                val buf = ByteArray(128)
                val read = input.read(buf)
                val resp = if (read > 0) String(buf, 0, read, Charsets.US_ASCII) else ""
                val took = System.currentTimeMillis() - start

                if (resp.contains("200 Connection Established", ignoreCase = true) ||
                    resp.contains("200 OK", ignoreCase = true)
                ) {
                    "  ✅ CONNECT googlevideo.com:443 -> 200 OK (${took}ms)"
                } else {
                    "  ⚠️ Unexpected Response (${took}ms): ${resp.lines().firstOrNull()}"
                }
            }
        } catch (e: Exception) {
            "  ❌ Bypass Engine Error: ${e.javaClass.simpleName} - ${e.message}"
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
