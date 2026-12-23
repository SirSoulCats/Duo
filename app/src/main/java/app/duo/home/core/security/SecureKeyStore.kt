package app.duo.home.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Шифрование чувствительных значений ключом Android Keystore (AES-256-GCM).
 *
 * Появился в аудите 23.12 (§5.4): ключ Gemini раньше лежал в DataStore открытым
 * текстом — при root/бэкапе телефона его легко вытащить. `androidx.security:crypto`
 * (EncryptedSharedPreferences) deprecated, поэтому минимальный собственный
 * шифровальщик поверх Keystore — по образцу [CredentialVault], но со своим
 * ключом-алиасом, чтобы не трогать хранилище логина.
 *
 * Формат хранения: `enc:v1:<ivBase64>:<cipherTextBase64>` — префикс позволяет
 * отличить шифртекст от легаси-плейнтекста при чтении и при миграции.
 */
object SecureKeyStore {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "duo_secure_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX = "enc:v1:"

    /** Шифрованное значение для записи в хранилище. */
    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val bytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    /**
     * Расшифровка значения из хранилища.
     * null — не `enc:v1:`-значение (легаси/мусор) или битый шифртекст/недоступный ключ
     * (вызывающий решает, что делать: прочитать как плейнтекст или сбросить).
     */
    fun decrypt(stored: String): String? {
        if (!stored.startsWith(PREFIX)) return null
        val parts = stored.removePrefix(PREFIX).split(":", limit = 2)
        if (parts.size != 2) return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Значение похоже на API-ключ Gemini (AIza…) — критерий миграции легаси-плейнтекста. */
    fun looksLikeGeminiKey(value: String): Boolean = value.startsWith("AIza")

    /** Уже зашифровано? */
    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}
