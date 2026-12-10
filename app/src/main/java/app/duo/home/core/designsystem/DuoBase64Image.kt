package app.duo.home.core.designsystem

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Общий кэш декодированных картинок (аватарки, обложки рецептов, сканы документов, QR, рисунки партнёра).
 *
 * `LruCache<Int, ImageBitmap>` на 32 МБ: ключ — хэш исходной base64-строки (или другого источника),
 * размер элемента — байты пикселей. Декодирование **никогда** не выполняется в композиции: только
 * [DuoBase64Image] / [rememberCachedBitmap] через `LaunchedEffect` + `Dispatchers.IO`.
 */
object Base64BitmapCache {
    const val MAX_BYTES: Int = 32 * 1024 * 1024

    private val cache = object : LruCache<Int, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: Int, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** Ключ строки: хэш + длина, чтобы снизить вероятность коллизии для разных картинок одинакового хэша. */
    fun keyOf(source: String): Int = 31 * source.hashCode() + source.length

    fun get(key: Int): ImageBitmap? = cache.get(key)

    fun put(key: Int, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }

    fun remove(key: Int) {
        cache.remove(key)
    }

    fun clear() = cache.evictAll()

    /** Текущий объём кэша в байтах (для экрана разработчика и тестов). */
    fun sizeBytes(): Int = cache.size()

    /** Декодирует base64 (WebP/JPEG/PNG) в [ImageBitmap]. Вызывать только с фонового диспетчера. */
    fun decode(base64: String): ImageBitmap? = runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

    /** Вернуть из кэша или декодировать на IO и положить в кэш. */
    suspend fun getOrDecode(base64: String): ImageBitmap? {
        val key = keyOf(base64)
        get(key)?.let { return it }
        val bmp = withContext(Dispatchers.IO) { decode(base64) } ?: return null
        put(key, bmp)
        return bmp
    }
}

/**
 * Битмап из кэша по ключу [key] либо результат [load] (выполняется на IO и кладётся в кэш).
 * Если картинка уже в кэше — возвращается сразу в этой же композиции, без ожидания и рекомпозиции.
 */
@Composable
fun rememberCachedBitmap(key: Int, enabled: Boolean = true, load: suspend () -> ImageBitmap?): ImageBitmap? {
    val cached = if (enabled) Base64BitmapCache.get(key) else null
    var loaded by remember(key) { mutableStateOf(cached) }
    if (cached == null && enabled) {
        LaunchedEffect(key) {
            val bmp = withContext(Dispatchers.IO) { runCatching { load() }.getOrNull() }
            if (bmp != null) {
                Base64BitmapCache.put(key, bmp)
                loaded = bmp
            }
        }
    }
    return cached ?: loaded
}

/** [ImageBitmap] из base64-строки: из кэша мгновенно, иначе декодируется на IO. `null`, пока грузится или строка пуста. */
@Composable
fun rememberBase64Bitmap(base64: String?): ImageBitmap? {
    if (base64.isNullOrBlank()) return null
    return rememberCachedBitmap(Base64BitmapCache.keyOf(base64)) { Base64BitmapCache.decode(base64) }
}

/**
 * Единый способ показать base64-картинку в Duo.
 *
 * - в кэше → рисуем сразу (0 мс, без рекомпозиции);
 * - нет → `LaunchedEffect(base64) { withContext(Dispatchers.IO) { decode } }`, затем плавный [Crossfade];
 * - [placeholder] показывается, пока картинки нет (и если строка пуста/битая).
 */
@Composable
fun DuoBase64Image(
    base64: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: @Composable () -> Unit = {},
) {
    val bitmap = rememberBase64Bitmap(base64)
    val instant = remember(base64) { bitmap != null } // уже было в кэше при первом показе — без анимации
    Box(modifier) {
        if (instant && bitmap != null) {
            Image(bitmap = bitmap, contentDescription = contentDescription, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        } else {
            Crossfade(targetState = bitmap, animationSpec = tween(220), label = "base64image") { bmp ->
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = contentDescription, contentScale = contentScale, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize()) { placeholder() }
                }
            }
        }
    }
}
