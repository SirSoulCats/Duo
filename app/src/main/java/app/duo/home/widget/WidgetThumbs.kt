package app.duo.home.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Base64
import android.util.LruCache
import kotlin.math.abs

/**
 * Миниатюры для виджета: жёсткий бюджет `RemoteViews` (< 120 КБ) на любых экранах,
 * включая 2K-панели Samsung/Xiaomi/Honor.
 *
 * Все битмапы декодируются сразу в `RGB_565` (2 байта на пиксель) и ужимаются:
 * аватарка — 96×96 px (~18 КБ), превью «Живой записки» — 280×140 px (~78 КБ).
 * Вместе с разметкой виджета укладывается в бюджет даже на ячейке 4×4.
 */
object WidgetThumbs {

    const val AVATAR_PX = 96
    const val DOODLE_W = 280
    const val DOODLE_H = 140

    private val cache = LruCache<String, Bitmap>(6)

    /** Аватарка: центральный кроп под квадрат 96×96, RGB_565. */
    fun avatar(base64: String?): Bitmap? = thumb("avatar", base64, AVATAR_PX, AVATAR_PX, crop = true)

    /** Превью рисунка: вписываем в 280×140 без искажений (подгонка по ширине). */
    fun doodle(base64: String?): Bitmap? = thumb("doodle", base64, DOODLE_W, DOODLE_H, crop = false)

    private fun thumb(kind: String, base64: String?, maxW: Int, maxH: Int, crop: Boolean): Bitmap? {
        if (base64.isNullOrBlank()) return null
        val key = "$kind:${base64.hashCode()}"
        cache.get(key)?.let { return it }
        val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return null
        val bounds = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565; inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val fitted = if (crop) centerCrop(decoded, maxW, maxH) else fitIn(decoded, maxW, maxH)
        cache.put(key, fitted)
        return fitted
    }

    private fun sampleSize(w: Int, h: Int, maxW: Int, maxH: Int): Int {
        var sample = 1
        while (w / (sample * 2) >= maxW && h / (sample * 2) >= maxH) sample *= 2
        return sample
    }

    private fun fitIn(b: Bitmap, maxW: Int, maxH: Int): Bitmap {
        if (b.width <= maxW && b.height <= maxH) return b
        val scale = minOf(maxW.toFloat() / b.width, maxH.toFloat() / b.height)
        return scaleBitmap(b, scale)
    }

    private fun centerCrop(b: Bitmap, maxW: Int, maxH: Int): Bitmap {
        if (b.width == maxW && b.height == maxH) return b
        val scale = maxOf(maxW.toFloat() / b.width, maxH.toFloat() / b.height)
        val scaled = if (abs(scale - 1f) > 0.01f) scaleBitmap(b, scale) else b
        val w = minOf(maxW, scaled.width)
        val h = minOf(maxH, scaled.height)
        val x = (scaled.width - w) / 2
        val y = (scaled.height - h) / 2
        return if (x == 0 && y == 0 && scaled.width == w && scaled.height == h) {
            scaled
        } else {
            Bitmap.createBitmap(scaled, x, y, w, h)
        }
    }

    private fun scaleBitmap(b: Bitmap, scale: Float): Bitmap {
        val m = Matrix().apply { setScale(scale, scale) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }
}
