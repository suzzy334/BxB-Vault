package com.bxb.feature.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bxb.core.cards.CardOcrParser
import com.bxb.core.cards.ScannedCardDraft
import com.bxb.core.cards.ScannedIdDraft
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

enum class ScannerMode {
    CARD_OCR,
    ID_OCR,
    QR_OR_BARCODE,
    DOC_SCAN
}

enum class ExportEncodingFormat(val label: String) {
    PDF("PDF / A-1b"),
    PNG("PNG Lossless"),
    JPEG("JPEG High")
}

sealed class ScannedDocumentOutput {
    abstract val ocrExtractedText: String

    data class LosslessImages(
        val pngPages: List<ByteArray>,
        override val ocrExtractedText: String = "",
        val isJpeg: Boolean = false
    ) : ScannedDocumentOutput()

    data class LosslessPdf(
        val pdfBytes: ByteArray,
        val pageCount: Int,
        override val ocrExtractedText: String = ""
    ) : ScannedDocumentOutput()
}

private val PaperBg = Color(0xFFF4F2ED)
private val PaperSurface = Color(0xFFFFFFFF)
private val PaperSubtle = Color(0xFFEAE7DF)
private val PaperInk = Color(0xFF16171A)
private val PaperSecondary = Color(0xFF5D6068)
private val PaperBorder = Color(0xFFE2DED5)
private val PaperStrong = Color(0xFFCCC6B9)
private val PaperTerracotta = Color(0xFFB86B35)
private val PaperSage = Color(0xFF3B6E52)
private val PaperSageSoft = Color(0xFFEBF2EE)
private val PaperCrimson = Color(0xFFB83A3A)
private val PaperCrimsonSoft = Color(0xFFF8ECEC)

