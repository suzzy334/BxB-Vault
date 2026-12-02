package com.bxb.blackbox.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.platform.MdmPolicy
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillIcon
import com.bxb.blackbox.ui.still.StillLocalOnlyPill
import com.bxb.blackbox.ui.still.StillMotion
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.blackbox.ui.viewmodel.TransferStage
import com.bxb.blackbox.ui.viewmodel.TransferUiState
import com.bxb.feature.scan.BarcodeGenerator
import com.bxb.feature.scan.ScannerMode
import com.bxb.feature.scan.StillScannerOverlay

private enum class PassphrasePurpose {
    EXPORT_FILE,
    IMPORT_FILE,
    GENERATE_MULTI_QR,
    COMPLETE_MULTI_QR_IMPORT
}

/**
 * Unified Transfer Hub routing across:
 * 1. Transfer Home (Send vault / Receive vault / .bxbvault SAF fallback)
 * 2. Send Pairing QR + 3-word SAS + Animated Optical Multi-QR streaming
 * 3. Receive QR Scanner + 3-word SAS Match confirmation modal + Passphrase import
 * 4. Prompt B Screen #31: Transfer Progress & Completion Screen
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferRouteScreen(
    uiState: TransferUiState,
    mdmPolicy: MdmPolicy,
    onBackHome: () -> Unit,
    onResetToHome: () -> Unit,
    onStartSendPairing: () -> Unit,
    onStartReceiveScanner: () -> Unit,
    onPairingOrFrameScanned: (String) -> Unit,
    onConfirmSasMatch: () -> Unit,
    onGenerateMultiQrStream: (CharArray) -> Unit,
    onStepMultiQrChunk: (Int) -> Unit,
    onMarkOpticalComplete: () -> Unit,
    onExportEncryptedFile: (Uri, CharArray) -> Unit,
    onImportEncryptedFile: (Uri, CharArray) -> Unit,
    onCompleteQrImport: (CharArray) -> Unit
) {
    val colors = LocalStillColors.current
    var pendingPurpose by remember { mutableStateOf<PassphrasePurpose?>(null) }
    var pendingSafUri by remember { mutableStateOf<Uri?>(null) }
    var passphraseInput by remember { mutableStateOf("") }

    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            pendingSafUri = uri
            pendingPurpose = PassphrasePurpose.EXPORT_FILE
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingSafUri = uri
            pendingPurpose = PassphrasePurpose.IMPORT_FILE
        }
    }

    if (uiState.assembledQrArmorPayload != null && pendingPurpose == null && uiState.stage == TransferStage.RECEIVE_SCAN) {
        pendingPurpose = PassphrasePurpose.COMPLETE_MULTI_QR_IMPORT
    }

    val activePurpose = pendingPurpose
    if (activePurpose != null) {
        AlertDialog(
            onDismissRequest = {
                passphraseInput = ""
                pendingPurpose = null
                pendingSafUri = null
            },
            containerColor = colors.surface,
            title = {
                Text(
                    text = when (activePurpose) {
                        PassphrasePurpose.EXPORT_FILE -> "Encrypt .bxbvault Archive"
                        PassphrasePurpose.IMPORT_FILE -> "Decrypt .bxbvault Archive"
                        PassphrasePurpose.GENERATE_MULTI_QR -> "Set Optical Transfer Passphrase"
                        PassphrasePurpose.COMPLETE_MULTI_QR_IMPORT -> "Unlock Received QR Vault"
                    },
                    color = colors.ink,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (activePurpose == PassphrasePurpose.EXPORT_FILE || activePurpose == PassphrasePurpose.GENERATE_MULTI_QR) {
                            "Choose a temporary transfer passphrase (min 8 chars) to seal the offline stream."
                        } else {
                            "Enter the sender's transfer passphrase to verify & merge items into BxB."
                        },
                        color = colors.inkSecondary,
                        fontSize = 12.sp
                    )
                    com.bxb.blackbox.ui.still.StillSecretOutlinedField(
                        value = passphraseInput,
                        onValueChange = { passphraseInput = it },
                        label = "Transfer Passphrase",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val minLen = if (activePurpose == PassphrasePurpose.EXPORT_FILE || activePurpose == PassphrasePurpose.GENERATE_MULTI_QR) 8 else 1
                TextButton(
                    enabled = passphraseInput.length >= minLen && !uiState.isBusy,
                    onClick = {
                        val chars = passphraseInput.toCharArray()
                        passphraseInput = ""
                        val uri = pendingSafUri
                        val p = activePurpose
                        pendingPurpose = null
                        pendingSafUri = null
                        when (p) {
                            PassphrasePurpose.EXPORT_FILE -> uri?.let { onExportEncryptedFile(it, chars) }
                            PassphrasePurpose.IMPORT_FILE -> uri?.let { onImportEncryptedFile(it, chars) }
                            PassphrasePurpose.GENERATE_MULTI_QR -> onGenerateMultiQrStream(chars)
                            PassphrasePurpose.COMPLETE_MULTI_QR_IMPORT -> onCompleteQrImport(chars)
                        }
                    }
                ) {
                    Text("Proceed", color = colors.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        passphraseInput = ""
                        pendingPurpose = null
                        pendingSafUri = null
                        if (activePurpose == PassphrasePurpose.COMPLETE_MULTI_QR_IMPORT) onResetToHome()
                    }
                ) {
                    Text("Cancel", color = colors.inkSecondary)
                }
            }
        )
    }

    when (uiState.stage) {
        TransferStage.HOME -> {
            TransferHomeScreen(
                uiState = uiState,
                mdmPolicy = mdmPolicy,
                onBackHome = onBackHome,
                onSendVault = onStartSendPairing,
                onReceiveVault = onStartReceiveScanner,
                onExportFile = {
                    val ts = System.currentTimeMillis() / 1000L
                    exportFileLauncher.launch("bxb_vault_${ts}.bxbvault")
                },
                onImportFile = {
                    importFileLauncher.launch(arrayOf("*/*"))
                }
            )
        }

        TransferStage.SEND_PAIRING -> {
            SendPairingQrScreen(
                uiState = uiState,
                onBack = onResetToHome,
                onGenerateMultiQr = { pendingPurpose = PassphrasePurpose.GENERATE_MULTI_QR },
                onStepChunk = onStepMultiQrChunk,
                onMarkOpticalComplete = onMarkOpticalComplete,
                onExportFileInstead = {
                    val ts = System.currentTimeMillis() / 1000L
                    exportFileLauncher.launch("bxb_vault_${ts}.bxbvault")
                }
            )
        }

        TransferStage.RECEIVE_SCAN,
        TransferStage.RECEIVE_SAS_MATCH -> {
            Box(modifier = Modifier.fillMaxSize()) {
                StillScannerOverlay(
                    mode = ScannerMode.QR_OR_BARCODE,
                    continuousBarcodeScan = true,
                    onBarcodeScanned = onPairingOrFrameScanned,
                    onDismiss = onResetToHome
                )

                // Live multi-QR assembly progress pill at bottom
                val scanProgress = uiState.multiQrScanProgress
                if (scanProgress != null) {
                    StillSurfaceCard(
                        padding = 12.dp,
                        borderColor = colors.accent,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "RECEIVING OPTICAL QR",
                                color = colors.accent,
                                style = MonoTabularStyle,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${scanProgress.first} / ${scanProgress.second} frames",
                                color = colors.ink,
                                style = MonoTabularStyle,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (uiState.stage == TransferStage.RECEIVE_SAS_MATCH) {
                    ModalBottomSheet(
                        onDismissRequest = onResetToHome,
                        containerColor = colors.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            StillLocalOnlyPill(onClick = {})
                            Text("Do these 3 words match?", color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Confirm the exact 3 words appear on the sending device before transferring.",
                                color = colors.inkSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            StillSurfaceCard(padding = 16.dp, backgroundColor = colors.bgSubtle, borderColor = colors.borderStrong) {
                                Text(
                                    text = uiState.sasWords.joinToString("  ·  "),
                                    color = colors.ink,
                                    style = MonoTabularStyle,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                StillSecondaryButton(
                                    text = "No, stop",
                                    onClick = onResetToHome,
                                    modifier = Modifier.weight(1f)
                                )
                                StillPrimaryButton(
                                    text = "Yes, they match",
                                    glyph = StillGlyph.CHECK,
                                    accentFill = true,
                                    onClick = onConfirmSasMatch,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }

        TransferStage.IN_PROGRESS,
        TransferStage.COMPLETE -> {
            TransferProgressDoneScreen(
                uiState = uiState,
                onDone = {
                    onResetToHome()
                    onBackHome()
                }
            )
        }
    }
}

@Composable
private fun TransferHomeScreen(
    uiState: TransferUiState,
    mdmPolicy: MdmPolicy,
    onBackHome: () -> Unit,
    onSendVault: () -> Unit,
    onReceiveVault: () -> Unit,
    onExportFile: () -> Unit,
    onImportFile: () -> Unit
) {
    val colors = LocalStillColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onBackHome),
                    contentAlignment = Alignment.Center
                ) {
                    StillIcon(glyph = StillGlyph.BACK_ARROW, contentDescription = "Back", size = 18.dp, tint = colors.ink)
                }
                Text("Transfer", color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }
            StillLocalOnlyPill(onClick = {}, compact = true)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Payload Summary Card matching Stitch `transfer_qr_home`
            StillSurfaceCard(padding = 16.dp, extruded = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("VAULT PAYLOAD", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(formatStorageCompact(uiState.stats.estimatedPayloadBytes), color = colors.ink, style = MonoTabularStyle, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("Encrypted size", color = colors.inkSecondary, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${uiState.stats.itemCount}", color = colors.ink, style = MonoTabularStyle, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("Sealed items", color = colors.inkSecondary, fontSize = 11.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("AES-256", color = colors.sage, style = MonoTabularStyle, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(if (uiState.stats.canTransferViaOpticalQr) "Optical QR OK" else "Use File/USB-C", color = colors.inkSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }

            StillPrimaryButton(
                text = "Send vault",
                glyph = StillGlyph.TRANSFER_QR,
                enabled = !mdmPolicy.disableExport,
                onClick = onSendVault
            )

            StillSecondaryButton(
                text = "Receive vault",
                glyph = StillGlyph.SCANNER_FRAME,
                onClick = onReceiveVault,
                modifier = Modifier.fillMaxWidth()
            )

            if (mdmPolicy.disableExport) {
                StillSurfaceCard(padding = 12.dp, backgroundColor = colors.crimsonSoft, borderColor = colors.crimson) {
                    Text("Outgoing transfers disabled by device administrator policy.", color = colors.crimson, fontSize = 12.sp)
                }
            }

            HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = 4.dp))

            // Encrypted .bxbvault SAF / USB-C Archive Transfer
            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("OFFLINE .BXBVAULT ARCHIVE", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                    Text(
                        text = "Transfer complete lossless photos, videos, PDFs, and cards via encrypted .bxbvault file.",
                        color = colors.inkSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StillSecondaryButton(
                            text = "Export file",
                            glyph = StillGlyph.EXPORT_KEY,
                            enabled = !mdmPolicy.disableExport,
                            onClick = onExportFile,
                            modifier = Modifier.weight(1f)
                        )
                        StillSecondaryButton(
                            text = "Import file",
                            glyph = StillGlyph.DOC_FOLIO,
                            onClick = onImportFile,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SendPairingQrScreen(
    uiState: TransferUiState,
    onBack: () -> Unit,
    onGenerateMultiQr: () -> Unit,
    onStepChunk: (Int) -> Unit,
    onMarkOpticalComplete: () -> Unit,
    onExportFileInstead: () -> Unit
) {
    val colors = LocalStillColors.current
    val showingMultiQr = uiState.multiQrChunks.isNotEmpty()
    val qrPayload = if (showingMultiQr) {
        uiState.multiQrChunks.getOrElse(uiState.multiQrCurrentIndex) { uiState.sendPairingQrPayload }
    } else {
        uiState.sendPairingQrPayload
    }
    val qrBitmap = produceState<ImageBitmap?>(initialValue = null, qrPayload) {
        value = withContext(Dispatchers.Default) {
            BarcodeGenerator.generateQrBitmap(qrPayload, 640)
        }
    }.value
    val mins = uiState.expirySecondsLeft / 60
    val secs = uiState.expirySecondsLeft % 60

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    StillIcon(glyph = StillGlyph.BACK_ARROW, contentDescription = "Back", size = 18.dp, tint = colors.ink)
                }
                Text(
                    text = if (showingMultiQr) "Optical QR Stream" else "Send Pairing QR",
                    color = colors.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = String.format(java.util.Locale.US, "%02d:%02d", mins, secs),
                color = colors.accent,
                style = MonoTabularStyle,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StillSurfaceCard(padding = 16.dp, extruded = true) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .padding(10.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "Transfer QR Code",
                                modifier = Modifier.size(236.dp)
                            )
                        }
                    }
                    Text(
                        text = if (showingMultiQr) {
                            "Chunk ${uiState.multiQrCurrentIndex + 1} of ${uiState.multiQrChunks.size}"
                        } else {
                            "Scan from new phone."
                        },
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 3-word SAS Check Pill
            StillSurfaceCard(padding = 12.dp, backgroundColor = colors.bgSubtle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("3-WORD SAS", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
                    Text(
                        text = uiState.sasWords.joinToString(" · "),
                        color = colors.ink,
                        style = MonoTabularStyle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!showingMultiQr) {
                StillPrimaryButton(
                    text = if (uiState.stats.canTransferViaOpticalQr) "Start Optical QR Stream" else "Vault Too Large · Export .bxbvault",
                    glyph = if (uiState.stats.canTransferViaOpticalQr) StillGlyph.TRANSFER_QR else StillGlyph.EXPORT_KEY,
                    accentFill = true,
                    onClick = if (uiState.stats.canTransferViaOpticalQr) onGenerateMultiQr else onExportFileInstead
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StillSecondaryButton("Prev", onClick = { onStepChunk(-1) }, modifier = Modifier.weight(1f))
                    StillSecondaryButton("Next", onClick = { onStepChunk(1) }, modifier = Modifier.weight(1f))
                }
                StillPrimaryButton(
                    text = "Done · Sent to New Device",
                    glyph = StillGlyph.CHECK,
                    accentFill = true,
                    onClick = onMarkOpticalComplete
                )
            }
        }
    }
}

/**
 * Prompt B Screen #31: Transfer Progress & Completion Screen.
 */
@Composable
fun TransferProgressDoneScreen(
    uiState: TransferUiState,
    onDone: () -> Unit
) {
    val colors = LocalStillColors.current
    val animatedFrac by animateFloatAsState(
        targetValue = uiState.transferProgressFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 360, easing = StillMotion.Easing),
        label = "transferProgress"
    )
    val completed = uiState.stage == TransferStage.COMPLETE

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("BxB TRANSFER", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
            StillLocalOnlyPill(onClick = {})
        }

        StillSurfaceCard(padding = 22.dp, extruded = true, borderColor = if (completed) colors.sage else colors.border) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (completed) colors.sageSoft else colors.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    StillIcon(
                        glyph = if (completed) StillGlyph.CHECK else StillGlyph.TRANSFER_QR,
                        contentDescription = null,
                        size = 26.dp,
                        tint = if (completed) colors.sage else colors.accent
                    )
                }

                Text(
                    text = if (completed) "Transfer complete" else uiState.transferStatusTitle.ifBlank { "Transferring..." },
                    color = colors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                // Terracotta progress track
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.bgSubtle)
                        .border(1.dp, colors.border, RoundedCornerShape(4.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFrac)
                            .background(if (completed) colors.sage else colors.accent)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${uiState.transferredItemCount} items",
                        color = colors.inkSecondary,
                        style = MonoTabularStyle,
                        fontSize = 12.sp
                    )
                    Text(
                        text = formatStorageCompact(uiState.transferredBytes),
                        color = colors.ink,
                        style = MonoTabularStyle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (completed) {
            StillPrimaryButton(
                text = "Return to Vault",
                glyph = StillGlyph.LOCK_DETENT,
                accentFill = true,
                onClick = onDone
            )
        } else {
            Spacer(Modifier.height(50.dp))
        }
    }
}
