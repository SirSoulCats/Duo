package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun `parseVersion understands release tags`() {
        assertEquals(listOf(0, 8, 3), AppUpdater.parseVersion("v0.8.3"))
        assertEquals(listOf(0, 8, 2, 1), AppUpdater.parseVersion("0.8.2.1"))
        assertEquals(listOf(1, 0, 0), AppUpdater.parseVersion(" v1.0.0 "))
    }

    @Test
    fun `parseVersion rejects garbage tags`() {
        assertNull(AppUpdater.parseVersion("test-latest"))
        assertNull(AppUpdater.parseVersion(""))
        assertNull(AppUpdater.parseVersion("v1.two.three"))
    }

    @Test
    fun `isNewer compares numerically not lexically`() {
        assertTrue(AppUpdater.isNewer("v0.8.3", "0.8.2.1"))
        assertTrue(AppUpdater.isNewer("v0.10.0", "0.9.9"))
        assertFalse(AppUpdater.isNewer("v0.8.2", "0.8.2.1"))
        assertFalse(AppUpdater.isNewer("v0.8.2.1", "0.8.2.1"))
        assertFalse(AppUpdater.isNewer("test-latest", "0.8.2.1"))
    }

    @Test
    fun `same version is not newer`() {
        assertFalse(AppUpdater.isNewer("v0.8.3", "0.8.3"))
    }

    @Test
    fun `extractBuildSha reads test-latest asset names`() {
        assertEquals("21e4a2a", AppUpdater.extractBuildSha("Duo-0.8.3-debug-21e4a2a.apk"))
        assertEquals("f1afcb7", AppUpdater.extractBuildSha("Duo-0.8.3-debug-f1afcb7.apk"))
        assertNull(AppUpdater.extractBuildSha("Duo-debug-latest.apk"))
        assertNull(AppUpdater.extractBuildSha("Duo-0.8.3.apk"))
    }

    @Test
    fun `isSameBuild matches short sha against full sha`() {
        assertTrue(AppUpdater.isSameBuild("21e4a2a", "21e4a2a9c3f0b1d2e4a6c8b0d2f4e6a8c0b2d4f6"))
        assertTrue(AppUpdater.isSameBuild("21e4a2a", "21e4a2a"))
        assertFalse(AppUpdater.isSameBuild("21e4a2a", "431c91d"))
    }
}
