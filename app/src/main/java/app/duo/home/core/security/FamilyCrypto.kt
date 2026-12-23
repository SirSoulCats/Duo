package app.duo.home.core.security

import android.content.Context
import android.util.Log
import android.util.LruCache
import app.duo.home.data.firestore.FirestorePaths
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Клиентское шифрование чувствительных полей семьи: `AES/GCM/NoPadding`, ключ 256 бит, случайный IV 12 байт.
 *
 * Формат: `"ENCv1:" + Base64(iv ‖ ciphertext‖tag)`. Строка без префикса считается открытым текстом и
 * возвращается как есть — старые записи читаются без миграции.
 *
 * Ключ = PBKDF2WithHmacSHA256(password = familyId ‖ pepper, salt = соль семьи, 100 000 итераций, 256 бит).
 * Соль семьи — SHA-256 от секрета пары (код приглашения + uid основателя), который партнёры обменяли
 * друг с другом при объединении (QR / 4 цифры). Она считается один раз и кэшируется **локально** в
 * `SharedPreferences` («локальная соль семьи»), поэтому оба телефона получают одинаковый ключ, а сервер
 * видит только шифртекст. Если соль посчитать не удалось (нет документа семьи офлайн), шифрование
 * отключается до следующей попытки — чтобы не записать то, что партнёр не сможет прочитать.
 */
