package app.duo.home.core.util

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Генерация QR-кода (ZXing) с круглыми «точками» в духе Duo. */
object QrCodeGenerator {

    fun encode(
        content: String,
        sizePx: Int,
        foreground: Int,
        background: Int,
        dotStyle: Boolean = true,
    ): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        val modules = matrix.width
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(background)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = foreground }
        val cell = sizePx.toFloat() / modules
        for (y in 0 until modules) {
            for (x in 0 until modules) {
                if (!matrix.get(x, y)) continue
                val left = x * cell
                val top = y * cell
                if (dotStyle && !isFinderArea(x, y, modules)) {
                    canvas.drawCircle(left + cell / 2, top + cell / 2, cell * 0.42f, paint)
                } else {
                    canvas.drawRect(left, top, left + cell, top + cell, paint)
                }
            }
        }
        return bitmap
    }

    /** Три «глаза» QR оставляем квадратными для надёжного распознавания. */
    private fun isFinderArea(x: Int, y: Int, modules: Int): Boolean {
        val margin = 1
        val f = 7 + margin
        val inTopLeft = x < f && y < f
        val inTopRight = x >= modules - f && y < f
        val inBottomLeft = x < f && y >= modules - f
        return inTopLeft || inTopRight || inBottomLeft
    }
}
