package app.duo.home.vpn.warp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AmneziaWG-ретрансляция: мусорные UDP-пакеты (Jc=4) и структурно валидный
 * WireGuard initiation/response. Только байты в памяти — без сокетов.
 */
class AmneziaWgUdpRelayTest {

    @Test
    fun `junk packets are four and sized 64 to 128`() {
        val junk = AmneziaWgUdpRelay.buildAmneziaJunkPackets()
        assertEquals(AmneziaWgUdpRelay.JUNK_COUNT, junk.size)
        assertEquals(4, junk.size) // Jc=4
        junk.forEach { packet -> assertTrue("size=${packet.size}", packet.size in 64..128) }
    }

    @Test
    fun `junk packets are deterministic for the same seed`() {
        val a = AmneziaWgUdpRelay.buildAmneziaJunkPackets(seed = 42L)
        val b = AmneziaWgUdpRelay.buildAmneziaJunkPackets(seed = 42L)
        assertEquals(a.size, b.size)
        for (i in a.indices) {
            assertArrayEquals("packet $i", a[i], b[i])
        }
    }

    @Test
    fun `wg initiation is 148 bytes with type one and zero reserved`() {
        val msg = AmneziaWgUdpRelay.buildWgInitiation()
        assertEquals(AmneziaWgUdpRelay.WG_INITIATION_SIZE, msg.size)
        assertEquals(148, msg.size)
        // type = 1 little-endian
        assertEquals(1, msg[0].toInt() and 0xFF)
        assertEquals(0, msg[1].toInt())
        assertEquals(0, msg[2].toInt())
        assertEquals(0, msg[3].toInt())
        // reserved (4..7) — нули
        for (i in 4..7) assertEquals("reserved[$i]", 0, msg[i].toInt())
        // «шифрованная» часть не пустая (случайные байты)
        assertTrue(msg.copyOfRange(8, msg.size).any { it != 0.toByte() })
    }

    @Test
    fun `wg initiation is deterministic for the same seed`() {
        val a = AmneziaWgUdpRelay.buildWgInitiation(seed = 7L)
        val b = AmneziaWgUdpRelay.buildWgInitiation(seed = 7L)
        assertArrayEquals(a, b)
    }

    @Test
    fun `wg response validation accepts only 92 bytes with type two`() {
        val ok = ByteArray(AmneziaWgUdpRelay.WG_RESPONSE_SIZE)
        ok[0] = AmneziaWgUdpRelay.WG_TYPE_RESPONSE.toByte()
        assertTrue(AmneziaWgUdpRelay.isValidWgResponse(ok))

        val wrongType = ByteArray(AmneziaWgUdpRelay.WG_RESPONSE_SIZE)
        wrongType[0] = 4
        assertFalse(AmneziaWgUdpRelay.isValidWgResponse(wrongType))

        val wrongSize = ByteArray(91)
        wrongSize[0] = AmneziaWgUdpRelay.WG_TYPE_RESPONSE.toByte()
        assertFalse(AmneziaWgUdpRelay.isValidWgResponse(wrongSize))
    }
}
