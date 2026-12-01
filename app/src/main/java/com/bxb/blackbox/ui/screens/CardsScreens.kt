package com.bxb.blackbox.ui.screens

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import com.bxb.blackbox.ui.still.StillMotion
import com.bxb.blackbox.ui.still.StillPhysicalCard
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillSecureKeypad
import com.bxb.blackbox.ui.still.StillStaggeredEntrance
import com.bxb.blackbox.ui.still.StillSurfaceCard
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.bxb.blackbox.ui.viewmodel.ItemDetailUiState
import com.bxb.blackbox.ui.viewmodel.ItemEditorUiState
import com.bxb.blackbox.ui.viewmodel.SessionUiState
import com.bxb.core.cards.CardNetwork
import com.bxb.core.cards.CardNumberUtils
import com.bxb.core.cards.CardValidationStatus
import com.bxb.core.cards.EmvCardReadResult
import com.bxb.core.cards.OfflineBinDetector
import com.bxb.core.cards.ScannedCardDraft
import com.bxb.core.vault.ItemTemplate
import com.bxb.core.vault.TemplateFieldSpec
import com.bxb.core.vault.VaultAttachment
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultRepository
import com.bxb.core.vault.VaultSection
import com.bxb.feature.scan.ScannerMode
import com.bxb.feature.scan.StillScannerOverlay

/**
 * Cards Section Stack view (`cards_stack`):
 * - Subsection filter tabs (All, Credit, Debit, Prepaid, Gift)
 * - Immediate "ROOM LOCK" pill wiping K_cards from RAM
 * - CRED-grade stacked card deck + Quick Pay button on top card + card order list
 */