@Singleton
class FamilyCrypto @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
) {
    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val keys = HashMap<String, SecretKey>()
    private val mutex = Mutex()

    /** Расшифрованные значения по хэшу шифртекста — snapshot Firestore приходит часто, AES каждый раз не нужен. */
    private val plainCache = object : LruCache<String, String>(PLAIN_CACHE_CHARS) {
        override fun sizeOf(key: String, value: String): Int = key.length + value.length
    }

    // ------------------------------------------------------------ строки

    /** Зашифровать текст. Пустая строка и уже зашифрованная — без изменений. */
    suspend fun encrypt(familyId: String, plain: String): String {
        if (plain.isEmpty() || isEncrypted(plain)) return plain
        val key = keyFor(familyId) ?: return plain
        return withContext(Dispatchers.Default) { encryptString(key, plain) }
    }

    /** Расшифровать текст; без префикса — вернуть как есть. При ошибке — [UNREADABLE]. */
    suspend fun decrypt(familyId: String, value: String): String {
        if (!isEncrypted(value)) return value
        plainCache.get(value)?.let { return it }
        val key = keyFor(familyId) ?: return UNREADABLE
        val plain = withContext(Dispatchers.Default) { runCatching { decryptString(key, value) }.getOrNull() } ?: return UNREADABLE
        plainCache.put(value, plain)
        return plain
    }

    // ------------------------------------------------------------ base64-картинки

    /**
     * Зашифровать base64-картинку: шифруем **байты** (а не текст base64), чтобы размер в Firestore не вырос
     * ещё на треть — 6 страниц WebP по-прежнему помещаются в 1 МиБ документа.
     */
    suspend fun encryptBase64Blob(familyId: String, base64: String): String {
        if (base64.isEmpty() || isEncrypted(base64)) return base64
        val key = keyFor(familyId) ?: return base64
        return withContext(Dispatchers.Default) { runCatching { encryptBlob(key, base64) }.getOrDefault(base64) }
    }

    /** Обратно в base64 открытых байт; `null`, если расшифровать не удалось (страницу пропускаем). */
    suspend fun decryptBase64Blob(familyId: String, value: String): String? {
        if (!isEncrypted(value)) return value
        val cacheKey = "blob:" + value.length + ":" + value.hashCode()
        plainCache.get(cacheKey)?.let { return it }
        val key = keyFor(familyId) ?: return null
        val plain = withContext(Dispatchers.Default) { runCatching { decryptBlob(key, value) }.getOrNull() } ?: return null
        plainCache.put(cacheKey, plain)
        return plain
    }

    // ------------------------------------------------------------ ключ

    /** Ключ семьи из памяти, иначе — из PBKDF2 по соли (соль из prefs либо из документа семьи). */
    suspend fun keyFor(familyId: String): SecretKey? {
        if (familyId.isBlank()) return null
        keys[familyId]?.let { return it }
        return mutex.withLock {
            keys[familyId]?.let { return it }
            val salt = localSalt(familyId) ?: return null
            val key = withContext(Dispatchers.Default) { deriveKey(familyId, salt) }
            keys[familyId] = key
            key
        }
    }

    /** Соль семьи: из локального кэша, иначе считается из секрета пары и запоминается на устройстве. */
    private suspend fun localSalt(familyId: String): ByteArray? {
        prefs.getString(KEY_SALT_PREFIX + familyId, null)?.let { return Base64.getDecoder().decode(it) }
        val doc = runCatching { db.collection(FirestorePaths.FAMILIES).document(familyId).get(Source.CACHE).await() }
            .recoverCatching { db.collection(FirestorePaths.FAMILIES).document(familyId).get(Source.SERVER).await() }
            .getOrNull() ?: return null
        val invite = doc.getString(FirestorePaths.FIELD_INVITE_CODE).orEmpty()
        val founder = doc.getString("createdByUid").orEmpty()
        if (invite.isBlank() || founder.isBlank()) {
            Log.w(TAG, "Нет секрета пары для семьи …${familyId.takeLast(4)} — шифрование пока выключено")
            return null
        }
        val salt = familySalt(invite, founder)
        prefs.edit().putString(KEY_SALT_PREFIX + familyId, Base64.getEncoder().encodeToString(salt)).apply()
        return salt
    }

    /** Забыть ключи и соли (выход из аккаунта / смена семьи). */
    fun reset() {
        keys.clear()
        plainCache.evictAll()
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFIX = "ENCv1:"
        const val UNREADABLE = "🔒 не удалось расшифровать"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BITS = 256
        const val PBKDF2_ITERATIONS = 100_000
        /** Кэш расшифрованного (в символах): ~24 МБ — хватает на все страницы нескольких десятков документов. */
        const val PLAIN_CACHE_CHARS = 24 * 1024 * 1024
        private const val PEPPER = "duo.family.e2e.v1"
        private const val PREFS = "duo_family_crypto"
        private const val KEY_SALT_PREFIX = "salt_"
        private const val TAG = "FamilyCrypto"

        private val random = SecureRandom()

        fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

        // ---- чистая криптография (без Android — покрыта unit-тестами) ----

        /** iv(12) ‖ AES-GCM(plain) с тегом 128 бит. */
        fun seal(key: SecretKey, plain: ByteArray): ByteArray {
            val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            return iv + cipher.doFinal(plain)
        }

        /** Обратно из `ENCv1:` + base64(iv ‖ ct); бросает при чужом ключе или порче (GCM проверяет тег). */
        fun open(key: SecretKey, value: String): ByteArray {
            val packed = Base64.getDecoder().decode(value.removePrefix(PREFIX))
            require(packed.size > IV_BYTES) { "слишком короткий шифртекст" }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, packed, 0, IV_BYTES))
            return cipher.doFinal(packed, IV_BYTES, packed.size - IV_BYTES)
        }

        fun encryptString(key: SecretKey, plain: String): String = PREFIX + Base64.getEncoder().encodeToString(seal(key, plain.toByteArray(Charsets.UTF_8)))
        fun decryptString(key: SecretKey, value: String): String = String(open(key, value), Charsets.UTF_8)

        /** Base64-картинка → шифруем её байты (MIME-декодер терпит переносы строк от android.util.Base64.DEFAULT). */
        fun encryptBlob(key: SecretKey, base64: String): String = PREFIX + Base64.getEncoder().encodeToString(seal(key, Base64.getMimeDecoder().decode(base64)))
        fun decryptBlob(key: SecretKey, value: String): String = Base64.getEncoder().encodeToString(open(key, value))

        /** Соль семьи = SHA-256(pepper ‖ inviteCode ‖ createdByUid). */
        fun familySalt(inviteCode: String, founderUid: String): ByteArray =
            MessageDigest.getInstance("SHA-256").digest("$PEPPER|$inviteCode|$founderUid".toByteArray(Charsets.UTF_8))

        /** PBKDF2WithHmacSHA256(familyId ‖ pepper, salt) → AES-256. */
        fun deriveKey(familyId: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKey {
            val spec = PBEKeySpec("$familyId|$PEPPER".toCharArray(), salt, iterations, KEY_BITS)
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            spec.clearPassword()
            return SecretKeySpec(bytes, "AES")
        }
    }
}
