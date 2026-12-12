package app.duo.home.vpn.masque

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Разбор SETTINGS сервера в MinimalH2 (in-memory: ByteArrayInputStream/ByteArrayOutputStream,
 * без сети и сокетов). Регрессии:
 *  - RFC 9113 §6.5.2: INITIAL_WINDOW_SIZE корректирует потоковое окно на Δ от65535;
 *  - Cloudflare шлёт нестандартный SETTINGS_MAX_FRAME_SIZE=0 — это НЕ должно
 *    рвать соединение (реконнект-шторм fa4d015 → откат throw).
 */
class MasqueH2Test {

    private fun serverFrame(type: Int, flags: Int, stream: Int, payload: ByteArray): ByteArray {
        val h = ByteArray(9)
        h[0] = ((payload.size shr 16) and 0xFF).toByte()
        h[1] = ((payload.size shr 8) and 0xFF).toByte()
        h[2] = (payload.size and 0xFF).toByte()
        h[3] = type.toByte()
        h[4] = flags.toByte()
        h[5] = ((stream shr 24) and 0x7F).toByte()
        h[6] = ((stream shr 16) and 0xFF).toByte()
        h[7] = ((stream shr 8) and 0xFF).toByte()
        h[8] = (stream and 0xFF).toByte()
        return h + payload
    }

    @Test
    fun `INITIAL_WINDOW_SIZE adjusts stream window by delta`() {
        // SETTINGS id=0x0004, len=4, value=100000 → stream:65535 + (100000-65535) =100000
        val payload = byteArrayOf(0x00, 0x04, 0x00, 0x04, 0x00, 0x01, 0x86.toByte(), 0xA0.toByte())
        val h2 = MinimalH2(ByteArrayInputStream(serverFrame(0x4, 0x0, 0, payload)), ByteArrayOutputStream()) {}
        h2.transportHandshake()
        assertEquals("conn=65535, stream=100000, init=100000, maxFrame=16384", h2.windowState())
    }

    @Test
    fun `zero INITIAL_WINDOW_SIZE drains stream window to zero`() {
        // value=0 → stream:65535 + (0-65535) =0
        val payload = byteArrayOf(0x00, 0x04, 0x00, 0x04, 0x00, 0x00, 0x00, 0x00)
        val h2 = MinimalH2(ByteArrayInputStream(serverFrame(0x4, 0x0, 0, payload)), ByteArrayOutputStream()) {}
        h2.transportHandshake()
        assertEquals("conn=65535, stream=0, init=0, maxFrame=16384", h2.windowState())
    }

    @Test
    fun `unknown settings id is ignored`() {
        // SETTINGS_MAX_CONCURRENT_STREAMS (0x3) =100 — не влияет на окна
        val payload = byteArrayOf(0x00, 0x03, 0x00, 0x04, 0x00, 0x00, 0x00, 0x64)
        val h2 = MinimalH2(ByteArrayInputStream(serverFrame(0x4, 0x0, 0, payload)), ByteArrayOutputStream()) {}
        h2.transportHandshake()
        assertEquals("conn=65535, stream=65535, init=65535, maxFrame=16384", h2.windowState())
    }

    @Test
    fun `non-standard MAX_FRAME_SIZE zero does not break handshake`() {
        // Регрессия fa4d015: Cloudflare шлёт id=0x5 len=2 value=0 — раньше throw
        // рвал соединение на хендшейке (реконнект-шторм «SETTINGS_MAX_FRAME_SIZE=0»)
        val payload = byteArrayOf(0x00, 0x05, 0x00, 0x02, 0x00, 0x00)
        val h2 = MinimalH2(ByteArrayInputStream(serverFrame(0x4, 0x0, 0, payload)), ByteArrayOutputStream()) {}
        h2.transportHandshake() // не бросает → handshake проходит
        assertEquals("conn=65535, stream=65535, init=65535, maxFrame=16384", h2.windowState())
    }

    @Test
    fun `valid MAX_FRAME_SIZE is adopted`() {
        // RFC-валидное значение32768 запоминается (дефолт16384 → видно в снимке)
        val payload = byteArrayOf(0x00, 0x05, 0x00, 0x02, 0x80.toByte(), 0x00)
        val h2 = MinimalH2(ByteArrayInputStream(serverFrame(0x4, 0x0, 0, payload)), ByteArrayOutputStream()) {}
        h2.transportHandshake()
        assertEquals("conn=65535, stream=65535, init=65535, maxFrame=32768", h2.windowState())
    }

    @Test
    fun `handshake acks server settings and completes`() {
        val h2 = MinimalH2(ByteArrayInputStream(serverFrame(0x4, 0x0, 0, ByteArray(0))), ByteArrayOutputStream()) {}
        h2.transportHandshake() // не бросает → ACK отправлен, окна не тронуты
        assertTrue(h2.windowState().contains("conn=65535"))
    }
}
