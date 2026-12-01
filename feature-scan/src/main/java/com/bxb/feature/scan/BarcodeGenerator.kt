package com.bxb.feature.scan

import android.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Offline ZXing barcode & QR generator supporting encrypted BxB transfers
 * as well as flight/train/metro/event ticket formats (QR, Aztec, PDF417, Code128).
 */
enum class PassBarcodeFormat(val label: String, val zxingFormat: BarcodeFormat) {
    QR_CODE("QR", BarcodeFormat.QR_CODE),
    AZTEC("Aztec", BarcodeFormat.AZTEC),
    PDF_417("PDF417", BarcodeFormat.PDF_417),
    CODE_128("Code128", BarcodeFormat.CODE_128)
}

object BarcodeGenerator {

    fun generatePassBarcode(
        payload: String,
        format: PassBarcodeFormat
    ): ImageBitmap? = generatePassBarcode(payload, format.zxingFormat)

    fun generateQrBitmap(payload: String, sizePx: Int = 640): ImageBitmap? {
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            val bitmap = createBitmap(sizePx, sizePx)
            bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            bitmap.asImageBitmap()
        }.getOrNull()
    }

    fun generatePassBarcode(
        payload: String,
        format: BarcodeFormat = BarcodeFormat.QR_CODE,
        widthPx: Int = 720,
        heightPx: Int = if (format == BarcodeFormat.CODE_128 || format == BarcodeFormat.PDF_417) 260 else 720
    ): ImageBitmap? {
        if (payload.isBlank()) return null
        return runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = MultiFormatWriter().encode(payload, format, widthPx, heightPx, hints)
            val pixels = IntArray(widthPx * heightPx)
            for (y in 0 until heightPx) {
                val offset = y * widthPx
                for (x in 0 until widthPx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            val bitmap = createBitmap(widthPx, heightPx)
            bitmap.setPixels(pixels, 0, widthPx, 0, 0, widthPx, heightPx)
            bitmap.asImageBitmap()
        }.getOrNull()
    }
}
