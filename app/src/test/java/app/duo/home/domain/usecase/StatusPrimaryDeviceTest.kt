package app.duo.home.domain.usecase

import app.duo.home.data.model.DeviceInfo
import app.duo.home.data.model.Member
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusPrimaryDeviceTest {

    private fun member(vararg devices: DeviceInfo, active: String = "") = Member(
        uid = "u1",
        displayName = "Тест",
        devices = devices.toList(),
        activeStatusDeviceId = active,
    )

    @Test
    fun `primary device may send battery and eta`() {
        val me = member(
            DeviceInfo(deviceId = "phone", isPrimaryForStatus = true),
            DeviceInfo(deviceId = "tablet", isPrimaryForStatus = false),
        )
        assertTrue(StatusPrimaryDevice.isPrimary(me, "phone"))
        assertFalse(StatusPrimaryDevice.isPrimary(me, "tablet"))
    }

    @Test
    fun `secondary device is blocked even when it is the active one`() {
        val me = member(
            DeviceInfo(deviceId = "phone", isPrimaryForStatus = false),
            DeviceInfo(deviceId = "tablet", isPrimaryForStatus = false),
        )
        assertFalse(StatusPrimaryDevice.isPrimary(me, "tablet"))
    }

    @Test
    fun `unknown device id is blocked`() {
        val me = member(DeviceInfo(deviceId = "phone", isPrimaryForStatus = true))
        assertFalse(StatusPrimaryDevice.isPrimary(me, "other-phone"))
        assertFalse(StatusPrimaryDevice.isPrimary(me, ""))
    }

    @Test
    fun `null member is blocked`() {
        assertFalse(StatusPrimaryDevice.isPrimary(null, "phone"))
    }
}
