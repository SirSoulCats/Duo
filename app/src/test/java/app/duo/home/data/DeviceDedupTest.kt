package app.duo.home.data

import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.repository.DeviceDedup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceDedupTest {
    private val old = DeviceInfo(deviceId = "old-id", name = "Nothing A063", fcmToken = "tok-old", isPrimaryForStatus = true, lastActiveAt = 100L)
    private val tablet = DeviceInfo(deviceId = "tab", name = "Samsung SM-X200", fcmToken = "tok-tab", lastActiveAt = 50L)

    @Test
    fun `reinstalled phone with new id replaces its old copy and inherits primary`() {
        val r = DeviceDedup.register(listOf(old, tablet), activeStatusDeviceId = "old-id", deviceId = "new-id", deviceName = "Nothing A063", fcmToken = "", now = 200L)
        assertEquals(listOf("tab", "new-id"), r.devices.map { it.deviceId })
        assertEquals("new-id", r.activeStatusDeviceId)
        assertTrue(r.current.isPrimaryForStatus)
        assertEquals("tok-old", r.current.fcmToken) // токен унаследован, пока свой не пришёл
        assertEquals(1, r.mergedDuplicates)
        assertFalse(r.isNewDevice)
    }

    @Test
    fun `genuinely new phone is added without touching others`() {
        val r = DeviceDedup.register(listOf(old), activeStatusDeviceId = "old-id", deviceId = "p2", deviceName = "Pixel 9", fcmToken = "t2", now = 1L)
        assertEquals(listOf("old-id", "p2"), r.devices.map { it.deviceId })
        assertEquals("old-id", r.activeStatusDeviceId)
        assertTrue(r.isNewDevice)
        assertFalse(r.current.isPrimaryForStatus)
    }

    @Test
    fun `first device becomes primary and same id just refreshes`() {
        val first = DeviceDedup.register(emptyList(), "", "a", "Nothing A063", "t", 1L)
        assertTrue(first.current.isPrimaryForStatus); assertEquals("a", first.activeStatusDeviceId); assertTrue(first.isNewDevice)
        val again = DeviceDedup.register(first.devices, "a", "a", "Nothing A063", "", 2L)
        assertEquals(1, again.devices.size); assertEquals("t", again.current.fcmToken); assertFalse(again.isNewDevice)
    }

    @Test
    fun `same hardware compares names loosely`() {
        assertTrue(DeviceDedup.sameHardware("Nothing  A063", "nothing a063 "))
        assertFalse(DeviceDedup.sameHardware("", ""))
    }
}
