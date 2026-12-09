package app.duo.home.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Сжатие изображений в WebP для хранения прямо в Firestore (без Firebase Storage).
 * - аватарки: 256×256, ~10–20 КБ
 * - контент (обложки рецептов, QR посылок): до 800px по большей стороне, ~15–45 КБ
 */
object ImageCompressor {
    const val AVATAR_SIZE = 256
    const val CONTENT_MAX_SIDE = 800
    const val QUALITY = 75

    suspend fun loadBitmap(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val scale = max(info.size.width, info.size.height).toFloat() / maxSide
                    if (scale > 1f) {
                        decoder.setTargetSize((info.size.width / scale).roundToInt(), (info.size.height / scale).roundToInt())
                    }
                }
            } else {
                decodeLegacy(context, uri, maxSide)
            }
            bitmap
        }.getOrNull()
    }

    private fun decodeLegacy(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (max(opts.outWidth, opts.outHeight) / sample > maxSide) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = context.contentResolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        if (rotation == 0f) return decoded
        val m = Matrix().apply { postRotate(rotation) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
    }

    /** Масштабирует по большей стороне и кодирует в WebP. */
    fun toWebpBytes(source: Bitmap, maxSide: Int, quality: Int = QUALITY): ByteArray {
        val scale = min(1f, maxSide.toFloat() / max(source.width, source.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(source, (source.width * scale).roundToInt().coerceAtLeast(1), (source.height * scale).roundToInt().coerceAtLeast(1), true)
        } else {
            source
        }
        val out = ByteArrayOutputStream()
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        scaled.compress(format, quality, out)
        if (scaled !== source) scaled.recycle()
        return out.toByteArray()
    }

    fun toWebpBase64(source: Bitmap, maxSide: Int, quality: Int = QUALITY): String =
        Base64.encodeToString(toWebpBytes(source, maxSide, quality), Base64.NO_WRAP)

    /** Квадратная аватарка 256×256 из уже обрезанного квадратного битмапа. */
    fun avatarBase64(croppedSquare: Bitmap): String {
        val square = Bitmap.createScaledBitmap(croppedSquare, AVATAR_SIZE, AVATAR_SIZE, true)
        val result = toWebpBase64(square, AVATAR_SIZE)
        if (square !== croppedSquare) square.recycle()
        return result
    }
}
