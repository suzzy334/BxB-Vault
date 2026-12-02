package com.bxb.feature.scan

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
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
        if (payload.isBlank()) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 4,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            renderMatrixNearestNeighbour(matrix, sizePx, sizePx).asImageBitmap()
        } catch (_: WriterException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun generatePassBarcode(
        payload: String,
        format: BarcodeFormat = BarcodeFormat.QR_CODE,
        widthPx: Int = 720,
        heightPx: Int = if (format == BarcodeFormat.CODE_128 || format == BarcodeFormat.PDF_417) 260 else 720
    ): ImageBitmap? {
        if (payload.isBlank()) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 4,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = MultiFormatWriter().encode(payload, format, widthPx, heightPx, hints)
            renderMatrixNearestNeighbour(matrix, widthPx, heightPx).asImageBitmap()
        } catch (_: WriterException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun renderMatrixNearestNeighbour(
        matrix: BitMatrix,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap {
        val mw = matrix.width.coerceAtLeast(1)
        val mh = matrix.height.coerceAtLeast(1)
        val pixels = IntArray(mw * mh)
        for (y in 0 until mh) {
            val offset = y * mw
            for (x in 0 until mw) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        val raw = createBitmap(mw, mh)
        raw.setPixels(pixels, 0, mw, 0, 0, mw, mh)
        if (mw == targetWidth && mh == targetHeight) return raw
        val scaled = Bitmap.createScaledBitmap(raw, targetWidth.coerceAtLeast(mw), targetHeight.coerceAtLeast(mh), false)
        if (scaled !== raw) raw.recycle()
        return scaled
    }
}
