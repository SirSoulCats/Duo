package app.duo.home.vpn

import app.duo.home.vpn.engine.TelegramDc
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Определение DC Telegram: подсети и расшифровка заголовка MTProto Obfuscated2
 * (AES/CTR по байтам 56..63, Short LE по смещению 60). Всё в памяти, без сокетов.
 */
class TelegramDcTest {

    @Test
    fun `dc subnets are matched with the right precedence`() {
        // Точный адрес DC3 внутри /24 DC1
        assertEquals(3, TelegramDc.dcForIpv4("149.154.175.100"))
        // /24 → DC1
        assertEquals(1, TelegramDc.dcForIpv4("149.154.175.1"))
        assertEquals(1, TelegramDc.dcForIpv4("149.154.175.255"))
        // 164.0/22 (DC4) лежит внутри 160.0/20 (DC2) — проверяем первым
        assertEquals(4, TelegramDc.dcForIpv4("149.154.164.1"))
        assertEquals(4, TelegramDc.dcForIpv4("149.154.167.254"))
        // Остаток 160.0/20 — DC2
        assertEquals(2, TelegramDc.dcForIpv4("149.154.160.1"))
        assertEquals(2, TelegramDc.dcForIpv4("149.154.174.9"))
        assertEquals(2, TelegramDc.dcForIpv4("95.161.64.1"))
        assertEquals(2, TelegramDc.dcForIpv4("95.161.79.254"))
        // 91.108.x
        assertEquals(4, TelegramDc.dcForIpv4("91.108.4.1"))
        assertEquals(4, TelegramDc.dcForIpv4("91.108.7.255"))
        assertEquals(5, TelegramDc.dcForIpv4("91.108.8.1"))
        assertEquals(5, TelegramDc.dcForIpv4("91.108.11.1"))
        assertEquals(5, TelegramDc.dcForIpv4("91.108.12.1"))
        assertEquals(5, TelegramDc.dcForIpv4("91.108.15.255"))
    }

    @Test
    fun `non telegram addresses and garbage return null`() {
        assertNull(TelegramDc.dcForIpv4("8.8.8.8"))
        assertNull(TelegramDc.dcForIpv4("127.0.0.1"))
        assertNull(TelegramDc.dcForIpv4("149.154.176.1")) // вне всех подсетей
        assertNull(TelegramDc.dcForIpv4("not-an-ip"))
        assertNull(TelegramDc.dcForIpv4("999.1.1.1"))
    }

    @Test
    fun `gateway url is derived from dc with coercion`() {
        assertEquals("wss://kws1.web.telegram.org/apiws", TelegramDc.gatewayForDc(1))
        assertEquals("wss://kws3.web.telegram.org/apiws", TelegramDc.gatewayForDc(3))
        assertEquals("wss://kws5.web.telegram.org/apiws", TelegramDc.gatewayForDc(5))
        // вне диапазона — безопасный дефолт
        assertEquals("wss://kws1.web.telegram.org/apiws", TelegramDc.gatewayForDc(0))
        assertEquals("wss://kws5.web.telegram.org/apiws", TelegramDc.gatewayForDc(42))
    }

    @Test
    fun `extract dc from obfuscated2 header`() {
        assertEquals(3, TelegramDc.extractTelegramDc(buildHeader(dc = 3)))
        assertEquals(1, TelegramDc.extractTelegramDc(buildHeader(dc = 1)))
        // abs() — в заголовке DC передаётся со знаком
        assertEquals(2, TelegramDc.extractTelegramDc(buildHeader(dc = -2)))
        assertEquals(5, TelegramDc.extractTelegramDc(buildHeader(dc = -5)))
    }

    @Test
    fun `extract dc rejects out of range and short headers`() {
        assertNull(TelegramDc.extractTelegramDc(buildHeader(dc = 0)))
        assertNull(TelegramDc.extractTelegramDc(buildHeader(dc = 6)))
        assertNull(TelegramDc.extractTelegramDc(buildHeader(dc = -9)))
        assertNull(TelegramDc.extractTelegramDc(ByteArray(10)))
        assertNull(TelegramDc.extractTelegramDc(ByteArray(0)))
    }

    @Test
    fun `telegram host classification`() {
        assertTrue(TelegramDc.isTelegramHost("web.telegram.org"))
        assertTrue(TelegramDc.isTelegramHost("API.WEB.TELEGRAM.ORG"))
        assertTrue(TelegramDc.isTelegramHost("t.me"))
        assertTrue(TelegramDc.isTelegramHost("telegram.me"))
        assertFalse(TelegramDc.isTelegramHost("www.youtube.com"))
        assertFalse(TelegramDc.isTelegramHost("telegram.org.example.com"))
    }

    /**
     * Собирает валидный 64-байтовый заголовок Obfuscated2 для [dc]:
     * ключ (8..39), IV (40..55), шифртекст 56..63 = plain XOR AES-CTR-кейстрим.
     */
    private fun buildHeader(dc: Int): ByteArray {
        val header = ByteArray(64)
        for (i in 8..39) header[i] = (i * 13 + 7).toByte()
        for (i in 40..55) header[i] = (i * 5 + 1).toByte()

        val key = SecretKeySpec(header.copyOfRange(8, 40), "AES")
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(header, 40, 16))
        val keystream = cipher.doFinal(ByteArray(64)) // CTR: encrypt(zeros) = кейстрим

        val plain = ByteArray(64)
        plain[56] = 0x11; plain[57] = 0x22; plain[58] = 0x33; plain[59] = 0x44
        plain[60] = (dc and 0xFF).toByte()
        plain[61] = ((dc shr 8) and 0xFF).toByte()
        plain[62] = 0x55; plain[63] = 0x66
        for (i in 56..63) header[i] = (plain[i].toInt() xor keystream[i].toInt()).toByte()
        return header
    }
}
