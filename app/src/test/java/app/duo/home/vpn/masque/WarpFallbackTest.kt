package app.duo.home.vpn.masque

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Фоллбэк-логика хостов WARP API (паттерн usque): сетевая ошибка/таймаут, HTTP5xx
 * и429 → запасной хост `api.devices.cloudflare.com`; прочие4xx — фатальны, смена
 * хоста не поможет. Только объекты в памяти — без сети.
 */
class WarpFallbackTest {

    @Test
    fun `network errors and timeouts trigger fallback`() {
        assertTrue(WarpRegistrar.isRetryable(SocketTimeoutException("Read timed out")))
        assertTrue(WarpRegistrar.isRetryable(IOException("broken pipe")))
        assertTrue(WarpRegistrar.isRetryable(java.net.ConnectException("failed to connect")))
    }

    @Test
    fun `server errors and rate limit trigger fallback`() {
        assertTrue(WarpRegistrar.isRetryable(WarpRegistrar.ApiException(503, "WARP API 503")))
        assertTrue(WarpRegistrar.isRetryable(WarpRegistrar.ApiException(502, "WARP API 502")))
        assertTrue(WarpRegistrar.isRetryable(WarpRegistrar.ApiException(429, "WARP API 429")))
    }

    @Test
    fun `client errors are fatal - fallback would not help`() {
        assertFalse(WarpRegistrar.isRetryable(WarpRegistrar.ApiException(403, "WARP API 403")))
        assertFalse(WarpRegistrar.isRetryable(WarpRegistrar.ApiException(400, "WARP API 400")))
    }

    @Test
    fun `non-http exceptions are fatal`() {
        assertFalse(WarpRegistrar.isRetryable(IllegalStateException("регистрация[POST /reg]: x")))
        assertFalse(WarpRegistrar.isRetryable(NullPointerException("npe")))
    }
}
