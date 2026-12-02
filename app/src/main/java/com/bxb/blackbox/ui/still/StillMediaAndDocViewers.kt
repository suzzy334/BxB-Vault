package com.bxb.blackbox.ui.still

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.vault.AttachmentKind
import com.bxb.core.vault.DecryptingMediaDataSource
import com.bxb.core.vault.VaultAttachment
import com.bxb.core.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Full-screen Archival Paper RAM-only viewer matching:
 * - `encrypted_pdf_viewer_thesis_final_v4.pdf`
 * - `encrypted_video_player_property_walkthrough_4k.mp4`
 * - Lossless pinch-to-zoom Photos & generic Files
 */
@Composable
fun EncryptedAttachmentViewerDialog(
    attachment: VaultAttachment,
    vaultRepository: VaultRepository,
    onExportViaSaf: (VaultAttachment) -> Unit,
    onDelete: (VaultAttachment) -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalStillColors.current
    var pdfZoomed by remember { mutableStateOf(false) }
    var pdfRotationDeg by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).clickable(onClick = onClose)
            ) {
                StillIcon(glyph = StillGlyph.BACK_ARROW, contentDescription = "Close", size = 20.dp, tint = colors.ink)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (attachment.kind == AttachmentKind.VIDEO) "Evidence Reel Viewer" else if (attachment.kind == AttachmentKind.PDF) "Document Reader" else attachment.displayName,
                        color = colors.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${attachment.kind.label} · ${formatSize(attachment.byteSize)}",
                        color = colors.inkSecondary,
                        style = MonoTabularStyle,
                        fontSize = 10.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            StillLocalOnlyPill(onClick = {}, compact = true)
        }

        // Emerald RAM-only isolation banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.sageSoft)
                .border(1.dp, colors.sage.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Encrypted stream · Zero temp file write",
                color = colors.sage,
                style = MonoTabularStyle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "RAM-ONLY",
                color = colors.sage,
                style = MonoTabularStyle,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }

        when (attachment.kind) {
            AttachmentKind.PHOTO,
            AttachmentKind.FRONT,
            AttachmentKind.BACK,
            AttachmentKind.SCAN_PAGE -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    InMemoryLosslessImageView(attachment, vaultRepository)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StillSecondaryButton(text = "Export", glyph = StillGlyph.EXPORT_KEY, onClick = { onExportViaSaf(attachment) }, modifier = Modifier.weight(1f))
                    StillSecondaryButton(text = "Close", onClick = onClose, modifier = Modifier.weight(1f))
                }
            }

            AttachmentKind.PDF -> {
                InMemorySeekablePdfView(
                    attachment = attachment,
                    vaultRepository = vaultRepository,
                    zoomed = pdfZoomed,
                    rotationDeg = pdfRotationDeg,
                    onToggleZoom = { pdfZoomed = !pdfZoomed },
                    onRotate = { pdfRotationDeg = (pdfRotationDeg + 90f) % 360f },
                    onExport = { onExportViaSaf(attachment) },
                    modifier = Modifier.weight(1f)
                )
            }

            AttachmentKind.VIDEO -> {
                InMemoryStreamingVideoView(
                    attachment = attachment,
                    vaultRepository = vaultRepository,
                    onExportViaSaf = { onExportViaSaf(attachment) },
                    onPurgeAndClose = onClose,
                    modifier = Modifier.weight(1f)
                )
            }

            else -> {
                StillSurfaceCard(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        StillIcon(glyph = StillGlyph.DOC_FOLIO, contentDescription = null, size = 38.dp, tint = colors.accent)
                        Spacer(Modifier.height(12.dp))
                        Text(attachment.displayName, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "AES-256-GCM sealed · ${attachment.mimeType} · SHA-256 ${attachment.sha256Hex.take(14)}…",
                            color = colors.inkSecondary,
                            style = MonoTabularStyle,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(18.dp))
                        StillPrimaryButton(
                            text = "Save decrypted copy via System Picker",
                            glyph = StillGlyph.EXPORT_KEY,
                            accentFill = true,
                            onClick = { onExportViaSaf(attachment) },
                            modifier = Modifier.fillMaxWidth(0.9f)
                        )
                    }
                }
            }
        }

        StillGraduatedFrictionButton(
            idleLabel = "HOLD 0.85S TO ERASE ATTACHMENT",
            completedLabel = "ATTACHMENT ERASED",
            onConfirmed = { onDelete(attachment) }
        )
    }
}

