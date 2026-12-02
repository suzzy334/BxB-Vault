package com.bxb.blackbox.ui.screens

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.bxb.blackbox.ui.still.EncryptedAttachmentViewerDialog
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillClipboardBurnBanner
import com.bxb.blackbox.ui.still.StillDetentToggle
import com.bxb.blackbox.ui.still.StillExtrudedChip
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillGraduatedFrictionButton
import com.bxb.blackbox.ui.still.StillIcon
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillSurfaceCard
import kotlinx.coroutines.delay
import com.bxb.blackbox.ui.viewmodel.ItemDetailUiState
import com.bxb.blackbox.ui.viewmodel.ItemEditorUiState
import com.bxb.blackbox.ui.viewmodel.SessionUiState
import com.bxb.core.cards.ScannedIdDraft
import com.bxb.core.vault.FieldType
import com.bxb.core.vault.ItemTemplate
import com.bxb.core.vault.SensitivityTier
import com.bxb.core.vault.TemplateFieldSpec
import com.bxb.core.vault.VaultAttachment
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultRepository
import com.bxb.core.vault.VaultSection
import com.bxb.feature.scan.PassBarcodeFormat
import com.bxb.feature.scan.ScannedDocumentOutput
import com.bxb.feature.scan.ScannerMode
import com.bxb.feature.scan.StillScannerOverlay

/**
 * Rich Detail Screen for Identity, Tickets (with Max Brightness & ZXing barcode),
 * Reports & Folios (filmstrip + RAM PdfRenderer viewer), Crypto Seed Grids (12/24-word masked reveal),
 * Vehicle, Education & Work, Files, Media, and Secret Notes.
 */
