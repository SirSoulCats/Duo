package app.duo.home.quick

import android.graphics.Bitmap
import android.graphics.Rect
import app.duo.home.core.util.ImageCompressor
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Результат захвата экрана посылки:
 * [value] — содержимое QR (если был), [imageBase64Webp] — кроп области QR для карточки,
 * [ocrText] — текст экрана, когда QR нет (цифры кода/срока извлекает [app.duo.home.core.parcel.ParcelScreenDigits]).
 */
data class ParcelQrScan(
    val value: String? = null,
    val imageBase64Webp: String? = null,
    val ocrText: String? = null,
)

/**
 * Мост «плитка QR посылки» → раздел «Посылки и Промо».
 * Плита просит [DuoHardwareKeyService] сделать снимок экрана (через 250 мс),
 * распознать QR/коды и положить результат сюда; открытая секция посылок
 * заберёт его и создаст/обогатит запись.
 */
object ParcelQrBus {

    private val _pending = MutableStateFlow<ParcelQrScan?>(null)

    /** Захват экрана (null — ждём). */
    val pending: StateFlow<ParcelQrScan?> = _pending.asStateFlow()

    fun submit(scan: ParcelQrScan) {
        _pending.value = scan
    }

    fun consume() {
        _pending.value = null
    }
}

/**
 * Распознавание на снимке экрана (ML Kit, офлайн): сначала QR/штрих-код (+ кроп области
 * для карточки), иначе — текст экрана (Latin+цифры) для кода выдачи и срока.
 */
object ParcelQrScanner {

    private val scanner by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_ALL_FORMATS)
                .build(),
        )
    }

    private val textRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** null — на снимке нет ни QR, ни текста (ML Kit недоступен или экран пуст). */
    suspend fun scan(bitmap: Bitmap): ParcelQrScan? = runCatching {
        val barcodes = scanner.process(InputImage.fromBitmap(bitmap, 0)).await()
        val qr = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
        if (qr != null) {
            ParcelQrScan(value = qr.rawValue, imageBase64Webp = qr.boundingBox?.let { cropWebp(bitmap, it) })
        } else {
            val text = runCatching { textRecognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text }
                .getOrNull()?.trim().orEmpty()
            if (text.isEmpty()) null else ParcelQrScan(ocrText = text)
        }
    }.getOrNull()

    /** Кроп области QR с запасом → WebP ≤800px (превью в карточке, ~15–45 КБ). */
    private fun cropWebp(bitmap: Bitmap, box: Rect): String? = runCatching {
        val margin = (maxOf(box.width(), box.height()) * 0.18f).toInt()
        val left = (box.left - margin).coerceIn(0, bitmap.width - 1)
        val top = (box.top - margin).coerceIn(0, bitmap.height - 1)
        val width = (box.width() + margin * 2).coerceAtMost(bitmap.width - left)
        val height = (box.height() + margin * 2).coerceAtMost(bitmap.height - top)
        if (width <= 0 || height <= 0) return null
        val crop = Bitmap.createBitmap(bitmap, left, top, width, height)
        val encoded = ImageCompressor.toWebpBase64(crop, ImageCompressor.CONTENT_MAX_SIDE, ImageCompressor.QUALITY)
        if (crop !== bitmap) runCatching { crop.recycle() }
        encoded
    }.getOrNull()
}
