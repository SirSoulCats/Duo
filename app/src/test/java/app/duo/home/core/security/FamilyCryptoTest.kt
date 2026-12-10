package app.duo.home.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.AEADBadTagException

/** Чистая криптография FamilyCrypto (без Android): PBKDF2 → AES-256-GCM, формат ENCv1, совместимость. */
class FamilyCryptoTest {

    private val salt = FamilyCrypto.familySalt(inviteCode = "4821", founderUid = "uid-founder")
    private val key = FamilyCrypto.deriveKey("family-1", salt, iterations = 1_000) // меньше итераций — быстрее тест, формат тот же

    @Test
    fun `salt is deterministic sha256 of pair secret`() {
        assertEquals(32, salt.size)
        assertArrayEquals(salt, FamilyCrypto.familySalt("4821", "uid-founder"))
        assertFalse(salt.contentEquals(FamilyCrypto.familySalt("4822", "uid-founder")))
    }

    @Test
    fun `derived key is 256-bit AES and same on both phones`() {
        assertEquals("AES", key.algorithm)
        assertEquals(32, key.encoded.size)
        assertArrayEquals(key.encoded, FamilyCrypto.deriveKey("family-1", salt, iterations = 1_000).encoded)
        assertFalse(key.encoded.contentEquals(FamilyCrypto.deriveKey("family-2", salt, iterations = 1_000).encoded))
    }

    @Test
    fun `string roundtrip with ENCv1 prefix and random iv`() {
        val plain = "Паспорт 4512 123456 · код подразделения 770-001"
        val a = FamilyCrypto.encryptString(key, plain)
        val b = FamilyCrypto.encryptString(key, plain)
        assertTrue(a.startsWith(FamilyCrypto.PREFIX))
        assertTrue(FamilyCrypto.isEncrypted(a))
        assertNotEquals("случайный IV — шифртексты разные", a, b)
        assertEquals(plain, FamilyCrypto.decryptString(key, a))
        assertEquals(plain, FamilyCrypto.decryptString(key, b))
        // iv(12) + ct + tag(16)
        val packed = Base64.getDecoder().decode(a.removePrefix(FamilyCrypto.PREFIX))
        assertEquals(FamilyCrypto.IV_BYTES + plain.toByteArray().size + FamilyCrypto.TAG_BITS / 8, packed.size)
    }

    @Test
    fun `plain text without prefix is not treated as encrypted`() {
        assertFalse(FamilyCrypto.isEncrypted("4512 123456"))
        assertFalse(FamilyCrypto.isEncrypted(""))
        assertTrue(FamilyCrypto.isEncrypted("ENCv1:AAAA"))
    }

    @Test(expected = AEADBadTagException::class)
    fun `wrong key fails tag check`() {
        val other = FamilyCrypto.deriveKey("family-1", FamilyCrypto.familySalt("0000", "x"), iterations = 1_000)
        FamilyCrypto.decryptString(other, FamilyCrypto.encryptString(key, "secret"))
    }

    @Test
    fun `blob roundtrip keeps bytes and tolerates line-wrapped base64`() {
        val bytes = ByteArray(5_000) { (it * 31 % 251).toByte() }
        val wrapped = Base64.getMimeEncoder().encodeToString(bytes) // с переносами строк, как android Base64.DEFAULT
        val enc = FamilyCrypto.encryptBlob(key, wrapped)
        assertTrue(enc.startsWith(FamilyCrypto.PREFIX))
        val dec = FamilyCrypto.decryptBlob(key, enc)
        assertArrayEquals(bytes, Base64.getDecoder().decode(dec))
        // Рост размера — только IV + тег (28 байт → ~40 символов base64), а не +33 % как при шифровании текста base64.
        assertTrue(enc.length - FamilyCrypto.PREFIX.length < dec.length + 48)
    }
}