@Composable
private fun InMemoryLosslessImageView(
    attachment: VaultAttachment,
    vaultRepository: VaultRepository
) {
    val colors = LocalStillColors.current
    var bitmap by remember(attachment.uuid) { mutableStateOf<ImageBitmap?>(null) }
    var loadError by remember(attachment.uuid) { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    val transformState = rememberTransformableState { _, zoomChange, _, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
    }

    LaunchedEffect(attachment.uuid) {
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = vaultRepository.decryptAttachmentBytes(attachment.uuid, maxBytes = 64 * 1024 * 1024)
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: error("Unsupported or corrupted image bytes.")
                SensitiveBuffer.wipe(bytes)
                decoded.asImageBitmap()
            }.onSuccess { bitmap = it }
                .onFailure { loadError = it.message ?: "Decrypt failed" }
        }
    }

    when {
        loadError != null -> Text(loadError!!, color = colors.crimson, fontSize = 12.sp)
        bitmap == null -> CircularProgressIndicator(color = colors.accent)
        else -> Image(
            bitmap = bitmap!!,
            contentDescription = attachment.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .transformable(transformState)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        )
    }
}

@Composable
private fun InMemorySeekablePdfView(
    attachment: VaultAttachment,
    vaultRepository: VaultRepository,
    zoomed: Boolean,
    rotationDeg: Float,
    onToggleZoom: () -> Unit,
    onRotate: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = LocalStillColors.current
    var pageIndex by remember(attachment.uuid) { mutableIntStateOf(0) }
    var pageCount by remember(attachment.uuid) { mutableIntStateOf(0) }
    var renderedPage by remember(attachment.uuid) { mutableStateOf<ImageBitmap?>(null) }
    var errorMsg by remember(attachment.uuid) { mutableStateOf<String?>(null) }

    val holder = remember(attachment.uuid) { mutableStateOf<Pair<PdfRenderer, () -> Unit>?>(null) }

    DisposableEffect(attachment.uuid) {
        onDispose {
            holder.value?.second?.invoke()
            holder.value = null
        }
    }

    LaunchedEffect(attachment.uuid) {
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = vaultRepository.decryptAttachmentBytes(attachment.uuid, maxBytes = 64 * 1024 * 1024)
                val ht = HandlerThread("bxb_pdf_proxy").apply { start() }
                val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
                val pfd = storageManager.openProxyFileDescriptor(
                    ParcelFileDescriptor.MODE_READ_ONLY,
                    object : ProxyFileDescriptorCallback() {
                        override fun onGetSize(): Long = bytes.size.toLong()
                        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                            if (offset < 0 || offset >= bytes.size) return 0
                            val len = minOf(size, (bytes.size - offset).toInt())
                            System.arraycopy(bytes, offset.toInt(), data, 0, len)
                            return len
                        }

                        override fun onRelease() {
                            SensitiveBuffer.wipe(bytes)
                        }
                    },
                    Handler(ht.looper)
                )
                val renderer = PdfRenderer(pfd)
                pageCount = renderer.pageCount
                val cleanup = {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                    runCatching { ht.quitSafely() }
                    Unit
                }
                Pair(renderer, cleanup)
            }.onSuccess { pair ->
                holder.value = pair
            }.onFailure {
                errorMsg = it.message ?: "Unable to open PDF"
            }
        }
    }

    LaunchedEffect(holder.value, pageIndex) {
        val pair = holder.value ?: return@LaunchedEffect
        val renderer = pair.first
        if (pageCount <= 0) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val safeIdx = pageIndex.coerceIn(0, pageCount - 1)
            val page = renderer.openPage(safeIdx)
            val w = page.width.coerceAtLeast(800)
            val h = page.height.coerceAtLeast(1000)
            val bmp = createBitmap(w, h)
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            renderedPage = bmp.asImageBitmap()
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Metadata strip matching `encrypted_pdf_viewer`
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(attachment.displayName, color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
            Text(
                text = "SHA-256: ${attachment.sha256Hex.take(6)}…",
                color = colors.inkSecondary,
                style = MonoTabularStyle,
                fontSize = 10.sp
            )
            Text(
                text = "  ${(pageIndex + 1).toString().padStart(2, '0')} / ${pageCount.coerceAtLeast(1).toString().padStart(2, '0')}",
                color = colors.ink,
                style = MonoTabularStyle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Paper document viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            when {
                errorMsg != null -> Text(errorMsg!!, color = colors.crimson, fontSize = 12.sp)
                renderedPage == null -> CircularProgressIndicator(color = colors.accent)
                else -> Image(
                    bitmap = renderedPage!!,
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .graphicsLayer {
                            val s = if (zoomed) 1.55f else 1f
                            scaleX = s
                            scaleY = s
                            rotationZ = rotationDeg
                        }
                )
            }
        }

        // Balanced 2-row controls prevent label cramping on 360dp devices
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StillSecondaryButton(
                    text = "Prev",
                    enabled = pageIndex > 0,
                    onClick = { if (pageIndex > 0) pageIndex-- },
                    modifier = Modifier.weight(1f)
                )
                StillSecondaryButton(
                    text = "Next",
                    enabled = pageIndex < pageCount - 1,
                    onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                    modifier = Modifier.weight(1f)
                )
                StillSecondaryButton(
                    text = if (zoomed) "155%" else "100%",
                    onClick = onToggleZoom,
                    modifier = Modifier.weight(0.9f)
                )
                StillSecondaryButton(
                    text = "Rot",
                    glyph = StillGlyph.ROTATE_CW,
                    onClick = onRotate,
                    modifier = Modifier.weight(1f)
                )
            }
            StillPrimaryButton(
                text = "Export PDF via SAF",
                glyph = StillGlyph.EXPORT_KEY,
                accentFill = true,
                onClick = onExport
            )
        }
    }
}

