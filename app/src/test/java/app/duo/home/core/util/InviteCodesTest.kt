package app.duo.home.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class InviteCodesTest {

    @Test
    fun `generate returns four digits`() {
        repeat(200) {
            val code = InviteCodes.generate(Random(it))
            assertEquals(4, code.length)
            assertTrue(code.all { c -> c.isDigit() })
            assertTrue(InviteCodes.isValidCode(code))
        }
    }

    @Test
    fun `payload round trip`() {
        val payload = InviteCodes.buildQrPayload("fam123", "4821")
        assertEquals("duo://join?family=fam123&code=4821", payload)
        val parsed = InviteCodes.parseQrPayload(payload)
        assertEquals(InviteCodes.JoinPayload("fam123", "4821"), parsed)
    }

    @Test
    fun `foreign qr is rejected`() {
        assertNull(InviteCodes.parseQrPayload("https://example.com/?family=x&code=1234"))
        assertNull(InviteCodes.parseQrPayload("duo://join?family=x&code=12"))
        assertNull(InviteCodes.parseQrPayload("duo://join?code=1234"))
        assertNull(InviteCodes.parseQrPayload(""))
        assertNull(InviteCodes.parseQrPayload(null))
    }

    @Test
    fun `code validation`() {
        assertTrue(InviteCodes.isValidCode("0000"))
        assertFalse(InviteCodes.isValidCode("123"))
        assertFalse(InviteCodes.isValidCode("12a4"))
        assertFalse(InviteCodes.isValidCode("12345"))
    }
}
