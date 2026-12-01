package com.bxb.feature.scan

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

enum class ScanEnhancementFilter(val label: String) {
    ORIGINAL_LOSSLESS("Original"),
    ARCHIVAL_CLEAN("Archival Clean"),
    ARCHIVAL_BW("Crisp B&W"),
    CRISP_COLOR("Color Boost")
}

data class NormalizedQuad(
    val tlX: Float = 0.08f,
    val tlY: Float = 0.14f,
    val trX: Float = 0.92f,
    val trY: Float = 0.14f,
    val brX: Float = 0.92f,
    val brY: Float = 0.86f,
    val blX: Float = 0.08f,
    val blY: Float = 0.86f
)

/**
 * Pure RAM perspective dewarp, rotation, filter enhancement, lossless PNG encoding,
 * and multi-page PDF assembly. Never writes unencrypted temp images or PDFs to disk.
 */
object DocumentPerspectiveProcessor {

    fun rotateClockwise(source: Bitmap): Bitmap {
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun warpAndEnhance(
        source: Bitmap,
        quad: NormalizedQuad,
        filter: ScanEnhancementFilter
    ): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val srcPts = floatArrayOf(
            quad.tlX * w, quad.tlY * h,
            quad.trX * w, quad.trY * h,
            quad.brX * w, quad.brY * h,
            quad.blX * w, quad.blY * h
        )

        val topW = hypot((srcPts[2] - srcPts[0]).toDouble(), (srcPts[3] - srcPts[1]).toDouble())
        val botW = hypot((srcPts[4] - srcPts[6]).toDouble(), (srcPts[5] - srcPts[7]).toDouble())
        val leftH = hypot((srcPts[6] - srcPts[0]).toDouble(), (srcPts[7] - srcPts[1]).toDouble())
        val rightH = hypot((srcPts[4] - srcPts[2]).toDouble(), (srcPts[5] - srcPts[3]).toDouble())

        val outW = max(256, max(topW, botW).roundToInt())
        val outH = max(256, max(leftH, rightH).roundToInt())

        val dstPts = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when (filter) {
            ScanEnhancementFilter.ORIGINAL_LOSSLESS -> Unit
            ScanEnhancementFilter.ARCHIVAL_CLEAN -> {
                val cm = ColorMatrix(
                    floatArrayOf(
                        1.15f, 0f, 0f, 0f, 10f,
                        0f, 1.15f, 0f, 0f, 8f,
                        0f, 0f, 1.12f, 0f, 4f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
            ScanEnhancementFilter.CRISP_COLOR -> {
                val cm = ColorMatrix().apply {
                    setScale(1.24f, 1.24f, 1.24f, 1f)
                    val translate = -22f
                    postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1f, 0f, 0f, 0f, translate,
                                0f, 1f, 0f, 0f, translate,
                                0f, 0f, 1f, 0f, translate,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
            ScanEnhancementFilter.ARCHIVAL_BW -> {
                val gray = ColorMatrix().apply { setSaturation(0f) }
                val contrast = ColorMatrix(
                    floatArrayOf(
                        1.55f, 0f, 0f, 0f, -55f,
                        0f, 1.55f, 0f, 0f, -55f,
                        0f, 0f, 1.55f, 0f, -55f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                gray.postConcat(contrast)
                paint.colorFilter = ColorMatrixColorFilter(gray)
            }
        }

        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    fun encodeLosslessPng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    fun encodeLosslessJpeg(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 98, out)
        return out.toByteArray()
    }

    fun buildMultiPagePdfBytes(pages: List<Bitmap>): ByteArray {
        require(pages.isNotEmpty()) { "At least one scanned page is required." }
        val doc = PdfDocument()
        return try {
            pages.forEachIndexed { index, bmp ->
                val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, index + 1).create()
                val page = doc.startPage(pageInfo)
                page.canvas.drawBitmap(bmp, 0f, 0f, null)
                doc.finishPage(page)
            }
            val stream = ByteArrayOutputStream()
            doc.writeTo(stream)
            stream.toByteArray()
        } finally {
            doc.close()
        }
    }
}
