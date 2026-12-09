package app.duo.home.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Хранилище «запомнить логин и пароль на этом устройстве».
 *
 * Пароль шифруется ключом AES-256-GCM из Android Keystore (ключ не покидает защищённое хранилище телефона
 * и не попадает в резервные копии), шифртекст лежит в отдельных SharedPreferences [PREFS].
 * Файл [PREFS] переживает «Сбросить всё» из режима разработчика — чтобы не вводить пару заново.
 */
@Singleton
class CredentialVault @Inject constructor(@ApplicationContext private val context: Context) {

    data class Saved(val email: String, val password: String)

    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Есть ли сохранённая пара (без расшифровки). */
    val hasSaved: Boolean get() = prefs.contains(KEY_EMAIL) && prefs.contains(KEY_PASSWORD)

    /** Пользователь сам нажал «Выйти» — автоматически входить обратно не нужно, только подставить поля. */
    val manualSignOut: Boolean get() = prefs.getBoolean(KEY_MANUAL_SIGN_OUT, false)

    fun load(): Saved? {
        val email = prefs.getString(KEY_EMAIL, null) ?: return null
        val cipherText = prefs.getString(KEY_PASSWORD, null) ?: return null
        return runCatching { Saved(email, decrypt(cipherText)) }
            .onFailure { Log.w(TAG, "Не удалось расшифровать сохранённый пароль — забываем", it); clear() }
            .getOrNull()
    }

    fun save(email: String, password: String) {
        runCatching {
            prefs.edit()
                .putString(KEY_EMAIL, email.trim())
                .putString(KEY_PASSWORD, encrypt(password))
                .putBoolean(KEY_MANUAL_SIGN_OUT, false)
                .apply()
        }.onFailure { Log.w(TAG, "Не удалось сохранить пароль", it) }
    }

    fun clear() {
        prefs.edit().remove(KEY_EMAIL).remove(KEY_PASSWORD).remove(KEY_MANUAL_SIGN_OUT).apply()
    }

    fun markManualSignOut() {
        if (hasSaved) prefs.edit().putBoolean(KEY_MANUAL_SIGN_OUT, true).apply()
    }

    fun clearManualSignOut() {
        prefs.edit().putBoolean(KEY_MANUAL_SIGN_OUT, false).apply()
    }

    // ---------------------------------------------------------------- crypto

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

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val bytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun decrypt(packed: String): String {
        val (ivB64, dataB64) = packed.split(":", limit = 2).also { require(it.size == 2) { "bad format" } }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(dataB64, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    companion object {
        /** Для кода без DI (например, dev-сброс): пометить, что выход — осознанный, без автологина. */
        fun markManualSignOut(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_MANUAL_SIGN_OUT, true).commit()
        }

        private const val TAG = "CredentialVault"
        const val PREFS = "duo_vault"
        private const val KEY_EMAIL = "email"
        private const val KEY_PASSWORD = "password"
        private const val KEY_MANUAL_SIGN_OUT = "manual_sign_out"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "duo_credentials_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
