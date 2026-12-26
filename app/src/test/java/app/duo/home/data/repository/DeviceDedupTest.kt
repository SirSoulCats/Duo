package app.duo.home.data.repository

import app.duo.home.data.model.DeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C2: склейка дублей устройств (data/repository) — чистая логика регистрации. */
class DeviceDedupTest {

    private fun device(
        id: String,
        name: String = "Pixel 8",
        token: String = "",
        primary: Boolean = false,
        activeAt: Long = 0L,
    ) = DeviceInfo(deviceId = id, name = name, fcmToken = token, isPrimaryForStatus = primary, lastActiveAt = activeAt)

    @Test
    fun `first device ever becomes primary and active`() {
        val r = DeviceDedup.register(emptyList(), "", "id1", "Pixel 8", "tok1", now = 100)
        assertTrue(r.isNewDevice)
        assertEquals(0, r.mergedDuplicates)
        assertEquals("id1", r.activeStatusDeviceId)
        assertTrue(r.current.isPrimaryForStatus)
        assertEquals("tok1", r.current.fcmToken)
        assertEquals(100L, r.current.lastActiveAt)
        assertEquals(1, r.devices.size)
    }

    @Test
    fun `returning device keeps primary and falls back to stored token`() {
        val existing = listOf(device("id1", token = "stored", primary = true), device("id2", name = "Galaxy", primary = false))
        val r = DeviceDedup.register(existing, "id1", "id1", "Pixel 8", fcmToken = "", now = 200)
        assertFalse(r.isNewDevice)
        assertEquals(0, r.mergedDuplicates)
        assertEquals("stored", r.current.fcmToken)
        assertTrue(r.current.isPrimaryForStatus)
        assertEquals("id1", r.activeStatusDeviceId)
        assertEquals(2, r.devices.size)
        assertFalse(r.devices.first { it.deviceId == "id2" }.isPrimaryForStatus)
    }

    @Test
    fun `fresh token wins over stored`() {
        val existing = listOf(device("id1", token = "old"))
        val r = DeviceDedup.register(existing, "id1", "id1", "Pixel 8", fcmToken = "fresh", now = 1)
        assertEquals("fresh", r.current.fcmToken)
    }

    @Test
    fun `reinstall with new signature merges same-hardware duplicate and inherits status and token`() {
        // ANDROID_ID сменился при смене подписи: тот же аппарат, новый id.
        val existing = listOf(
            device("old-id", name = "pixel  8", token = "old-token", primary = true, activeAt = 10),
            device("other", name = "iPhone", token = "iphone-token", activeAt = 20),
        )
        val r = DeviceDedup.register(existing, "old-id", "new-id", "Pixel 8", fcmToken = "", now = 300)
        assertFalse(r.isNewDevice)
        assertEquals(1, r.mergedDuplicates)
        assertEquals("new-id", r.activeStatusDeviceId)
        assertTrue(r.current.isPrimaryForStatus)
        assertEquals("old-token", r.current.fcmToken)
        // Дубль удалён, чужой аппарат цел.
        assertEquals(listOf("new-id", "other"), r.devices.map { it.deviceId }.sorted())
        assertFalse(r.devices.first { it.deviceId == "other" }.isPrimaryForStatus)
    }

    @Test
    fun `token inherited from most recently active duplicate`() {
        val existing = listOf(
            device("d1", token = "older", activeAt = 10),
            device("d2", token = "newer", activeAt = 99),
        )
        val r = DeviceDedup.register(existing, "d1", "d3", "Pixel 8", fcmToken = "", now = 1)
        assertEquals(2, r.mergedDuplicates)
        assertEquals("newer", r.current.fcmToken)
        assertTrue(r.current.isPrimaryForStatus) // ни у кого не было primary — наследование от дублей не даёт, но первая регистрация среди… d3 становится активным по activeStatus дубликата
    }

    @Test
    fun `active status stays on another existing device`() {
        val existing = listOf(device("id1", name = "Pixel 8"), device("id2", name = "Galaxy", primary = true))
        val r = DeviceDedup.register(existing, "id2", "id1", "Pixel 8", fcmToken = "t", now = 1)
        assertEquals("id2", r.activeStatusDeviceId)
        assertFalse(r.current.isPrimaryForStatus)
        assertTrue(r.devices.first { it.deviceId == "id2" }.isPrimaryForStatus)
    }

    @Test
    fun `same hardware normalizes case and whitespace but not blanks`() {
        assertTrue(DeviceDedup.sameHardware("Pixel  8", " pixel 8 "))
        assertTrue(DeviceDedup.sameHardware("PIXEL 8", "Pixel\t8"))
        assertFalse(DeviceDedup.sameHardware("", ""))
        assertFalse(DeviceDedup.sameHardware(" ", "Pixel 8"))
        assertFalse(DeviceDedup.sameHardware("Pixel 8", "Pixel 9"))
    }
}
