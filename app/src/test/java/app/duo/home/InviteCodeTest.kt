package app.duo.home

import app.duo.home.domain.model.InviteCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class InviteCodeTest {

    @Test
    fun `normalize upper cases and strips separators`() {
        assertEquals("ABC234", InviteCode.normalize(" abc-234 "))
        assertEquals("ABC234", InviteCode.normalize("a b c 2 3 4"))
    }

    @Test
    fun `validation requires six allowed characters`() {
        assertTrue(InviteCode.isValid("ABC234"))
        assertFalse(InviteCode.isValid("ABC23"))
        assertFalse(InviteCode.isValid("ABC2345"))
        assertFalse(InviteCode.isValid("ABC23O"))
    }

    @Test
    fun `generated codes are always valid`() {
        val random = Random(42)
        repeat(200) {
            val code = InviteCode.generate(random)
            assertEquals(InviteCode.LENGTH, code.length)
            assertTrue(code, InviteCode.isValid(code))
        }
    }
}
