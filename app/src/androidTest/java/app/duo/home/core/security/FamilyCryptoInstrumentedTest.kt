package app.duo.home.core.security

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Base64

/**
 * Инструментальный тест (план R2/Q3): криптография на реальном Android-провайдере —
 * javax.crypto, AES-GCM, PBKDF2, соль в SharedPreferences. Всё локально:
 * соль предзаписана в prefs, поэтому Firestore и сеть НЕ используются.
 */
@RunWith(AndroidJUnit4::class)
class FamilyCryptoInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val appPrefs = context.getSharedPreferences("duo_family_crypto", Context.MODE_PRIVATE)

    @Before
    fun seedLocalSalt() {
        // Путь localSalt: соль уже в prefs → запрос к Firestore не выполняется.
        val salt = FamilyCrypto.familySalt("INVITE1", "founder-uid")
        appPrefs.edit()
            .putString("salt_fam-instr", Base64.getEncoder().encodeToString(salt))
            .commit()
    }

    @After
    fun cleanUp() {
        appPrefs.edit().clear().commit()
    }

    @Test
    fun encryptDecrypt_roundTrip() = runBlocking {
        val crypto = FamilyCrypto(context, FirebaseFirestore.getInstance())
        val plain = "Секрет пары 🍕 — кириллица и эмодзи"
        val encrypted = crypto.encrypt("fam-instr", plain)
        assertTrue("шифртекст с префиксом", FamilyCrypto.isEncrypted(encrypted))
        assertNotEquals("не открытым текстом", plain, encrypted)
        assertEquals("расшифровка равна оригиналу", plain, crypto.decrypt("fam-instr", encrypted))
    }

    @Test
    fun foreignKey_cannotDecrypt() {
        val myKey = FamilyCrypto.deriveKey("fam-instr", FamilyCrypto.familySalt("INVITE1", "founder-uid"))
        val alienKey = FamilyCrypto.deriveKey("fam-other", FamilyCrypto.familySalt("INVITE1", "someone-else"))
        val encrypted = FamilyCrypto.encryptString(myKey, "секрет")
        assertThrows("GCM обязан отвергнуть чужой ключ", Exception::class.java) {
            FamilyCrypto.decryptString(alienKey, encrypted)
        }
    }

    @Test
    fun reset_clearsLocalSecrets() {
        assertNotNull("соль на месте до reset", appPrefs.getString("salt_fam-instr", null))
        FamilyCrypto(context, FirebaseFirestore.getInstance()).reset()
        assertNull("соль удалена после reset", appPrefs.getString("salt_fam-instr", null))
    }
}