@Composable
fun UniversalItemDetailScreen(
    detailState: ItemDetailUiState,
    sessionState: SessionUiState,
    vaultRepository: VaultRepository,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onUnlockPerItem: (FragmentActivity) -> Unit,
    onRevealTier2: (FragmentActivity) -> Unit,
    onSelectFolioPage: (Int) -> Unit,
    onToggleTicketBrightness: () -> Unit,
    onChangeBarcodeFormat: (PassBarcodeFormat) -> Unit,
    onCopyField: (String, String) -> Unit,
    onClearClipboardNow: () -> Unit,
    onAttachDocumentUri: (Uri, Boolean) -> Unit,
    onAttachScannedDoc: (ScannedDocumentOutput) -> Unit,
    onOpenAttachment: (VaultAttachment) -> Unit,
    onCloseAttachment: () -> Unit,
    onExportAttachmentToUri: (VaultAttachment, Uri) -> Unit,
    onDeleteAttachment: (VaultAttachment) -> Unit,
    onDeleteItem: () -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as FragmentActivity
    val item = detailState.item
    val tpl = detailState.template
    var showDocScanner by remember { mutableStateOf(false) }
    var pendingExportAttachment by remember { mutableStateOf<VaultAttachment?>(null) }

    val openFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onAttachDocumentUri(uri, false)
    }
    val createExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val att = pendingExportAttachment
        pendingExportAttachment = null
        if (uri != null && att != null) {
            onExportAttachmentToUri(att, uri)
        }
    }

    // Wake-brightness boost strictly scoped to active Boarding Pass view and restored on dispose
    DisposableEffect(detailState.ticketBrightnessBoost, activity) {
        val window = activity.window
        val prev = window.attributes.screenBrightness
        if (detailState.ticketBrightnessBoost) {
            window.attributes = window.attributes.apply { screenBrightness = 1.0f }
        }
        onDispose {
            window.attributes = window.attributes.apply { screenBrightness = prev }
        }
    }

    if (item == null) {
        Box(modifier = Modifier.fillMaxSize().background(colors.bg), contentAlignment = Alignment.Center) {
            Text("Loading item...", color = colors.inkSecondary, fontSize = 13.sp)
        }
        return
    }

    if (detailState.isLockedByPerItemAuth) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .safeDrawingPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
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
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StillSurfaceCard(padding = 16.dp, extruded = true) {
                    StillIcon(glyph = StillGlyph.BIOMETRIC, contentDescription = null, size = 34.dp, tint = colors.accent)
                }
                Text(item.title, color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Per-item biometric seal enabled.", color = colors.inkSecondary, fontSize = 13.sp)
                StillPrimaryButton(
                    text = "Confirm Biometric",
                    glyph = StillGlyph.BIOMETRIC,
                    accentFill = true,
                    onClick = { onUnlockPerItem(activity) },
                    modifier = Modifier.fillMaxWidth(0.75f)
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        return
    }

    val viewingAtt = detailState.inspectingAttachment
    if (viewingAtt != null) {
        EncryptedAttachmentViewerDialog(
            attachment = viewingAtt,
            vaultRepository = vaultRepository,
            onExportViaSaf = { att ->
                pendingExportAttachment = att
                createExportLauncher.launch(att.displayName)
            },
            onDelete = onDeleteAttachment,
            onClose = onCloseAttachment
        )
        return
    }

    if (showDocScanner) {
        StillScannerOverlay(
            mode = ScannerMode.DOC_SCAN,
            onDocumentCaptured = { output ->
                showDocScanner = false
                onAttachScannedDoc(output)
            },
            onDismiss = { showDocScanner = false }
        )
        return
    }

    val isTicketOrPass = detailState.passBarcodeBitmap != null
    val hasSeedPhrase = item.templateId == "bitcoin_crypto_wallet" || item.sealedTier2Values.containsKey("seed_phrase")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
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
                Column {
                    Text(item.title, color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = item.issuer.ifBlank { tpl?.name ?: "Vault Record" },
                        color = colors.inkSecondary,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
            }
            StillSecondaryButton(text = "Edit", onClick = { onEdit(item.id) })
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            StillClipboardBurnBanner(
                secondsRemaining = sessionState.clipboardBurnSeconds,
                onClearNow = onClearClipboardNow
            )

            // Scannable Pass / Ticket Barcode Card + Brightness Max Wake Lock
            if (isTicketOrPass) {
                StillSurfaceCard(padding = 16.dp, extruded = true) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("PASS CODE", color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            StillSecondaryButton(
                                text = if (detailState.ticketBrightnessBoost) "Bright ON" else "Max Bright",
                                glyph = StillGlyph.BRIGHTNESS_MAX,
                                onClick = onToggleTicketBrightness
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = detailState.passBarcodeBitmap,
                                contentDescription = "Scannable Boarding Pass Code",
                                modifier = Modifier.size(196.dp)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PassBarcodeFormat.entries.forEach { fmt ->
                                StillExtrudedChip(
                                    label = fmt.label,
                                    selected = fmt == detailState.selectedBarcodeFormat,
                                    onClick = { onChangeBarcodeFormat(fmt) }
                                )
                            }
                        }
                    }
                }
            }

            // Crypto Seed Phrase 12/24-word 3x4 Masked Grid (`bitcoin_cold_vault_1_seed_phrase_detail`)
            if (hasSeedPhrase) {
                val wordsRaw = detailState.revealedTier2Values["seed_phrase"].orEmpty()
                val words = remember(wordsRaw) {
                    wordsRaw.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
                }
                StillSurfaceCard(padding = 14.dp, backgroundColor = Color(0xFF1F2227), borderColor = Color(0xFF353841), extruded = true) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("RECOVERY SEED GRID", color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (detailState.tier2Revealed) "HIDE (${detailState.tier2CountdownSeconds}s)" else "BIOMETRIC SEALED",
                                color = Color(0xFFA5ABB6),
                                style = MonoTabularStyle,
                                fontSize = 10.sp
                            )
                        }

                        val slotCount = if (words.size > 12) words.size else 12
                        var revealedSlots by remember { mutableIntStateOf(0) }
                        LaunchedEffect(detailState.tier2Revealed, slotCount) {
                            if (!detailState.tier2Revealed) {
                                revealedSlots = 0
                            } else {
                                revealedSlots = 0
                                for (s in 1..slotCount) {
                                    delay(26L)
                                    revealedSlots = s
                                }
                            }
                        }

                        val rows = (0 until slotCount).chunked(3)
                        rows.forEach { rowIndices ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                rowIndices.forEach { idx ->
                                    val showPlain = detailState.tier2Revealed && idx < words.size && idx < revealedSlots
                                    val word = if (showPlain) words[idx] else "••••••"
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF282C33))
                                            .padding(horizontal = 8.dp, vertical = 7.dp)
                                    ) {
                                        AnimatedContent(
                                            targetState = word,
                                            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(90)) },
                                            label = "seedSlot$idx"
                                        ) { displayWord ->
                                            Text(
                                                text = "${idx + 1}. $displayWord",
                                                color = if (showPlain) Color(0xFFF8F6F1) else Color(0xFF8C8F98),
                                                style = MonoTabularStyle,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            StillPrimaryButton(
                                text = if (detailState.tier2Revealed) "Hide (${detailState.tier2CountdownSeconds}s)" else "Reveal Seed",
                                glyph = StillGlyph.HOLD_EYE,
                                accentFill = true,
                                onClick = { onRevealTier2(activity) },
                                modifier = Modifier.weight(1f)
                            )
                            if (detailState.tier2Revealed && wordsRaw.isNotBlank()) {
                                StillSecondaryButton(
                                    text = "Copy",
                                    glyph = StillGlyph.COPY,
                                    onClick = { onCopyField("Seed Phrase", wordsRaw) }
                                )
                            }
                        }
                    }
                }
            }

            // Tier 0/1 Fields Ledger
            val tier01Fields = tpl?.fields?.filter { it.tier != SensitivityTier.TIER_2_CRITICAL }.orEmpty()
            val nonEmptyTier01 = item.tier0And1Values.entries.filter { it.value.isNotBlank() }
            if (nonEmptyTier01.isNotEmpty()) {
                StillSurfaceCard(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("SEALED DETAILS", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                        nonEmptyTier01.forEachIndexed { idx, (key, value) ->
                            val label = tier01Fields.firstOrNull { it.key == key }?.label ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
                            if (idx > 0) HorizontalDivider(color = colors.border)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(label, color = colors.inkSecondary, fontSize = 11.sp)
                                    Text(value, color = colors.ink, style = MonoTabularStyle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                                StillIcon(
                                    glyph = StillGlyph.COPY,
                                    contentDescription = "Copy $label",
                                    size = 15.dp,
                                    tint = colors.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onCopyField(label, value) }
                                        .padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Tier 2 Critical Fields (for non-seed-phrase items e.g. Offer Letter salary, PIN, Recovery Codes)
            val otherTier2Keys = item.sealedTier2Values.keys.filterNot { it == "seed_phrase" }
            if (otherTier2Keys.isNotEmpty()) {
                StillSurfaceCard(padding = 14.dp, borderColor = colors.accent) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("CRITICAL SECRETS", color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            StillSecondaryButton(
                                text = if (detailState.tier2Revealed) "Hide (${detailState.tier2CountdownSeconds}s)" else "Reveal",
                                glyph = StillGlyph.HOLD_EYE,
                                onClick = { onRevealTier2(activity) }
                            )
                        }
                        otherTier2Keys.forEach { key ->
                            val label = tpl?.fields?.firstOrNull { it.key == key }?.label ?: key
                            val plain = if (detailState.tier2Revealed) detailState.revealedTier2Values[key].orEmpty() else "••••••••••"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, color = colors.inkSecondary, fontSize = 11.sp)
                                    Text(plain, color = colors.ink, style = MonoTabularStyle, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                if (detailState.tier2Revealed && plain.isNotBlank()) {
                                    StillIcon(
                                        glyph = StillGlyph.COPY,
                                        contentDescription = "Copy",
                                        size = 15.dp,
                                        tint = colors.accent,
                                        modifier = Modifier.clickable { onCopyField(label, plain) }.padding(6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Attachments / Folio Page Filmstrip + Launch Lossless Viewer
            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ATTACHMENTS · ${item.attachments.size}", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StillSecondaryButton(
                                text = "Scan",
                                glyph = StillGlyph.SCANNER_FRAME,
                                onClick = { showDocScanner = true }
                            )
                            StillSecondaryButton(
                                text = "Attach",
                                glyph = StillGlyph.PLUS,
                                onClick = { openFileLauncher.launch(arrayOf("*/*")) }
                            )
                        }
                    }

                    if (item.attachments.isNotEmpty()) {
                        // Folio page selector filmstrip when multiple attachments present
                        if (item.attachments.size > 1) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item.attachments.forEachIndexed { idx, att ->
                                    StillExtrudedChip(
                                        label = "Page ${idx + 1}",
                                        selected = idx == detailState.folioSelectedPageIndex,
                                        onClick = { onSelectFolioPage(idx) }
                                    )
                                }
                            }
                        }

                        val focusedAtt = item.attachments.getOrNull(detailState.folioSelectedPageIndex) ?: item.attachments.first()
                        StillPrimaryButton(
                            text = "Open lossless viewer · ${focusedAtt.displayName}",
                            glyph = StillGlyph.DOC_FOLIO,
                            onClick = { onOpenAttachment(focusedAtt) }
                        )

                        item.attachments.forEach { att ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.bgSubtle)
                                    .clickable { onOpenAttachment(att) }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(att.displayName, color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${att.kind.label} · ${formatStorageCompact(att.byteSize)}", color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 10.sp)
                                }
                                StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 14.dp, tint = colors.inkTertiary)
                            }
                        }
                    }
                }
            }

            StillGraduatedFrictionButton(
                idleLabel = "Hold 0.85s to permanently erase",
                completedLabel = "Item erased",
                onConfirmed = onDeleteItem
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * Unified Template Picker (`+` FAB Hub):
 * Dual top hero plates (`Scan Document` + `Import File / Media`), followed by
 * all templates grouped cleanly under the 10 Archival Sections + Custom Template creator.
 */
@Composable
fun TemplatePickerScreen(
    templates: List<ItemTemplate>,
    cardsUnlocked: Boolean,
    onBack: () -> Unit,
    onPickTemplate: (ItemTemplate, String) -> Unit,
    onQuickScanToVault: (ScannedDocumentOutput) -> Unit,
    onQuickImportUriToVault: (Uri, String, String) -> Unit,
    onCreateCustomTemplate: (String, VaultGroupCategory, List<Pair<String, SensitivityTier>>) -> Unit
) {
    val colors = LocalStillColors.current
    val context = LocalContext.current
    var showScanner by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (name, mime) = resolveDisplayNameAndMime(context, uri)
            onQuickImportUriToVault(uri, name, mime)
        }
    }

    if (showScanner) {
        StillScannerOverlay(
            mode = ScannerMode.DOC_SCAN,
            onDocumentCaptured = { output ->
                showScanner = false
                onQuickScanToVault(output)
            },
            onDismiss = { showScanner = false }
        )
        return
    }

    if (showCustomDialog) {
        CustomTemplateModal(
            onDismiss = { showCustomDialog = false },
            onConfirm = { name, cat, fields ->
                showCustomDialog = false
                onCreateCustomTemplate(name, cat, fields)
            }
        )
    }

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
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    StillIcon(glyph = StillGlyph.BACK_ARROW, contentDescription = "Back", size = 18.dp, tint = colors.ink)
                }
                Text(
                    text = "Seal to BXB Vault",
                    color = colors.ink,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            StillSecondaryButton(
                text = "Custom",
                glyph = StillGlyph.PLUS,
                onClick = { showCustomDialog = true }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Dual physical plates: Scan + Import
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                StillPrimaryButton(
                    text = "Scan Doc",
                    glyph = StillGlyph.SCANNER_FRAME,
                    accentFill = true,
                    onClick = { showScanner = true },
                    modifier = Modifier.weight(1f)
                )
                StillSecondaryButton(
                    text = "Import File",
                    glyph = StillGlyph.DOC_FOLIO,
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                )
            }

            VaultSection.entries.forEach { sec ->
                val matching = templates.filter { tpl ->
                    when (sec) {
                        VaultSection.CARDS -> tpl.category == VaultGroupCategory.CARDS
                        VaultSection.IDENTITY -> tpl.category == VaultGroupCategory.IDS && tpl.id != "student_id" && tpl.id != "employee_id" && tpl.id != "access_card"
                        VaultSection.TICKETS -> tpl.category == VaultGroupCategory.TICKETS
                        VaultSection.REPORTS_CERTS -> tpl.id in setOf("medical_report", "insurance_policy", "certificate_record", "legal_property_deed")
                        VaultSection.VEHICLE -> tpl.id == "vehicle_rc_insurance"
                        VaultSection.EDUCATION_WORK -> tpl.id in setOf("student_id", "employee_id", "access_card", "marksheet_transcript", "offer_letter")
                        VaultSection.CRYPTO_KEYS -> tpl.category == VaultGroupCategory.CRYPTO || tpl.id == "recovery_codes"
                        VaultSection.FILES -> tpl.id == "encrypted_file_folder"
                        VaultSection.MEDIA -> tpl.id == "media_vault_folder"
                        VaultSection.SECRET_NOTES -> tpl.category == VaultGroupCategory.BANKING || tpl.id in setOf("secure_note", "wifi_network", "software_licence") || tpl.isCustom
                    }
                }
                if (matching.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(sec.title.uppercase(), color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                            if (sec.requiresCardsPinGate && !cardsUnlocked) {
                                StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = "PIN protected", size = 11.dp, tint = colors.accent)
                            }
                        }
                        matching.forEach { tpl ->
                            StillSurfaceCard(
                                extruded = true,
                                padding = 13.dp,
                                onClick = { onPickTemplate(tpl, tpl.defaultSubsection) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tpl.name,
                                        color = colors.ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 14.dp, tint = colors.inkTertiary)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * Universal Editor for IDs, Tickets, Folios, Vehicle, Education/Work, Crypto Seeds, Files, Media, and Notes.
 */
@Composable
fun UniversalEditorScreen(
    editorState: ItemEditorUiState,
    onTitleChange: (String) -> Unit,
    onIssuerChange: (String) -> Unit,
    onTagsChange: (String) -> Unit,
    onUpdateField: (TemplateFieldSpec, String) -> Unit,
    onPerItemBioChange: (Boolean) -> Unit,
    onStripExifChange: (Boolean) -> Unit,
    onApplyScannedId: (ScannedIdDraft) -> Unit,
    onApplyScannedBarcode: (String) -> Unit,
    onQueueDocumentUri: (Uri, String, String) -> Unit,
    onQueueScannedDoc: (ScannedDocumentOutput) -> Unit,
    onRemovePendingAttachment: (String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalStillColors.current
    val context = LocalContext.current
    val tpl = editorState.selectedTemplate ?: return
    var activeScanner by remember { mutableStateOf<ScannerMode?>(null) }

    val attachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (name, mime) = resolveDisplayNameAndMime(context, uri)
            onQueueDocumentUri(uri, name, mime)
        }
    }

    if (activeScanner != null) {
        StillScannerOverlay(
            mode = activeScanner!!,
            onIdScanned = { draft ->
                activeScanner = null
                onApplyScannedId(draft)
            },
            onBarcodeScanned = { payload ->
                activeScanner = null
                onApplyScannedBarcode(payload)
            },
            onDocumentCaptured = { output ->
                activeScanner = null
                onQueueScannedDoc(output)
            },
            onDismiss = { activeScanner = null }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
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
                    text = if (editorState.editingItemId == null) "New ${tpl.name}" else "Edit ${tpl.name}",
                    color = colors.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StillSecondaryButton(
                text = if (editorState.isSaving) "Saving..." else "Save",
                enabled = !editorState.isSaving,
                onClick = onSave
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Contextual Scanner Strip
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (tpl.category == VaultGroupCategory.IDS) {
                    StillSecondaryButton(
                        text = "Scan OCR",
                        glyph = StillGlyph.SCANNER_FRAME,
                        onClick = { activeScanner = ScannerMode.ID_OCR },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (tpl.supportsBarcode) {
                    StillSecondaryButton(
                        text = "Scan QR",
                        glyph = StillGlyph.QR_CODE,
                        onClick = { activeScanner = ScannerMode.QR_OR_BARCODE },
                        modifier = Modifier.weight(1f)
                    )
                }
                StillSecondaryButton(
                    text = "Scan Doc",
                    glyph = StillGlyph.DOC_FOLIO,
                    onClick = { activeScanner = ScannerMode.DOC_SCAN },
                    modifier = Modifier.weight(1f)
                )
            }

            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editorState.title,
                        onValueChange = onTitleChange,
                        label = { Text("Title / Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editorState.issuer,
                        onValueChange = onIssuerChange,
                        label = { Text("Issuer / Authority / Hospital / University") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    tpl.fields.forEach { spec ->
                        val valStr = editorState.fieldValues[spec.key].orEmpty()
                        val warning = editorState.fieldWarnings[spec.key]
                        if (spec.type == FieldType.SECRET) {
                            com.bxb.blackbox.ui.still.StillSecretOutlinedField(
                                value = valStr,
                                onValueChange = { onUpdateField(spec, it) },
                                label = spec.label,
                                placeholder = spec.hint.takeIf { it.isNotBlank() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = valStr,
                                onValueChange = { onUpdateField(spec, it) },
                                label = { Text(spec.label) },
                                placeholder = if (spec.hint.isNotBlank()) { { Text(spec.hint) } } else null,
                                singleLine = spec.type != FieldType.MULTILINE && spec.type != FieldType.SEED_PHRASE,
                                minLines = if (spec.type == FieldType.MULTILINE || spec.type == FieldType.SEED_PHRASE) 3 else 1,
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    keyboardType = if (spec.type == FieldType.NUMBER || spec.type == FieldType.PHONE) KeyboardType.Number else KeyboardType.Text
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (warning != null) {
                            Text(warning, color = colors.crimson, fontSize = 11.sp)
                        }
                    }

                    OutlinedTextField(
                        value = editorState.tagsText,
                        onValueChange = onTagsChange,
                        label = { Text("Tags (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Attachments & Lossless preservation options
            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("FILES & SCANS (${editorState.existingAttachments.size + editorState.pendingAttachments.size})", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
                        StillSecondaryButton(
                            text = "Attach File",
                            glyph = StillGlyph.PLUS,
                            onClick = { attachLauncher.launch(arrayOf("*/*")) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strip EXIF Location on Photos", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text("Off by default to keep exact lossless bytes", color = colors.inkSecondary, fontSize = 11.sp)
                        }
                        StillDetentToggle(checked = editorState.stripExifOnNewPhotos, onCheckedChange = onStripExifChange)
                    }

                    editorState.pendingAttachments.forEach { draft ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.bgSubtle)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(draft.displayName, color = colors.ink, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "Remove",
                                color = colors.crimson,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { onRemovePendingAttachment(draft.id) }
                            )
                        }
                    }
                }
            }

            StillSurfaceCard(padding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Per-Item Biometric Lock", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Require extra fingerprint confirm on open", color = colors.inkSecondary, fontSize = 11.sp)
                    }
                    StillDetentToggle(checked = editorState.perItemBiometricRequired, onCheckedChange = onPerItemBioChange)
                }
            }

            if (editorState.errorMessage != null) {
                Text(editorState.errorMessage, color = colors.crimson, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            StillPrimaryButton(
                text = if (editorState.isSaving) "Sealing..." else "Seal Locally",
                glyph = StillGlyph.LOCK_DETENT,
                accentFill = true,
                enabled = !editorState.isSaving,
                onClick = onSave
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CustomTemplateModal(
    onDismiss: () -> Unit,
    onConfirm: (String, VaultGroupCategory, List<Pair<String, SensitivityTier>>) -> Unit
) {
    val colors = LocalStillColors.current
    var tplName by remember { mutableStateOf("") }
    var primaryField by remember { mutableStateOf("") }
    var secretField by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("New Custom Template", color = colors.ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = tplName, onValueChange = { tplName = it }, label = { Text("Template Name") }, singleLine = true)
                OutlinedTextField(value = primaryField, onValueChange = { primaryField = it }, label = { Text("Primary Field Label") }, singleLine = true)
                OutlinedTextField(value = secretField, onValueChange = { secretField = it }, label = { Text("Optional Secret Field") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                enabled = tplName.isNotBlank() && primaryField.isNotBlank(),
                onClick = {
                    val fields = buildList {
                        add(primaryField to SensitivityTier.TIER_1_PRIVATE)
                        if (secretField.isNotBlank()) add(secretField to SensitivityTier.TIER_2_CRITICAL)
                    }
                    onConfirm(tplName, VaultGroupCategory.NOTES_MEDIA, fields)
                }
            ) {
                Text("Create", color = colors.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.inkSecondary) }
        }
    )
}

fun resolveDisplayNameAndMime(context: Context, uri: Uri): Pair<String, String> {
    val cr = context.contentResolver
    val mime = cr.getType(uri) ?: "application/octet-stream"
    var name = "imported_file"
    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) name = cursor.getString(idx) ?: name
        }
    }
    return name to mime
}
