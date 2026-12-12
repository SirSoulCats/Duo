package app.duo.home.vpn

import app.duo.home.vpn.engine.BypassStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Стабильность id режимов/стратегий и JSON «Семейного ключа». */
class VpnModelsTest {

    @Test
    fun `family config json roundtrip`() {
        val cfg = FamilyVpnConfig(
            mode = VpnMode.FAMILY.id,
            strategy = BypassStrategy.DOH_RECORD_SPLIT.id,
            updatedAt = 42L,
            updatedBy = "uid-partner",
        )
        val decoded = FamilyVpnConfig.decode(cfg.encode())
        assertEquals(cfg, decoded)
    }

    @Test
    fun `decode tolerates garbage and unknown fields`() {
        assertNull(FamilyVpnConfig.decode("это не json"))
        assertNull(FamilyVpnConfig.decode(""))
        val decoded = FamilyVpnConfig.decode("""{"mode":"turbo","strategy":"chunked_8b","futureField":1}""")
        assertEquals(VpnMode.TURBO.id, decoded!!.mode)
        assertEquals(BypassStrategy.CHUNKED_8B.id, decoded.strategy)
    }

    @Test
    fun `mode and strategy ids are stable`() {
        assertEquals("smart", VpnMode.SMART.id)
        assertEquals("turbo", VpnMode.TURBO.id)
        assertEquals("family", VpnMode.FAMILY.id)
        assertEquals(VpnMode.SMART, VpnMode.byId(null))
        assertEquals(VpnMode.TURBO, VpnMode.byId("turbo"))
        assertEquals(VpnMode.SMART, VpnMode.byId("nope"))

        assertEquals("tls_record_split", BypassStrategy.TLS_RECORD_SPLIT.id)
        assertEquals(BypassStrategy.DOH_RECORD_SPLIT, BypassStrategy.byId("doh_record_split"))
        assertEquals(BypassStrategy.TLS_RECORD_SPLIT, BypassStrategy.byId(null))
    }
}