@Composable
private fun InMemoryStreamingVideoView(
    attachment: VaultAttachment,
    vaultRepository: VaultRepository,
    onExportViaSaf: () -> Unit,
    onPurgeAndClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalStillColors.current
    var mediaSource by remember(attachment.uuid) { mutableStateOf<DecryptingMediaDataSource?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(true) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var errorMsg by remember(attachment.uuid) { mutableStateOf<String?>(null) }

    LaunchedEffect(attachment.uuid) {
        runCatching {
            vaultRepository.openAttachmentVideoSource(attachment.uuid)
        }.onSuccess { src ->
            mediaSource = src
        }.onFailure {
            errorMsg = it.message ?: "Unable to stream encrypted video"
        }
    }

    LaunchedEffect(mediaPlayer, isPlaying) {
        while (isActive && mediaPlayer != null) {
            runCatching {
                val mp = mediaPlayer!!
                if (mp.duration > 0) {
                    durationMs = mp.duration
                    positionMs = mp.currentPosition
                }
            }
            delay(400L)
        }
    }

    DisposableEffect(attachment.uuid) {
        onDispose {
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
            runCatching { mediaSource?.close() }
            mediaSource = null
        }
    }

    val activeSource = mediaSource
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Video surface card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141518))
        ) {
            if (errorMsg != null) {
                Text(errorMsg!!, color = colors.crimson, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
            } else if (activeSource == null) {
                CircularProgressIndicator(color = colors.accent, modifier = Modifier.align(Alignment.Center))
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(h: SurfaceHolder) {
                                    runCatching {
                                        val mp = MediaPlayer().apply {
                                            setDisplay(h)
                                            setDataSource(activeSource)
                                            isLooping = true
                                            setOnPreparedListener {
                                                durationMs = it.duration.coerceAtLeast(0)
                                                it.start()
                                                isPlaying = true
                                            }
                                            prepareAsync()
                                        }
                                        mediaPlayer = mp
                                    }.onFailure { err ->
                                        errorMsg = "Codec error: ${err.message}"
                                    }
                                }

                                override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                                override fun surfaceDestroyed(h: SurfaceHolder) {
                                    runCatching { mediaPlayer?.stop() }
                                    runCatching { mediaPlayer?.release() }
                                    mediaPlayer = null
                                }
                            })
                        }
                    }
                )
            }

            // Chunk indicator overlay
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB316171A))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "AES-256 CHUNKS · RAM STREAM",
                    color = Color.White,
                    style = MonoTabularStyle,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Play / Pause pill + speed top-right
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0x9916171A))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isPlaying) "PAUSE" else "PLAY",
                    color = colors.accent,
                    style = MonoTabularStyle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        val mp = mediaPlayer ?: return@clickable
                        if (isPlaying) {
                            mp.pause()
                            isPlaying = false
                        } else {
                            mp.start()
                            isPlaying = true
                        }
                    }
                )
                Text(
                    text = "${formatMmSs(positionMs)} / ${formatMmSs(durationMs)}",
                    color = Color.White,
                    style = MonoTabularStyle,
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${speed}×",
                    color = Color.White,
                    style = MonoTabularStyle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        val next = when (speed) {
                            1.0f -> 1.5f
                            1.5f -> 2.0f
                            else -> 1.0f
                        }
                        speed = next
                        runCatching {
                            mediaPlayer?.playbackParams = PlaybackParams().setSpeed(next)
                        }
                    }
                )
            }
        }

        if (durationMs > 0) {
            Slider(
                value = positionMs.toFloat(),
                onValueChange = { pos ->
                    positionMs = pos.toInt()
                    runCatching { mediaPlayer?.seekTo(positionMs) }
                },
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.borderStrong
                )
            )
        }

        // Volatile memory notice
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.sageSoft)
                .border(1.dp, colors.sage.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StillIcon(glyph = StillGlyph.SHIELD_CHECK, contentDescription = null, size = 20.dp, tint = colors.sage)
            Text(
                text = "VOLATILE MEMORY VAULT · Streaming chunks directly into RAM. Zero plaintext video bytes written to flash.",
                color = colors.ink,
                style = MonoTabularStyle,
                fontSize = 10.sp
            )
        }

        StillSurfaceCard(padding = 12.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("RECORD SPECS · INTEGRITY VERIFIED", color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 10.sp)
                SpecLine("Source File", attachment.displayName)
                SpecLine("Size", formatSize(attachment.byteSize))
                SpecLine("Mode", "BXBS1 Chunked AES-256-GCM")
                SpecLine("SHA-256 Digest", attachment.sha256Hex.take(24) + "…")
            }
        }

        StillPrimaryButton(
            text = "Export Encrypted Stream via SAF",
            glyph = StillGlyph.EXPORT_KEY,
            accentFill = true,
            onClick = onExportViaSaf
        )
        StillSecondaryButton(
            text = "PURGE RUNTIME DECRYPT BUFFER FROM RAM",
            onClick = {
                runCatching { mediaPlayer?.stop() }
                runCatching { mediaPlayer?.release() }
                mediaPlayer = null
                runCatching { mediaSource?.close() }
                mediaSource = null
                onPurgeAndClose()
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SpecLine(label: String, value: String) {
    val colors = LocalStillColors.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.inkSecondary, fontSize = 12.sp, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = colors.ink,
            style = MonoTabularStyle,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun formatMmSs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    return java.lang.String.format(java.util.Locale.US, "%02d:%02d", min, sec)
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> java.lang.String.format(java.util.Locale.US, "%.2f GB", bytes / (1024f * 1024f * 1024f))
    bytes >= 1024L * 1024L -> java.lang.String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
