package app.duo.home.data.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

/** Парсер nativeStats: masque/mtcp-срез (диагностика «4 не работает»). */
class NativeStatsMasqueTest {

    @Test
    fun `parses masque and mtcp slice from stats line`() {
        val line = "tun_rx_pkts=1 tcp_created=4 tg_errno=0 socks_up=10 socks_down=20 " +
            "masque=1 masque_src=3232235778 mtcp_act=5 mtcp_syn=2 mtcp_est=3 mtcp_full=7"
        val st = NativeStats.parse(line)
        assertEquals(1, st.masqueEnabled)
        assertEquals(3232235778L, st.masqueSrc)
        assertEquals(5, st.mtcpAct)
        assertEquals(2, st.mtcpSyn)
        assertEquals(3, st.mtcpEst)
        assertEquals(7L, st.mtcpFull)
    }

    @Test
    fun `missing masque keys default to zero`() {
        val st = NativeStats.parse("tun_rx_pkts=42")
        assertEquals(42L, st.tunRxPkts)
        assertEquals(0, st.masqueEnabled)
        assertEquals(0L, st.masqueSrc)
        assertEquals(0, st.mtcpAct)
        assertEquals(0L, st.mtcpFull)
    }
}