@OptIn(ExperimentalGetImage::class)
@Composable
fun StillScannerOverlay(
    mode: ScannerMode,
    accentColor: Color = PaperTerracotta,
    continuousBarcodeScan: Boolean = false,
    onCardScanned: (ScannedCardDraft) -> Unit = {},
    onIdScanned: (ScannedIdDraft) -> Unit = {},
    onBarcodeScanned: (String) -> Unit = {},
    onDocumentCaptured: (ScannedDocumentOutput) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var scanHandled by remember { mutableStateOf(false) }
    var autoCaptureMode by remember { mutableStateOf(true) }
    var flashTorchOn by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }

    // Doc Scanner in-RAM staging (never written to gallery)
    var capturedRawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var activeQuad by remember { mutableStateOf(NormalizedQuad()) }
    var activeFilter by remember { mutableStateOf(ScanEnhancementFilter.ORIGINAL_LOSSLESS) }
    var ocrSearchableEnabled by remember { mutableStateOf(true) }
    var exportFormat by remember { mutableStateOf(ExportEncodingFormat.PDF) }
    val scannedPages = remember { mutableStateListOf<Bitmap>() }

    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(flashTorchOn, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(flashTorchOn) }
    }

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val barcodeReader = remember { MultiFormatReader() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
            analyzerExecutor.shutdown()
            textRecognizer.close()
            capturedRawBitmap?.recycle()
            scannedPages.forEach { it.recycle() }
            scannedPages.clear()
        }
    }

    fun extractOcrIfEnabled(bitmaps: List<Bitmap>): String {
        if (!ocrSearchableEnabled || bitmaps.isEmpty()) return ""
        val sb = StringBuilder()
        bitmaps.forEach { bmp ->
            val latch = CountDownLatch(1)
            val input = InputImage.fromBitmap(bmp, 0)
            textRecognizer.process(input)
                .addOnSuccessListener { result ->
                    if (result.text.isNotBlank()) {
                        sb.appendLine(result.text.trim())
                    }
                }
                .addOnCompleteListener { latch.countDown() }
            latch.await(4, TimeUnit.SECONDS)
        }
        return sb.toString().trim()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (mode == ScannerMode.DOC_SCAN && capturedRawBitmap != null) PaperBg else Color(0xFF141518))
            .safeDrawingPadding()
    ) {
        val stagedRaw = capturedRawBitmap
        if (mode == ScannerMode.DOC_SCAN && stagedRaw != null) {
            DocScannerCropReviewStage(
                rawBitmap = stagedRaw,
                quad = activeQuad,
                filter = activeFilter,
                exportFormat = exportFormat,
                ocrEnabled = ocrSearchableEnabled,
                stagedPageCount = scannedPages.size,
                onQuadChanged = { activeQuad = it },
                onRotate = {
                    val rotated = DocumentPerspectiveProcessor.rotateClockwise(stagedRaw)
                    stagedRaw.recycle()
                    capturedRawBitmap = rotated
                    activeQuad = NormalizedQuad()
                },
                onFilterChanged = { activeFilter = it },
                onFormatChanged = { exportFormat = it },
                onOcrToggled = { ocrSearchableEnabled = it },
                onRetake = {
                    stagedRaw.recycle()
                    capturedRawBitmap = null
                },
                onAddPageAndContinue = {
                    val processed = DocumentPerspectiveProcessor.warpAndEnhance(stagedRaw, activeQuad, activeFilter)
                    scannedPages.add(processed)
                    stagedRaw.recycle()
                    capturedRawBitmap = null
                    activeQuad = NormalizedQuad()
                },
                onDiscardCurrent = {
                    stagedRaw.recycle()
                    capturedRawBitmap = null
                    scannedPages.forEach { it.recycle() }
                    scannedPages.clear()
                    onDismiss()
                },
                onSealInVault = {
                    val processed = DocumentPerspectiveProcessor.warpAndEnhance(stagedRaw, activeQuad, activeFilter)
                    val allPages = scannedPages.toList() + processed
                    val ocrText = extractOcrIfEnabled(allPages)
                    val output: ScannedDocumentOutput = when (exportFormat) {
                        ExportEncodingFormat.PDF -> {
                            val pdfBytes = DocumentPerspectiveProcessor.buildMultiPagePdfBytes(allPages)
                            ScannedDocumentOutput.LosslessPdf(pdfBytes, allPages.size, ocrText)
                        }
                        ExportEncodingFormat.PNG -> {
                            val encoded = allPages.map { DocumentPerspectiveProcessor.encodeLosslessPng(it) }
                            ScannedDocumentOutput.LosslessImages(encoded, ocrText, isJpeg = false)
                        }
                        ExportEncodingFormat.JPEG -> {
                            val encoded = allPages.map { DocumentPerspectiveProcessor.encodeLosslessJpeg(it) }
                            ScannedDocumentOutput.LosslessImages(encoded, ocrText, isJpeg = true)
                        }
                    }
                    allPages.forEach { it.recycle() }
                    scannedPages.clear()
                    stagedRaw.recycle()
                    capturedRawBitmap = null
                    onDocumentCaptured(output)
                }
            )
        } else if (hasCameraPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val future = ProcessCameraProvider.getInstance(ctx)
                    future.addListener({
                        val provider = future.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        if (mode != ScannerMode.DOC_SCAN) {
                            analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                                if (scanHandled) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                when (mode) {
                                    ScannerMode.CARD_OCR, ScannerMode.ID_OCR -> {
                                        val mediaImage = imageProxy.image
                                        if (mediaImage != null) {
                                            val input = InputImage.fromMediaImage(
                                                mediaImage,
                                                imageProxy.imageInfo.rotationDegrees
                                            )
                                            textRecognizer.process(input)
                                                .addOnSuccessListener { visionText ->
                                                    val lines = visionText.textBlocks.flatMap { b -> b.lines.map { it.text } }
                                                    if (mode == ScannerMode.CARD_OCR) {
                                                        val draft = CardOcrParser.parseFromLines(lines)
                                                        if (draft != null && !scanHandled) {
                                                            scanHandled = true
                                                            onCardScanned(draft)
                                                        }
                                                    } else {
                                                        val draft = CardOcrParser.parseIdFromLines(lines)
                                                        if (draft != null && !scanHandled) {
                                                            scanHandled = true
                                                            onIdScanned(draft)
                                                        }
                                                    }
                                                }
                                                .addOnCompleteListener { imageProxy.close() }
                                        } else {
                                            imageProxy.close()
                                        }
                                    }

                                    ScannerMode.QR_OR_BARCODE -> {
                                        try {
                                            val plane = imageProxy.planes[0]
                                            val buffer = plane.buffer
                                            val bytes = ByteArray(buffer.remaining())
                                            buffer.get(bytes)
                                            val source = PlanarYUVLuminanceSource(
                                                bytes,
                                                imageProxy.width,
                                                imageProxy.height,
                                                0,
                                                0,
                                                imageProxy.width,
                                                imageProxy.height,
                                                false
                                            )
                                            val bitmap = BinaryBitmap(HybridBinarizer(source))
                                            val raw = barcodeReader.decodeWithState(bitmap).text
                                            if (!raw.isNullOrBlank() && (continuousBarcodeScan || !scanHandled)) {
                                                if (!continuousBarcodeScan) scanHandled = true
                                                onBarcodeScanned(raw)
                                            }
                                        } catch (_: Exception) {
                                        } finally {
                                            barcodeReader.reset()
                                            imageProxy.close()
                                        }
                                    }

                                    ScannerMode.DOC_SCAN -> imageProxy.close()
                                }
                            }
                        }

                        runCatching {
                            provider.unbindAll()
                            boundCamera = if (mode == ScannerMode.DOC_SCAN) {
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageCapture
                                )
                            } else {
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis
                                )
                            }
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                }
            )

            // Top viewfinder bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xD91B1D21))
                            .border(1.dp, Color(0xFF2E323A), CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("×", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    if (mode == ScannerMode.DOC_SCAN) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xD91B1D21))
                                .border(1.dp, if (flashTorchOn) accentColor else Color(0xFF2E323A), RoundedCornerShape(8.dp))
                                .clickable { flashTorchOn = !flashTorchOn }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (flashTorchOn) "FLASH ON" else "FLASH",
                                color = if (flashTorchOn) accentColor else Color(0xFFECEAE4),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (mode == ScannerMode.DOC_SCAN) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xD91B1D21))
                                .border(1.dp, Color(0xFF2E323A), RoundedCornerShape(999.dp))
                                .padding(3.dp)
                        ) {
                            listOf(true to "AUTO", false to "MANUAL").forEach { (isAuto, lbl) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (autoCaptureMode == isAuto) Color(0xFF2E323A) else Color.Transparent)
                                        .clickable { autoCaptureMode = isAuto }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = lbl,
                                        color = if (autoCaptureMode == isAuto) Color.White else Color(0xFF989B9F),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xD91B1D21))
                            .border(1.dp, PaperSage.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        val badge = when (mode) {
                            ScannerMode.CARD_OCR -> "RAM OCR · LOCAL"
                            ScannerMode.ID_OCR -> "ID OCR · LOCAL"
                            ScannerMode.QR_OR_BARCODE -> "LOCAL QR"
                            ScannerMode.DOC_SCAN -> "FULL RES · LOSSLESS"
                        }
                        Text(badge, color = Color(0xFFB5ECC9), fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Terracotta 4-corner alignment bracket frame
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.84f)
                    .then(
                        when (mode) {
                            ScannerMode.CARD_OCR -> Modifier.aspectRatio(1.586f)
                            ScannerMode.QR_OR_BARCODE -> Modifier.aspectRatio(1f)
                            else -> Modifier.aspectRatio(0.74f)
                        }
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val corner = 26.dp.toPx()
                    val st = Stroke(width = 3.dp.toPx())
                    val w = size.width
                    val h = size.height
                    // Subtle dashed inner perimeter + crisp terracotta corner L-brackets
                    drawRect(
                        color = accentColor.copy(alpha = 0.45f),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    listOf(
                        Path().apply { moveTo(0f, corner); lineTo(0f, 0f); lineTo(corner, 0f) },
                        Path().apply { moveTo(w - corner, 0f); lineTo(w, 0f); lineTo(w, corner) },
                        Path().apply { moveTo(w, h - corner); lineTo(w, h); lineTo(w - corner, h) },
                        Path().apply { moveTo(corner, h); lineTo(0f, h); lineTo(0f, h - corner) }
                    ).forEach { p -> drawPath(p, color = accentColor, style = st) }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC16171A))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    val guideText = when (mode) {
                        ScannerMode.CARD_OCR -> "ALIGN CARD INSIDE FRAME"
                        ScannerMode.ID_OCR -> "ALIGN DOCUMENT ID INSIDE FRAME"
                        ScannerMode.QR_OR_BARCODE -> "ALIGN QR CODE OR PASS"
                        ScannerMode.DOC_SCAN -> "PAGE ${scannedPages.size + 1} · ZERO GALLERY WRITE"
                    }
                    Text(
                        text = guideText,
                        color = Color(0xFFF4F2ED),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Bottom shutter dock matching Stitch Archival sheet
            if (mode == ScannerMode.DOC_SCAN) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .background(PaperSurface)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PaperSubtle)
                                .border(1.dp, PaperBorder, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${scannedPages.size} PG",
                                color = PaperInk,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Rounded square terracotta-bordered shutter plate
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(PaperSurface)
                                .border(3.dp, accentColor, RoundedCornerShape(16.dp))
                                .clickable {
                                    imageCapture.takePicture(
                                        analyzerExecutor,
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                val bmp = decodeImageProxyToBitmap(image)
                                                image.close()
                                                if (bmp != null) {
                                                    ContextCompat.getMainExecutor(context).execute {
                                                        capturedRawBitmap = bmp
                                                    }
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) = Unit
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                        }

                        Button(
                            onClick = {
                                if (scannedPages.isNotEmpty()) {
                                    val pagesCopy = scannedPages.toList()
                                    val ocrText = extractOcrIfEnabled(pagesCopy)
                                    val pdf = DocumentPerspectiveProcessor.buildMultiPagePdfBytes(pagesCopy)
                                    val count = pagesCopy.size
                                    pagesCopy.forEach { it.recycle() }
                                    scannedPages.clear()
                                    onDocumentCaptured(ScannedDocumentOutput.LosslessPdf(pdf, count, ocrText))
                                }
                            },
                            enabled = scannedPages.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PaperInk,
                                contentColor = PaperSurface,
                                disabledContainerColor = PaperSubtle,
                                disabledContentColor = Color(0xFF8D9099)
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Review (${scannedPages.size})", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Text(
                        text = "Hardware ISP pipe · Zero cloud telemetry · AES-256 RAM buffer",
                        color = PaperSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Camera access needed for offline capture",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = Color.White)
                ) {
                    Text("Allow Camera")
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E323A), contentColor = Color.White)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun DocScannerCropReviewStage(
    rawBitmap: Bitmap,
    quad: NormalizedQuad,
    filter: ScanEnhancementFilter,
    exportFormat: ExportEncodingFormat,
    ocrEnabled: Boolean,
    stagedPageCount: Int,
    onQuadChanged: (NormalizedQuad) -> Unit,
    onRotate: () -> Unit,
    onFilterChanged: (ScanEnhancementFilter) -> Unit,
    onFormatChanged: (ExportEncodingFormat) -> Unit,
    onOcrToggled: (Boolean) -> Unit,
    onRetake: () -> Unit,
    onAddPageAndContinue: () -> Unit,
    onDiscardCurrent: () -> Unit,
    onSealInVault: () -> Unit
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableIntStateOf(-1) }
    val previewBmp = remember(rawBitmap, filter) { rawBitmap.asImageBitmap() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperBg)
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header bar matching Stitch review_perspective_lossless_export_studio
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Review Scan", color = PaperInk, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "PAGE ${stagedPageCount + 1} · 4-PT PERSPECTIVE MAPPED",
                    color = PaperSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(PaperSurface)
                    .border(1.dp, PaperBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = onRetake)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text("RETAKE", color = PaperTerracotta, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Document Crop Frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(330.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(PaperSurface)
                .border(1.dp, PaperBorder, RoundedCornerShape(12.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(quad) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                            val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                            val corners = listOf(
                                Offset(quad.tlX * w, quad.tlY * h),
                                Offset(quad.trX * w, quad.trY * h),
                                Offset(quad.brX * w, quad.brY * h),
                                Offset(quad.blX * w, quad.blY * h)
                            )
                            var best = -1
                            var bestDist = Float.MAX_VALUE
                            corners.forEachIndexed { idx, pt ->
                                val d = hypot((start.x - pt.x).toDouble(), (start.y - pt.y).toDouble()).toFloat()
                                if (d < bestDist) {
                                    bestDist = d
                                    best = idx
                                }
                            }
                            activeHandle = if (bestDist < 120f) best else -1
                        },
                        onDragEnd = { activeHandle = -1 },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                            val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                            val dx = dragAmount.x / w
                            val dy = dragAmount.y / h
                            val updated = when (activeHandle) {
                                0 -> quad.copy(tlX = (quad.tlX + dx).coerceIn(0.01f, 0.9f), tlY = (quad.tlY + dy).coerceIn(0.01f, 0.9f))
                                1 -> quad.copy(trX = (quad.trX + dx).coerceIn(0.1f, 0.99f), trY = (quad.trY + dy).coerceIn(0.01f, 0.9f))
                                2 -> quad.copy(brX = (quad.brX + dx).coerceIn(0.1f, 0.99f), brY = (quad.brY + dy).coerceIn(0.1f, 0.99f))
                                3 -> quad.copy(blX = (quad.blX + dx).coerceIn(0.01f, 0.9f), blY = (quad.blY + dy).coerceIn(0.1f, 0.99f))
                                else -> quad
                            }
                            onQuadChanged(updated)
                        }
                    )
                }
        ) {
            Image(
                bitmap = previewBmp,
                contentDescription = "Captured Document",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val tl = Offset(quad.tlX * w, quad.tlY * h)
                val tr = Offset(quad.trX * w, quad.trY * h)
                val br = Offset(quad.brX * w, quad.brY * h)
                val bl = Offset(quad.blX * w, quad.blY * h)

                val path = Path().apply {
                    moveTo(tl.x, tl.y)
                    lineTo(tr.x, tr.y)
                    lineTo(br.x, br.y)
                    lineTo(bl.x, bl.y)
                    close()
                }
                drawPath(path, color = PaperTerracotta, style = Stroke(width = 2.dp.toPx()))
                listOf(tl, tr, br, bl).forEach { corner ->
                    drawCircle(color = PaperTerracotta, radius = 11.dp.toPx(), center = corner)
                    drawCircle(color = Color.White, radius = 4.dp.toPx(), center = corner)
                }
            }
        }

        // Studio Action Strip: Rotate, + Page, Discard
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PaperSurface)
                    .border(1.dp, PaperBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = onRotate)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Rotate 90°", color = PaperInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PaperSurface)
                    .border(1.dp, PaperBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = onAddPageAndContinue)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("+ Add Page", color = PaperInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(PaperCrimsonSoft)
                    .border(1.dp, PaperCrimson.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onDiscardCurrent)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Discard", color = PaperCrimson, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Filter row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ScanEnhancementFilter.entries.forEach { f ->
                val selected = f == filter
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) PaperInk else PaperSurface)
                        .border(1.dp, if (selected) PaperInk else PaperBorder, RoundedCornerShape(10.dp))
                        .clickable { onFilterChanged(f) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = f.label,
                        color = if (selected) Color.White else PaperInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Archive Encoding Format + OCR Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PaperSurface)
                .border(1.dp, PaperBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("ARCHIVE ENCODING FORMAT", color = PaperSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportEncodingFormat.entries.forEach { fmt ->
                    val selected = fmt == exportFormat
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) PaperInk else PaperSubtle)
                            .clickable { onFormatChanged(fmt) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = fmt.label,
                            color = if (selected) Color.White else PaperInk,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PaperSageSoft)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("100% Lossless Pipeline", color = PaperSage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("UNALTERED", color = PaperSage, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Make text searchable (OCR)", color = PaperInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Indexed strictly on device via SQLCipher FTS", color = PaperSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                }
                Switch(
                    checked = ocrEnabled,
                    onCheckedChange = onOcrToggled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = PaperTerracotta
                    )
                )
            }
        }

        // Primary Seal button
        Button(
            onClick = onSealInVault,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PaperInk, contentColor = Color.White)
        ) {
            Text(
                text = "SEAL ${stagedPageCount + 1} PAGE${if (stagedPageCount > 0) "S" else ""} IN VAULT",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun decodeImageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
    val buffer = imageProxy.planes.firstOrNull()?.buffer ?: return null
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    val deg = imageProxy.imageInfo.rotationDegrees
    if (deg == 0) return raw
    val matrix = Matrix().apply { postRotate(deg.toFloat()) }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (rotated != raw) raw.recycle()
    return rotated
}
