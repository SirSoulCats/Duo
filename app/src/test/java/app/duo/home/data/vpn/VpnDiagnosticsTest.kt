package app.duo.home.data.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Сборка отчёта самодиагностики — чистая функция, без сокетов, Android и реальной сети
 * (правило тестов проекта: только in-memory).
 */
class VpnDiagnosticsTest {

    @Test
    fun `report has header all six sections and packet counters`() {
        val report = VpnDiagnostics.buildReport(
            timestamp = "2026-12-10 12:00:00.000",
            device = "Test Device (Android 14, SDK 34)",
            port10808 = "✅ LISTENING (Connected in 1ms)",
            port10809 = "❌ CLOSED / NOT BOUND (ConnectException: Connection refused)",
            socks5 = "  ✅ RFC 1928 Handshake Success! Response: 05 00 00 01 00 00 00 00 10 00",
            directDc = "  ✅ DC2 Reachable directly in 120ms",
            dpi = "  ✅ CONNECT googlevideo.com:443 -> 200 OK (45ms)",
            dns = listOf(
                "  - youtube.com -> [142.250.191.14] (10ms)",
                "  - discord.com -> [162.159.128.233] (12ms)",
            ),
            running = true,
            strategy = "TLS_RECORD_SPLIT",
            sessions = 3,
            rx = 42L,
            tx = 24L,
            quic = 7L,
        )

        assertTrue(report.contains("=== DUO VPN DIAGNOSTIC REPORT [v0.8.3.5] ==="))
        assertTrue(report.contains("Timestamp: 2026-12-10 12:00:00.000"))
        assertTrue(report.contains("Device: Test Device (Android 14, SDK 34)"))
        assertTrue(report.contains("[1] LOCAL PORTS BINDING:"))
        assertTrue(report.contains("[2] SOCKS5 RFC 1928 HANDSHAKE (127.0.0.1:10808):"))
        assertTrue(report.contains("[3] TELEGRAM DIRECT MTPROTO DC2"))
        assertTrue(report.contains("[4] DPI BYPASS ENGINE (127.0.0.1:10809):"))
        assertTrue(report.contains("[5] DNS RESOLUTION:"))
        assertTrue(report.contains("[6] VPN SERVICE STATUS:"))
        assertTrue(report.contains("  - Is Running: true"))
        assertTrue(report.contains("  - Active Strategy: TLS_RECORD_SPLIT"))
        assertTrue(report.contains("TCP Stack: Sessions=3, RX=42, TX=24, Dropped QUIC=7"))
        assertTrue(report.contains("youtube.com"))
        assertTrue(report.contains("discord.com"))
        assertTrue(report.trimEnd().endsWith("============================================"))
    }

    @Test
    fun `hex dumps bytes as unsigned two digit pairs`() {
        assertEquals("05 00 FF", VpnDiagnostics.hex(byteArrayOf(0x05, 0x00, 0xFF.toByte())))
        assertEquals("", VpnDiagnostics.hex(ByteArray(0)))
    }
}
