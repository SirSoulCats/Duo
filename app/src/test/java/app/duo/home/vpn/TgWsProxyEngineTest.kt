package app.duo.home.vpn

import app.duo.home.vpn.engine.TgWsProxyEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Desync-сплит заголовка MTProto (спека v0.8.3.5): чистая функция над byte[] —
 * без сокетов, Android и реальной сети (правило тестов проекта).
 */
class TgWsProxyEngineTest {

    @Test
    fun `mtproto header splits into first 2 bytes and rest losslessly`() {
        val header = ByteArray(64) { i -> (i * 3 + 7).toByte() }

        val (head, tail) = TgWsProxyEngine.splitHeader(header)

        assertEquals(2, head.size)
        assertEquals(62, tail.size)
        assertArrayEquals(header, head + tail)
    }

    @Test
    fun `short header is not split into empty parts`() {
        val (head1, tail1) = TgWsProxyEngine.splitHeader(byteArrayOf(0x16))
        assertArrayEquals(byteArrayOf(0x16), head1 + tail1)

        val header2 = byteArrayOf(0x16, 0x03)
        val (head2, tail2) = TgWsProxyEngine.splitHeader(header2)
        assertEquals(1, head2.size)
        assertEquals(1, tail2.size)
        assertArrayEquals(header2, head2 + tail2)
    }
}
