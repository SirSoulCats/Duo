package app.duo.home.quick

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Мост «плитка QR посылки» → раздел «Посылки и Промо».
 * Плита просит [DuoHardwareKeyService] сделать снимок экрана (через 250 мс),
 * распознать QR/штрих-код и положить значение сюда; открытая секция посылок
 * заберёт его и создаст запись.
 */
object ParcelQrBus {

    private val _pending = MutableStateFlow<String?>(null)

    /** Распознанное значение QR/штрих-кода посылки (null — ждём). */
    val pending: StateFlow<String?> = _pending.asStateFlow()

    fun submit(value: String) {
        if (value.isNotBlank()) _pending.value = value
    }

    fun consume() {
        _pending.value = null
    }
}

/** Распознавание QR/штрих-кода на снимке экрана (ML Kit, офлайн, тот же движок что и QrScannerScreen). */
object ParcelQrScanner {

    private val scanner by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_ALL_FORMATS)
                .build(),
        )
    }

    /** Первое распознанное значение или null (на снимке нет QR / ML Kit недоступен). */
    suspend fun scan(bitmap: Bitmap): String? = runCatching {
        val results = scanner.process(InputImage.fromBitmap(bitmap, 0)).await()
        results.firstOrNull()?.rawValue?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