@Composable
fun CardsSectionScreen(
    cards: List<VaultItemSummary>,
    selectedSubsection: String,
    onSelectSubsection: (String) -> Unit,
    onBackHome: () -> Unit,
    onLockCardsRoom: () -> Unit,
    onAddCard: (String) -> Unit,
    onOpenCardDetail: (Long) -> Unit,
    onMoveCardOrder: (Long, Int) -> Unit
) {
    val colors = LocalStillColors.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    var activeStackIndex by remember(cards.size) { mutableIntStateOf(0) }
    var spreadFanMode by remember { mutableStateOf(false) }
    val dragOffsetPx = remember { Animatable(0f) }

    val filtered = remember(cards, selectedSubsection) {
        cards.filter { VaultSection.matchesSubsection(it, selectedSubsection) }
    }
    if (activeStackIndex >= filtered.size && filtered.isNotEmpty()) {
        activeStackIndex = 0
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal Luxury Top Bar with overflow protection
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
                    Text("Cards", color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filtered.size > 1) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (spreadFanMode) colors.ink else colors.surface)
                                .border(1.dp, if (spreadFanMode) colors.ink else colors.border, RoundedCornerShape(8.dp))
                                .clickable { spreadFanMode = !spreadFanMode }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (spreadFanMode) "STACK" else "SPREAD",
                                color = if (spreadFanMode) Color.White else colors.ink,
                                style = MonoTabularStyle,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accentSoft)
                            .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onLockCardsRoom)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = "Lock Cards", size = 12.dp, filled = true, tint = colors.accent)
                        Text("LOCK", color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.ink)
                            .clickable { onAddCard(selectedSubsection) },
                        contentAlignment = Alignment.Center
                    ) {
                        StillIcon(glyph = StillGlyph.PLUS, contentDescription = "Add card", size = 16.dp, tint = Color.White)
                    }
                }
            }

            // Subsection tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VaultSection.CARDS.subsections.forEach { sub ->
                    StillExtrudedChip(
                        label = sub,
                        selected = sub.equals(selectedSubsection, ignoreCase = true),
                        onClick = { onSelectSubsection(sub) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptySectionState(
                    title = "No ${selectedSubsection.lowercase()} cards sealed",
                    actionLabel = "Add card",
                    onAction = { onAddCard(selectedSubsection) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                val activeCard = filtered[activeStackIndex]
                val cycleStack: (Int) -> Unit = { delta ->
                    if (filtered.size > 1) {
                        activeStackIndex = (activeStackIndex + delta + filtered.size) % filtered.size
                    } else {
                        onOpenCardDetail(activeCard.id)
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        // CRED-Style 3D Stacked-to-Spread Card Deck with swipe momentum & fan springs
                        val visibleCount = minOf(4, filtered.size)
                        val fanTopPadding by animateDpAsState(
                            targetValue = if (spreadFanMode) 8.dp else ((visibleCount - 1).coerceAtLeast(0) * 18).dp,
                            animationSpec = StillMotion.cardFanSpring(),
                            label = "deckTopPad"
                        )
                        val deckTotalHeight by animateDpAsState(
                            targetValue = if (spreadFanMode && visibleCount > 1) {
                                (212 + (visibleCount - 1) * 58).dp
                            } else {
                                212.dp
                            },
                            animationSpec = StillMotion.cardFanSpring(),
                            label = "deckHeight"
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = fanTopPadding)
                                .height(deckTotalHeight)
                                .pointerInput(filtered.size, spreadFanMode) {
                                    if (filtered.size <= 1 || spreadFanMode) return@pointerInput
                                    detectVerticalDragGestures(
                                        onDragEnd = {
                                            val curDrag = dragOffsetPx.value
                                            scope.launch {
                                                if (abs(curDrag) > 56f * density) {
                                                    cycleStack(if (curDrag > 0f) 1 else -1)
                                                }
                                                dragOffsetPx.animateTo(0f, StillMotion.cardFanSpring())
                                            }
                                        },
                                        onDragCancel = {
                                            scope.launch { dragOffsetPx.animateTo(0f, StillMotion.cardFanSpring()) }
                                        }
                                    ) { _, dragAmount ->
                                        scope.launch {
                                            val clamped = (dragOffsetPx.value + dragAmount).coerceIn(-130f * density, 130f * density)
                                            dragOffsetPx.snapTo(clamped)
                                        }
                                    }
                                }
                        ) {
                            for (layer in (visibleCount - 1) downTo 0) {
                                val cardIdx = (activeStackIndex + layer) % filtered.size
                                val card = filtered[cardIdx]

                                val targetY = if (spreadFanMode) (layer * 56f) else -(layer * 18f)
                                val targetScale = if (spreadFanMode) 1f - (layer * 0.02f) else 1f - (layer * 0.045f)
                                val targetRotX = if (spreadFanMode) -2f else (-layer * 3.5f)
                                val targetRotZ = if (spreadFanMode && layer > 0) (if (layer % 2 == 0) 1.4f else -1.4f) else 0f

                                val animY by animateFloatAsState(targetY, StillMotion.cardFanSpring(), label = "fanY$layer")
                                val animScale by animateFloatAsState(targetScale, StillMotion.cardFanSpring(), label = "fanScale$layer")
                                val animRotX by animateFloatAsState(targetRotX, StillMotion.cardFanSpring(), label = "fanRotX$layer")
                                val animRotZ by animateFloatAsState(targetRotZ, StillMotion.cardFanSpring(), label = "fanRotZ$layer")

                                val activeDragY = if (layer == 0 && !spreadFanMode) dragOffsetPx.value else 0f
                                val activeDragTiltX = if (layer == 0 && !spreadFanMode) (dragOffsetPx.value / (12f * density)).coerceIn(-12f, 12f) else 0f

                                StillPhysicalCard(
                                    bankName = card.issuer.ifBlank { card.title },
                                    network = guessNetwork(card),
                                    categoryLabel = VaultSection.resolveSubsection(card),
                                    cardNumber = card.maskedSubtitle,
                                    holderName = card.title,
                                    expiryMmYy = card.expiryMonthYear ?: "••/••",
                                    cvv = "•••",
                                    isFlippedToBack = false,
                                    colorToken = card.colorToken,
                                    elevatedShadow = layer == 0 || spreadFanMode,
                                    onFlipOrTap = {
                                        if (layer == 0 || spreadFanMode) {
                                            onOpenCardDetail(card.id)
                                        } else {
                                            activeStackIndex = cardIdx
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .offset { IntOffset(0, (animY * density + activeDragY).roundToInt()) }
                                        .graphicsLayer {
                                            scaleX = animScale
                                            scaleY = animScale
                                            rotationX = animRotX + activeDragTiltX
                                            rotationZ = animRotZ
                                            cameraDistance = 16f * density
                                        }
                                )
                            }
                        }
                    }

                    item {
                        // Two-row Quick Bar so titles NEVER squeeze vertically next to dual buttons
                        StillSurfaceCard(padding = 14.dp, extruded = true) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = activeCard.title,
                                            color = colors.ink,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val cycleText = if (activeCard.billingCycleDay != null) {
                                            "Statement day ${activeCard.billingCycleDay} · ${activeCard.maskedSubtitle}"
                                        } else {
                                            activeCard.maskedSubtitle
                                        }
                                        Text(
                                            text = cycleText,
                                            color = colors.inkSecondary,
                                            style = MonoTabularStyle,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (filtered.size > 1) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "${activeStackIndex + 1} / ${filtered.size}",
                                            color = colors.inkTertiary,
                                            style = MonoTabularStyle,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    if (filtered.size > 1) {
                                        StillSecondaryButton(
                                            text = "Next card",
                                            onClick = { cycleStack(1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    StillPrimaryButton(
                                        text = "Quick pay",
                                        glyph = StillGlyph.PAY_TAP,
                                        accentFill = true,
                                        onClick = { onOpenCardDetail(activeCard.id) },
                                        modifier = Modifier.weight(1.2f)
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "SEALED CARDS · ${filtered.size}",
                            color = colors.inkTertiary,
                            style = MonoTabularStyle,
                            fontSize = 10.sp,
                            letterSpacing = 0.7.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    itemsIndexed(filtered, key = { _, item -> item.id }) { idx, item ->
                        StillStaggeredEntrance(index = idx) {
                            StillSurfaceCard(
                                padding = 14.dp,
                                extruded = idx == activeStackIndex,
                                borderColor = if (idx == activeStackIndex) colors.accent else colors.border,
                                onClick = { onOpenCardDetail(item.id) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 40.dp, height = 26.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(OfflineBinDetector.hexForColorToken(item.colorToken, item.issuer)))
                                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(5.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 10.dp, height = 7.dp)
                                                    .clip(RoundedCornerShape(1.dp))
                                                    .background(Color(0xFFD5B77A))
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = item.issuer.ifBlank { item.title },
                                                color = colors.ink,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${VaultSection.resolveSubsection(item)} · ${item.maskedSubtitle}",
                                                color = colors.inkSecondary,
                                                style = MonoTabularStyle,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (filtered.size > 1 && idx > 0) {
                                            Text(
                                                text = "↑",
                                                color = colors.inkSecondary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clickable { onMoveCardOrder(item.id, -1) }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 14.dp, tint = colors.inkTertiary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(colors.bg.copy(alpha = 0.94f))
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            StillPrimaryButton(
                text = "Add credit or debit card",
                glyph = StillGlyph.PLUS,
                onClick = { onAddCard(selectedSubsection) }
            )
        }
    }
}

private fun guessNetwork(card: VaultItemSummary): CardNetwork {
    val combined = "${card.title} ${card.issuer} ${card.tags.joinToString(" ")}".uppercase()
    return when {
        "AMEX" in combined || "AMERICAN EXPRESS" in combined -> CardNetwork.AMEX
        "RUPAY" in combined -> CardNetwork.RUPAY
        "MASTERCARD" in combined -> CardNetwork.MASTERCARD
        "DINERS" in combined -> CardNetwork.DINERS
        else -> CardNetwork.VISA
    }
}

/**
 * 3-State Add / Edit Card Screen (`add_card_state_1`, `state_2`, `state_3`):
 * - Real-time physical card preview tinting dynamically on digit 6 via OfflineBinDetector
 * - Strict 3-state Luhn/length validation (INVALID_NUMBER blocks Save)
 * - Unseen BIN prompts inline bank selection & encrypted local override
 * - NFC EMV tap + CameraX OCR card scan + Flip toggle + Optional custom keypad
 */
@Composable
fun AddCardScreen(
    editorState: ItemEditorUiState,
    onSelectTemplate: (ItemTemplate) -> Unit,
    onTitleChange: (String) -> Unit,
    onIssuerChange: (String) -> Unit,
    onSelectBankDirectory: (String) -> Unit,
    onSelectToneHex: (Long) -> Unit,
    onUpdateField: (TemplateFieldSpec, String) -> Unit,
    onKeypadDigit: (Char) -> Unit,
    onKeypadBackspace: () -> Unit,
    onKeypadClear: () -> Unit,
    onFlipCard: (Boolean) -> Unit,
    onTagsChange: (String) -> Unit,
    onBillingDayChange: (String) -> Unit,
    onHelplineChange: (String) -> Unit,
    onPerItemBioChange: (Boolean) -> Unit,
    onApplyScannedCard: (ScannedCardDraft) -> Unit,
    onSetNfcListening: (Boolean) -> Unit,
    onStartNfcListen: (Activity, (EmvCardReadResult) -> Unit) -> Unit,
    onStopNfcListen: (Activity) -> Unit,
    onApplyEmvNfcRead: (EmvCardReadResult) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current
    val tpl = editorState.selectedTemplate ?: return
    val fieldsByKey = remember(tpl) { tpl.fields.associateBy { it.key } }
    var showCardScanner by remember { mutableStateOf(false) }
    var showBankPicker by remember { mutableStateOf(false) }
    var showNumPadDrawer by remember { mutableStateOf(false) }

    val numberSpec = fieldsByKey["number"]
    val holderSpec = fieldsByKey["holder"]
    val expirySpec = fieldsByKey["expiry"]
    val cvvSpec = fieldsByKey["cvv"]
    val pinSpec = fieldsByKey["pin"]

    val cardNum = editorState.fieldValues["number"].orEmpty()
    val holder = editorState.fieldValues["holder"].orEmpty()
    val expiry = editorState.fieldValues["expiry"].orEmpty()
    val cvv = editorState.fieldValues["cvv"].orEmpty()
    val atmPin = editorState.fieldValues["pin"].orEmpty()

    val saveAllowed = !editorState.isSaving &&
        cardNum.filter { it.isDigit() }.length >= 12 &&
        editorState.cardValidationStatus != CardValidationStatus.INVALID_NUMBER

    DisposableEffect(editorState.nfcListening, activity) {
        if (editorState.nfcListening && activity != null) {
            onStartNfcListen(activity) { result ->
                onApplyEmvNfcRead(result)
                onSetNfcListening(false)
                onStopNfcListen(activity)
            }
        }
        onDispose {
            if (activity != null) onStopNfcListen(activity)
        }
    }

    if (showCardScanner) {
        StillScannerOverlay(
            mode = ScannerMode.CARD_OCR,
            onCardScanned = { draft ->
                showCardScanner = false
                onApplyScannedCard(draft)
            },
            onDismiss = { showCardScanner = false }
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
                    text = if (editorState.editingItemId == null) "Add card" else "Edit card",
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
                text = if (editorState.isSaving) "Saving..." else "Save",
                enabled = saveAllowed,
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
            // Card type switcher when creating
            if (editorState.editingItemId == null) {
                val cardTemplates = editorState.availableTemplates.filter {
                    it.id in setOf("credit_card", "debit_card", "prepaid_forex_card", "gift_card")
                }
                if (cardTemplates.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        cardTemplates.forEach { cardTpl ->
                            val chipLabel = when (cardTpl.id) {
                                "credit_card" -> "Credit"
                                "debit_card" -> "Debit"
                                "prepaid_forex_card" -> "Prepaid"
                                else -> "Gift"
                            }
                            StillExtrudedChip(
                                label = chipLabel,
                                selected = cardTpl.id == tpl.id,
                                onClick = { onSelectTemplate(cardTpl) }
                            )
                        }
                    }
                }
            }

            // Live CRED-grade physical card preview
            StillPhysicalCard(
                bankName = editorState.issuer.ifBlank { editorState.detectedBinBank ?: "Issuer Bank" },
                network = editorState.detectedNetwork,
                categoryLabel = tpl.name.replace(" Card", ""),
                cardNumber = cardNum,
                holderName = holder,
                expiryMmYy = expiry,
                cvv = cvv,
                isFlippedToBack = editorState.isCardFlippedToBack,
                cardFaceHexOverride = editorState.cardFaceHex,
                revealActiveDigits = true,
                onFlipOrTap = { onFlipCard(!editorState.isCardFlippedToBack) }
            )

            // Quick Capture Strip: NFC tap + Camera OCR + Flip
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StillSecondaryButton(
                    text = if (editorState.nfcListening) "Hold NFC..." else "Tap NFC",
                    glyph = StillGlyph.NFC_WAVE,
                    enabled = activity != null,
                    onClick = { onSetNfcListening(!editorState.nfcListening) },
                    modifier = Modifier.weight(1f)
                )
                StillSecondaryButton(
                    text = "Scan OCR",
                    glyph = StillGlyph.SCANNER_FRAME,
                    onClick = { showCardScanner = true },
                    modifier = Modifier.weight(1f)
                )
                StillSecondaryButton(
                    text = "Flip",
                    glyph = StillGlyph.FLIP,
                    onClick = { onFlipCard(!editorState.isCardFlippedToBack) },
                    modifier = Modifier.weight(0.72f)
                )
            }

            // Card finish jewel-tone selector
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("CARD FINISH", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
                OfflineBinDetector.jewelTonePalette.forEach { (_, hex) ->
                    val selected = editorState.cardFaceHex == hex
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(if (selected) 2.5.dp else 1.dp, if (selected) colors.accent else colors.borderStrong, CircleShape)
                            .clickable { onSelectToneHex(hex) }
                    )
                }
            }

            // Card Number + Live 3-State BIN Feedback
            val numBorder = when (editorState.cardValidationStatus) {
                CardValidationStatus.INVALID_NUMBER -> colors.crimson
                CardValidationStatus.VALID_KNOWN_BANK -> colors.sage
                CardValidationStatus.VALID_UNKNOWN_BANK -> colors.accent
                CardValidationStatus.INCOMPLETE -> colors.border
            }
            StillSurfaceCard(padding = 14.dp, borderColor = numBorder) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("CARD NUMBER", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
                        Text(
                            text = if (showNumPadDrawer) "Use Keyboard" else "BxB Keypad",
                            color = colors.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { showNumPadDrawer = !showNumPadDrawer }
                        )
                    }

                    if (numberSpec != null) {
                        OutlinedTextField(
                            value = CardNumberUtils.formatCardNumber(cardNum, editorState.detectedNetwork),
                            onValueChange = { onUpdateField(numberSpec, it) },
                            placeholder = { Text("4111 1111 1111 1111", style = MonoTabularStyle) },
                            singleLine = true,
                            textStyle = MonoTabularStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 3-state offline BIN analysis banner
                    when (editorState.cardValidationStatus) {
                        CardValidationStatus.INVALID_NUMBER -> {
                            Text(
                                text = "Invalid card number or Luhn checksum. Save disabled until valid.",
                                color = colors.crimson,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        CardValidationStatus.VALID_KNOWN_BANK -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.sageSoft)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${editorState.detectedBinBank ?: editorState.issuer} · ${editorState.detectedNetwork.displayName}",
                                    color = colors.sage,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (editorState.isBinLocalOverride) "LOCAL OVERRIDE" else "BIN OFFLINE",
                                    color = colors.sage,
                                    style = MonoTabularStyle,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        CardValidationStatus.VALID_UNKNOWN_BANK -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.accentSoft)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Valid ${editorState.detectedNetwork.displayName} · Select issuing bank",
                                        color = colors.accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (showBankPicker) "Hide" else "Pick bank",
                                        color = colors.ink,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { showBankPicker = !showBankPicker }
                                    )
                                }
                                if (showBankPicker || editorState.issuer.isBlank()) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            "SBI", "HDFC Bank", "ICICI Bank", "Axis Bank",
                                            "Kotak Mahindra", "IndusInd Bank", "Federal Bank",
                                            "IDFC First Bank", "HSBC", "Standard Chartered",
                                            "OneCard", "Chase", "Amex"
                                        ).forEach { bank ->
                                            StillExtrudedChip(
                                                label = bank,
                                                selected = editorState.issuer.equals(bank, ignoreCase = true),
                                                onClick = {
                                                    onSelectBankDirectory(bank)
                                                    showBankPicker = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        CardValidationStatus.INCOMPLETE -> {
                            Text(
                                text = "Bank name & jewel-tone finish detect offline on digit 6.",
                                color = colors.inkSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    AnimatedVisibility(visible = showNumPadDrawer) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spacer(Modifier.height(4.dp))
                            StillSecureKeypad(
                                onDigit = onKeypadDigit,
                                onBackspace = onKeypadBackspace,
                                onClearAll = onKeypadClear
                            )
                        }
                    }
                }
            }

            // Expiry + CVV + Cardholder
            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (expirySpec != null) {
                            OutlinedTextField(
                                value = expiry,
                                onValueChange = { onUpdateField(expirySpec, it) },
                                label = { Text("Expiry (MM/YY)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (cvvSpec != null) {
                            OutlinedTextField(
                                value = cvv,
                                onValueChange = {
                                    onFlipCard(true)
                                    onUpdateField(cvvSpec, it)
                                },
                                label = { Text("CVV") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (holderSpec != null) {
                        OutlinedTextField(
                            value = holder,
                            onValueChange = { onUpdateField(holderSpec, it) },
                            label = { Text("Cardholder Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = editorState.issuer,
                        onValueChange = onIssuerChange,
                        label = { Text("Issuing Bank Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editorState.title,
                        onValueChange = onTitleChange,
                        label = { Text("Card Label (e.g. HDFC Regalia)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Optional ATM PIN, Billing Cycle, Helpline & Extra Security
            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (pinSpec != null) {
                        OutlinedTextField(
                            value = atmPin,
                            onValueChange = { onUpdateField(pinSpec, it) },
                            label = { Text("ATM PIN (optional · encrypted)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = editorState.billingCycleDayText,
                            onValueChange = onBillingDayChange,
                            label = { Text("Billing Day (1-31)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = editorState.helplineNumber,
                            onValueChange = onHelplineChange,
                            label = { Text("Bank Helpline") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.weight(1.3f)
                        )
                    }
                    OutlinedTextField(
                        value = editorState.tagsText,
                        onValueChange = onTagsChange,
                        label = { Text("Rewards / Tags (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Per-card Biometric Gate", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Extra fingerprint prompt on open", color = colors.inkSecondary, fontSize = 11.sp)
                        }
                        StillDetentToggle(
                            checked = editorState.perItemBiometricRequired,
                            onCheckedChange = onPerItemBioChange
                        )
                    }
                }
            }

            if (editorState.errorMessage != null) {
                Text(editorState.errorMessage, color = colors.crimson, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            StillPrimaryButton(
                text = if (editorState.isSaving) "Sealing Card..." else "Seal Card Locally",
                glyph = StillGlyph.LOCK_DETENT,
                accentFill = true,
                enabled = saveAllowed,
                onClick = onSave
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Physical CRED-grade Card Detail Screen (`card_detail_view`):
 * - 3D flippable card face + hold-to-peek
 * - Dedicated Quick Pay reveal inside Detail (Number, Expiry, CVV copy + 15s burn bar)
 * - Vault Ledger Details (offline BIN indicator, helpline, billing cycle, attachments, delete friction)
 */
@Composable
fun CardDetailScreen(
    detailState: ItemDetailUiState,
    sessionState: SessionUiState,
    vaultRepository: VaultRepository,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onLockCardsRoom: () -> Unit,
    onFlip: () -> Unit,
    onRevealTier2: (FragmentActivity) -> Unit,
    onUnlockPerItem: (FragmentActivity) -> Unit,
    onCopyField: (String, String) -> Unit,
    onClearClipboardNow: () -> Unit,
    onOpenAttachment: (VaultAttachment) -> Unit,
    onCloseAttachment: () -> Unit,
    onExportAttachmentToUri: (VaultAttachment, Uri) -> Unit,
    onDeleteAttachment: (VaultAttachment) -> Unit,
    onDeleteItem: () -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as FragmentActivity
    val item = detailState.item
    var pendingExportAtt by remember { mutableStateOf<VaultAttachment?>(null) }
    val createExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val att = pendingExportAtt
        pendingExportAtt = null
        if (uri != null && att != null) {
            onExportAttachmentToUri(att, uri)
        }
    }

    if (item == null) {
        Box(modifier = Modifier.fillMaxSize().background(colors.bg), contentAlignment = Alignment.Center) {
            Text("Loading card...", color = colors.inkSecondary, fontSize = 13.sp)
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
                    StillIcon(glyph = StillGlyph.BIOMETRIC, contentDescription = null, size = 32.dp, tint = colors.accent)
                }
                Text(item.title, color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Confirm fingerprint to reveal card details.", color = colors.inkSecondary, fontSize = 13.sp)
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
                pendingExportAtt = att
                createExportLauncher.launch(att.displayName)
            },
            onDelete = onDeleteAttachment,
            onClose = onCloseAttachment
        )
        return
    }

    val pan = item.tier0And1Values["number"].orEmpty()
    val holder = item.tier0And1Values["holder"].orEmpty()
    val expiry = item.tier0And1Values["expiry"] ?: item.expiryMonthYear.orEmpty()
    val cvv = detailState.revealedTier2Values["cvv"].orEmpty()
    val atmPin = detailState.revealedTier2Values["pin"].orEmpty()
    val binPrefix = CardNumberUtils.digitsOnly(pan).take(8)
    val network = CardNumberUtils.detectNetwork(pan)
    var quickPayExpanded by remember { mutableStateOf(false) }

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
                    Text(item.issuer.ifBlank { network.displayName }, color = colors.inkSecondary, fontSize = 11.sp)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StillSecondaryButton(text = "Edit", onClick = { onEdit(item.id) })
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accentSoft)
                        .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onLockCardsRoom),
                    contentAlignment = Alignment.Center
                ) {
                    StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = "Lock Cards", size = 16.dp, filled = true, tint = colors.accent)
                }
            }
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

            StillPhysicalCard(
                bankName = item.issuer.ifBlank { item.title },
                network = network,
                categoryLabel = VaultSection.resolveSubsection(
                    com.bxb.core.vault.VaultItemSummary(
                        id = item.id,
                        templateId = item.templateId,
                        templateName = detailState.template?.name ?: "",
                        category = item.category,
                        subsection = item.subsection,
                        title = item.title,
                        issuer = item.issuer,
                        maskedSubtitle = item.maskedSubtitle,
                        tags = item.tags,
                        expiryMonthYear = item.expiryMonthYear,
                        billingCycleDay = item.billingCycleDay,
                        favorite = item.favorite,
                        perItemBiometricRequired = item.perItemBiometricRequired,
                        colorToken = item.colorToken,
                        sortOrder = item.sortOrder,
                        lastUsedAt = item.lastUsedAt
                    )
                ),
                cardNumber = pan,
                holderName = holder,
                expiryMmYy = expiry,
                cvv = cvv,
                isFlippedToBack = detailState.isFlippedToBack,
                colorToken = item.colorToken,
                revealActiveDigits = detailState.tier2Revealed,
                allowHoldToPeek = true,
                onFlipOrTap = onFlip
            )

            // Action Strip: Quick Pay + Reveal/Hide + Flip
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StillPrimaryButton(
                    text = "Quick pay",
                    glyph = StillGlyph.PAY_TAP,
                    accentFill = true,
                    onClick = {
                        quickPayExpanded = true
                        if (!detailState.tier2Revealed) onRevealTier2(activity)
                    },
                    modifier = Modifier.weight(1.25f)
                )
                StillSecondaryButton(
                    text = if (detailState.tier2Revealed) "Hide ${detailState.tier2CountdownSeconds}s" else "Reveal",
                    glyph = StillGlyph.HOLD_EYE,
                    onClick = { onRevealTier2(activity) },
                    modifier = Modifier.weight(1f)
                )
                StillSecondaryButton(
                    text = "Flip",
                    glyph = StillGlyph.FLIP,
                    onClick = onFlip,
                    modifier = Modifier.weight(0.75f)
                )
            }

            // Dedicated In-Detail Quick Pay Drawer (replaces standalone Pay Mode tab)
            AnimatedVisibility(visible = quickPayExpanded || detailState.tier2Revealed) {
                StillSurfaceCard(padding = 14.dp, borderColor = colors.accent, extruded = true) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("QUICK PAY CHECKOUT", color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (detailState.tier2Revealed) "CVV UNLOCKED · ${detailState.tier2CountdownSeconds}s" else "TAP REVEAL FOR CVV",
                                color = colors.inkSecondary,
                                style = MonoTabularStyle,
                                fontSize = 10.sp
                            )
                        }
                        QuickPayCopyRow("Card Number", CardNumberUtils.formatCardNumber(pan, network)) {
                            if (pan.isNotBlank()) onCopyField("Card Number", CardNumberUtils.digitsOnly(pan))
                        }
                        HorizontalDivider(color = colors.border)
                        QuickPayCopyRow("Expiry", expiry.ifBlank { "—" }) {
                            if (expiry.isNotBlank()) onCopyField("Expiry", expiry)
                        }
                        HorizontalDivider(color = colors.border)
                        QuickPayCopyRow("CVV", if (detailState.tier2Revealed && cvv.isNotBlank()) cvv else "•••") {
                            if (detailState.tier2Revealed && cvv.isNotBlank()) {
                                onCopyField("CVV", cvv)
                            } else {
                                onRevealTier2(activity)
                            }
                        }
                        if (detailState.tier2Revealed && atmPin.isNotBlank()) {
                            HorizontalDivider(color = colors.border)
                            QuickPayCopyRow("ATM PIN", atmPin) { onCopyField("ATM PIN", atmPin) }
                        }
                    }
                }
            }

            // Vault Ledger Details
            StillSurfaceCard(padding = 14.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("VAULT LEDGER DETAILS", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                    LedgerRow("BIN", if (binPrefix.length >= 6) "$binPrefix · detected offline" else "—")
                    LedgerRow("Network", network.displayName)
                    if (item.billingCycleDay != null) LedgerRow("Billing Day", "Day ${item.billingCycleDay} monthly")
                    if (item.helplineNumber.isNotBlank()) LedgerRow("Helpline", item.helplineNumber)
                    if (item.tags.isNotEmpty()) LedgerRow("Rewards / Tags", item.tags.joinToString(", "))
                }
            }

            if (item.attachments.isNotEmpty()) {
                StillSurfaceCard(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("ATTACHMENTS · ${item.attachments.size}", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
                        item.attachments.forEach { att ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.bgSubtle)
                                    .clickable { onOpenAttachment(att) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(att.displayName, color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(formatStorageCompact(att.byteSize), color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            StillGraduatedFrictionButton(
                idleLabel = "Hold 0.85s to permanently erase card",
                completedLabel = "Card erased",
                onConfirmed = onDeleteItem
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun QuickPayCopyRow(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    val colors = LocalStillColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = colors.inkSecondary, fontSize = 11.sp)
            Text(value, color = colors.ink, style = MonoTabularStyle, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colors.bgSubtle)
                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                .clickable(onClick = onCopy)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            StillIcon(glyph = StillGlyph.COPY, contentDescription = "Copy $label", size = 13.dp, tint = colors.ink)
            Text("Copy", color = colors.ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LedgerRow(label: String, value: String) {
    val colors = LocalStillColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.inkSecondary, fontSize = 12.sp)
        Text(value, color = colors.ink, style = MonoTabularStyle, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
