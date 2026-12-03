package com.bxb.blackbox.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.fragment.app.FragmentActivity
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricHardwareStatus
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.bxb.blackbox.platform.MdmPolicy
import com.bxb.blackbox.ui.still.BxBMarkBadge
import com.bxb.blackbox.ui.still.LocalOnlyVerificationSheet
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillDetentToggle
import com.bxb.blackbox.ui.still.StillExtrudedChip
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillGraduatedFrictionButton
import com.bxb.blackbox.ui.still.StillIcon
import com.bxb.blackbox.ui.still.StillLocalOnlyPill
import com.bxb.blackbox.ui.still.StillMotion
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillStaggeredEntrance
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.blackbox.ui.viewmodel.HomeUiState
import com.bxb.blackbox.ui.viewmodel.SectionTileSummary
import com.bxb.blackbox.ui.viewmodel.SessionUiState
import com.bxb.core.crypto.AutoLockTimeout
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultSection

/**
 * Primary Archival Paper Home featuring top action bar, transfer reminder banner,
 * Tier-0/OCR instant search, 10-Section Grid with tactile mini stack previews,
 * and floating extruded '+' creator FAB. No promotional surfaces on Home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultHomeScreen(
    homeState: HomeUiState,
    sessionState: SessionUiState,
    mdmPolicy: MdmPolicy,
    brandTitle: String,
    onSearchChange: (String) -> Unit,
    onOpenSection: (VaultSection) -> Unit,
    onOpenItem: (VaultItemSummary) -> Unit,
    onOpenTransfer: () -> Unit,
    onAddItem: () -> Unit,
    onDismissTransferBanner: () -> Unit,
    onLockVault: () -> Unit,
    onLockCardsRoom: () -> Unit,
    onSetAutoLock: (AutoLockTimeout) -> Unit,
    onSetSensorShield: (Boolean) -> Unit,
    onSetReminders: (Boolean) -> Unit,
    onReenableBiometric: (FragmentActivity, CharArray?) -> Unit = { _, _ -> },
    onWipeVaultPermanently: () -> Unit
) {
    val colors = LocalStillColors.current
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    var showAirgapSheet by remember { mutableStateOf(false) }
    var showVaultShieldSheet by remember { mutableStateOf(false) }
    var showStrictReenrollPinDialog by remember { mutableStateOf(false) }
    var strictPinInput by remember { mutableStateOf("") }

    fun openSystemAutofillSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                data = "package:${context.packageName}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    if (showAirgapSheet) {
        LocalOnlyVerificationSheet(onDismiss = { showAirgapSheet = false })
    }

    if (showStrictReenrollPinDialog && activity != null) {
        AlertDialog(
            onDismissRequest = { showStrictReenrollPinDialog = false; strictPinInput = "" },
            containerColor = colors.surface,
            title = { Text("Confirm 6-Digit PIN", color = colors.ink, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = strictPinInput,
                    onValueChange = { s -> strictPinInput = s.filter { it.isDigit() }.take(6) },
                    label = { Text("Current 6-digit Login PIN") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = strictPinInput.length == 6,
                    onClick = {
                        val chars = strictPinInput.toCharArray()
                        strictPinInput = ""
                        showStrictReenrollPinDialog = false
                        onReenableBiometric(activity, chars)
                    }
                ) {
                    Text("Continue", color = colors.accentText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStrictReenrollPinDialog = false; strictPinInput = "" }) {
                    Text("Cancel", color = colors.inkSecondary)
                }
            }
        )
    }

    if (showVaultShieldSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVaultShieldSheet = false },
            containerColor = colors.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Vault Seal Controls", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (sessionState.hasStrongBox) "STRONGBOX HARDWARE KEY" else "TEE HARDWARE KEY",
                            color = colors.sage,
                            style = MonoTabularStyle,
                            fontSize = 10.sp
                        )
                    }
                    StillLocalOnlyPill(
                        riskAlert = sessionState.tamperReport.hasAnyRisk,
                        onClick = {
                            showVaultShieldSheet = false
                            showAirgapSheet = true
                        }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    StillPrimaryButton(
                        text = "Lock Vault Now",
                        glyph = StillGlyph.LOCK_DETENT,
                        onClick = {
                            showVaultShieldSheet = false
                            onLockVault()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (sessionState.isCardsUnlocked) {
                        StillSecondaryButton(
                            text = "Lock Cards",
                            glyph = StillGlyph.CARDS,
                            onClick = {
                                showVaultShieldSheet = false
                                onLockCardsRoom()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                StillSurfaceCard(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("AUTO-LOCK ON BACKGROUND", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AutoLockTimeout.entries.forEach { timeout ->
                                StillExtrudedChip(
                                    label = timeout.label,
                                    selected = sessionState.autoLockTimeout == timeout,
                                    onClick = { onSetAutoLock(timeout) }
                                )
                            }
                        }
                    }
                }

                StillSurfaceCard(padding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Anti-Peek Motion Shield", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Suppresses parallax shimmer", color = colors.inkSecondary, fontSize = 11.sp)
                            }
                            StillDetentToggle(
                                checked = sessionState.sensorShieldEnabled,
                                onCheckedChange = onSetSensorShield
                            )
                        }
                        HorizontalDivider(color = colors.border)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Local Expiry Reminders", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Zero-network local date checks", color = colors.inkSecondary, fontSize = 11.sp)
                            }
                            StillDetentToggle(
                                checked = sessionState.remindersEnabled,
                                onCheckedChange = onSetReminders
                            )
                        }
                    }
                }

                if (mdmPolicy.isManaged) {
                    StillSurfaceCard(backgroundColor = colors.accentSoft, borderColor = colors.accent, padding = 12.dp) {
                        Text(
                            text = "Managed Device Policy active · ${mdmPolicy.forcedAutoLockSeconds ?: "Standard"}s auto-seal",
                            color = colors.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                StillSecondaryButton(
                    text = "System Autofill Service",
                    glyph = StillGlyph.PASSKEY,
                    onClick = {
                        showVaultShieldSheet = false
                        openSystemAutofillSettings()
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (activity != null && sessionState.biometricStatus == BiometricHardwareStatus.Ready &&
                    (sessionState.biometricInvalidated || !sessionState.biometricEnabled)
                ) {
                    StillSecondaryButton(
                        text = if (sessionState.biometricInvalidated) "Re-seal Biometric Key" else "Enable Biometric Unlock",
                        glyph = StillGlyph.BIOMETRIC,
                        onClick = {
                            showVaultShieldSheet = false
                            if (sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                                showStrictReenrollPinDialog = true
                            } else {
                                onReenableBiometric(activity, null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                StillGraduatedFrictionButton(
                    idleLabel = "Hold 0.85s to Permanently Erase Vault",
                    completedLabel = "Vault Erased",
                    onConfirmed = {
                        showVaultShieldSheet = false
                        onWipeVaultPermanently()
                    }
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar matching Minimal Luxury Ivory layout (weight(1f) prevents vertical text squeezing)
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BxBMarkBadge()
                    Text(
                        text = mdmPolicy.brandNameOverride?.takeIf { it.isNotBlank() } ?: brandTitle,
                        color = colors.ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StillLocalOnlyPill(
                        riskAlert = sessionState.tamperReport.hasAnyRisk,
                        compact = true,
                        onClick = { showAirgapSheet = true }
                    )

                    // Extruded Transfer QR top button
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.borderStrong)
                            .padding(bottom = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenTransfer)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            StillIcon(glyph = StillGlyph.TRANSFER_QR, contentDescription = "Transfer", size = 14.dp, tint = colors.ink)
                            Text("Transfer", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }

                    // Vault lock & seal sheet icon button
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .clickable { showVaultShieldSheet = true },
                        contentAlignment = Alignment.Center
                    ) {
                        StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = "Vault Controls", size = 16.dp, tint = colors.ink)
                    }
                }
            }

            // Dismissible 30-day transfer reminder banner
            if (homeState.showTransferBanner) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accentSoft)
                        .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (homeState.daysSinceLastTransfer > 30) {
                            "Transfer vault backup recommended"
                        } else {
                            "Last backed up ${homeState.daysSinceLastTransfer}d ago"
                        },
                        color = colors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Transfer",
                            color = colors.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(onClick = onOpenTransfer)
                        )
                        Text(
                            text = "×",
                            color = colors.inkSecondary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable(onClick = onDismissTransferBanner)
                                .padding(horizontal = 2.dp)
                        )
                    }
                }
            }

            // Tier-0 + OCR search input
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderStrong, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StillIcon(glyph = StillGlyph.SEARCH, contentDescription = null, size = 16.dp, tint = colors.inkTertiary)
                    Box(modifier = Modifier.weight(1f)) {
                        if (homeState.searchQuery.isEmpty()) {
                            Text(
                                text = "Search cards, IDs, tickets, OCR…",
                                color = colors.inkTertiary,
                                fontSize = 13.sp
                            )
                        }
                        val searchState = rememberTextFieldState(initialText = homeState.searchQuery)
                        LaunchedEffect(homeState.searchQuery) {
                            if (searchState.text.toString() != homeState.searchQuery) {
                                searchState.setTextAndPlaceCursorAtEnd(homeState.searchQuery)
                            }
                        }
                        LaunchedEffect(searchState) {
                            snapshotFlow { searchState.text.toString() }.collect { q ->
                                if (q != homeState.searchQuery) onSearchChange(q)
                            }
                        }
                        BasicTextField(
                            state = searchState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = TextStyle(color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (homeState.searchQuery.isNotEmpty()) {
                        Text(
                            text = "Clear",
                            color = colors.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onSearchChange("") }
                        )
                    }
                }
            }

            if (homeState.searchQuery.isNotBlank()) {
                if (homeState.searchResults.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No sealed items matched \"${homeState.searchQuery}\".",
                            color = colors.inkSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(homeState.searchResults, key = { _, item -> item.id }) { idx, item ->
                            val sec = VaultSection.resolveSection(item)
                            StillStaggeredEntrance(index = idx) {
                                StillSurfaceCard(
                                    extruded = true,
                                    padding = 14.dp,
                                    onClick = { onOpenItem(item) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(item.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "${sec.title} · ${item.issuer.ifBlank { item.templateName }}",
                                                color = colors.inkSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        if (sec.requiresCardsPinGate && !sessionState.isCardsUnlocked) {
                                            StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = "Cards PIN protected", size = 14.dp, tint = colors.accent)
                                        } else {
                                            StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 14.dp, tint = colors.inkTertiary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(span = { GridItemSpan(2) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${homeState.totalItemCount} ITEMS · ${formatStorageCompact(homeState.totalStorageBytes)}",
                                color = colors.inkTertiary,
                                style = MonoTabularStyle,
                                fontSize = 10.sp,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                            if (homeState.expiringCount > 0) {
                                Text(
                                    text = "${homeState.expiringCount} EXPIRING",
                                    color = colors.accent,
                                    style = MonoTabularStyle,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    itemsIndexed(homeState.sectionTiles, key = { _, it -> it.section.name }) { idx, tile ->
                        StillStaggeredEntrance(index = idx) {
                            SectionGridTile(
                                tile = tile,
                                onClick = { onOpenSection(tile.section) }
                            )
                        }
                    }
                }
            }
        }

        // Floating extruded '+' creator FAB
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 22.dp)
                .size(59.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .offset(y = 3.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF070809))
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.ink)
                    .border(1.dp, Color(0xFF2B2D33), RoundedCornerShape(16.dp))
                    .clickable(onClick = onAddItem),
                contentAlignment = Alignment.Center
            ) {
                StillIcon(glyph = StillGlyph.PLUS, contentDescription = "Add to Vault", size = 22.dp, tint = Color.White)
            }
        }
    }
}

@Composable
private fun SectionGridTile(
    tile: SectionTileSummary,
    onClick: () -> Unit
) {
    val colors = LocalStillColors.current
    val shape = remember { RoundedCornerShape(16.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val offsetY by animateDpAsState(
        targetValue = if (pressed) 2.dp else 0.dp,
        animationSpec = if (pressed) tween(StillMotion.PRESS_MS, easing = StillMotion.Easing) else StillMotion.tactileSpring(),
        label = "tilePressY"
    )
    val graphicScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = StillMotion.tactileSpring(),
        label = "tileGraphicScale"
    )

    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(top = 3.dp)
                .clip(shape)
                .background(colors.borderStrong)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 3.dp)
                .offset { IntOffset(0, offsetY.roundToPx()) }
                .clip(shape)
                .background(if (pressed) colors.surfacePressed else colors.surface)
                .border(1.dp, colors.border, shape)
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(modifier = Modifier.graphicsLayer { scaleX = graphicScale; scaleY = graphicScale }) {
                    SectionMiniatureGraphic(section = tile.section)
                }
                if (tile.isLocked) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = "PIN Protected", size = 12.dp, filled = true, tint = colors.accent)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = tile.section.title,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (tile.count == 1) "1 item" else "${tile.count} items",
                    color = colors.inkSecondary,
                    style = MonoTabularStyle,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Tactile miniature archival paper & physical artifact graphic for each of the 10 sections.
 */
@Composable
private fun SectionMiniatureGraphic(section: VaultSection) {
    val colors = LocalStillColors.current
    Canvas(modifier = Modifier.size(width = 72.dp, height = 44.dp)) {
        val w = size.width
        val h = size.height
        when (section) {
            VaultSection.CARDS -> {
                rotate(-5f, pivot = Offset(w * 0.45f, h * 0.6f)) {
                    drawRoundRect(Color(0xFF1F3A2E), Offset(6f, 2f), Size(w * 0.72f, h * 0.72f), CornerRadius(6f))
                }
                rotate(3f, pivot = Offset(w * 0.5f, h * 0.6f)) {
                    drawRoundRect(Color(0xFFB86B35), Offset(12f, 6f), Size(w * 0.72f, h * 0.72f), CornerRadius(6f))
                }
                drawRoundRect(Color(0xFF1F2227), Offset(4f, 11f), Size(w * 0.76f, h * 0.72f), CornerRadius(6f))
                drawRoundRect(Color(0xFFD5B77A), Offset(11f, 18f), Size(10f, 7f), CornerRadius(2f))
            }

            VaultSection.IDENTITY -> {
                drawRoundRect(colors.bgSubtle, Offset(4f, 5f), Size(w * 0.86f, h * 0.8f), CornerRadius(6f))
                drawRoundRect(colors.borderStrong, Offset(4f, 5f), Size(w * 0.86f, h * 0.8f), CornerRadius(6f), style = Stroke(1.5f))
                drawRoundRect(colors.accent.copy(alpha = 0.85f), Offset(10f, 11f), Size(14f, 18f), CornerRadius(3f))
                drawLine(colors.ink, Offset(30f, 14f), Offset(w * 0.82f, 14f), strokeWidth = 2.5f)
                drawLine(colors.inkSecondary, Offset(30f, 21f), Offset(w * 0.72f, 21f), strokeWidth = 2f)
                drawLine(colors.inkTertiary, Offset(30f, 27f), Offset(w * 0.66f, 27f), strokeWidth = 1.8f)
            }

            VaultSection.TICKETS -> {
                drawRoundRect(colors.surfaceElevated, Offset(4f, 7f), Size(w * 0.86f, h * 0.72f), CornerRadius(6f))
                drawRoundRect(colors.borderStrong, Offset(4f, 7f), Size(w * 0.86f, h * 0.72f), CornerRadius(6f), style = Stroke(1.5f))
                drawCircle(colors.bg, 5f, Offset(w * 0.66f, 7f))
                drawCircle(colors.bg, 5f, Offset(w * 0.66f, 7f + h * 0.72f))
                drawLine(colors.accent, Offset(12f, 19f), Offset(w * 0.56f, 19f), strokeWidth = 2.5f)
                drawLine(colors.inkTertiary, Offset(12f, 27f), Offset(w * 0.45f, 27f), strokeWidth = 2f)
            }

            VaultSection.REPORTS_CERTS -> {
                rotate(-4f, pivot = Offset(w * 0.45f, h * 0.5f)) {
                    drawRoundRect(colors.bgSubtle, Offset(10f, 4f), Size(w * 0.72f, h * 0.82f), CornerRadius(5f))
                    drawRoundRect(colors.borderStrong, Offset(10f, 4f), Size(w * 0.72f, h * 0.82f), CornerRadius(5f), style = Stroke(1.2f))
                }
                drawRoundRect(Color.White, Offset(6f, 7f), Size(w * 0.76f, h * 0.82f), CornerRadius(5f))
                drawRoundRect(colors.borderStrong, Offset(6f, 7f), Size(w * 0.76f, h * 0.82f), CornerRadius(5f), style = Stroke(1.4f))
                drawRoundRect(colors.crimson.copy(alpha = 0.25f), Offset(w * 0.45f, h * 0.52f), Size(20f, 9f), CornerRadius(2f))
            }

            VaultSection.VEHICLE -> {
                drawRoundRect(Color.White, Offset(4f, 10f), Size(w * 0.86f, h * 0.58f), CornerRadius(6f))
                drawRoundRect(colors.ink, Offset(4f, 10f), Size(w * 0.86f, h * 0.58f), CornerRadius(6f), style = Stroke(2f))
                drawRoundRect(Color(0xFF1D4ED8), Offset(4f, 10f), Size(14f, h * 0.58f), CornerRadius(4f))
                drawLine(colors.ink, Offset(24f, h * 0.39f), Offset(w * 0.8f, h * 0.39f), strokeWidth = 3f)
            }

            VaultSection.EDUCATION_WORK -> {
                drawRoundRect(colors.accent, Offset(w * 0.36f, 1f), Size(14f, 8f), CornerRadius(2f))
                drawRoundRect(colors.surfaceElevated, Offset(w * 0.2f, 8f), Size(w * 0.48f, h * 0.82f), CornerRadius(5f))
                drawRoundRect(colors.borderStrong, Offset(w * 0.2f, 8f), Size(w * 0.48f, h * 0.82f), CornerRadius(5f), style = Stroke(1.4f))
                drawCircle(colors.ink, 5f, Offset(w * 0.44f, 20f))
                drawLine(colors.inkSecondary, Offset(w * 0.28f, 30f), Offset(w * 0.6f, 30f), strokeWidth = 2f)
            }

            VaultSection.CRYPTO_KEYS -> {
                drawRoundRect(Color(0xFF1F2227), Offset(4f, 5f), Size(w * 0.86f, h * 0.8f), CornerRadius(6f))
                for (r in 0..2) {
                    for (c in 0..2) {
                        drawRoundRect(
                            color = colors.accent.copy(alpha = 0.7f),
                            topLeft = Offset(10f + c * 18f, 11f + r * 9f),
                            size = Size(13f, 5f),
                            cornerRadius = CornerRadius(2f)
                        )
                    }
                }
            }

            VaultSection.FILES -> {
                drawRoundRect(colors.bgSubtle, Offset(6f, 5f), Size(w * 0.74f, h * 0.82f), CornerRadius(5f))
                drawRoundRect(colors.borderStrong, Offset(6f, 5f), Size(w * 0.74f, h * 0.82f), CornerRadius(5f), style = Stroke(1.4f))
                drawRoundRect(colors.accent, Offset(12f, 11f), Size(18f, 9f), CornerRadius(2f))
                drawLine(colors.inkSecondary, Offset(12f, 25f), Offset(w * 0.68f, 25f), strokeWidth = 2f)
                drawLine(colors.inkTertiary, Offset(12f, 31f), Offset(w * 0.56f, 31f), strokeWidth = 2f)
            }

            VaultSection.MEDIA -> {
                drawRoundRect(Color(0xFF1F2227), Offset(6f, 5f), Size(w * 0.8f, h * 0.8f), CornerRadius(6f))
                drawCircle(colors.accent, 6f, Offset(w * 0.46f, h * 0.45f), style = Stroke(2f))
                drawRoundRect(colors.sage, Offset(11f, 9f), Size(18f, 7f), CornerRadius(2f))
            }

            VaultSection.SECRET_NOTES -> {
                drawRoundRect(colors.surfaceElevated, Offset(6f, 5f), Size(w * 0.8f, h * 0.8f), CornerRadius(6f))
                drawRoundRect(colors.borderStrong, Offset(6f, 5f), Size(w * 0.8f, h * 0.8f), CornerRadius(6f), style = Stroke(1.4f))
                drawLine(colors.ink, Offset(13f, 14f), Offset(w * 0.72f, 14f), strokeWidth = 2.2f)
                drawLine(colors.inkTertiary, Offset(13f, 21f), Offset(w * 0.58f, 21f), strokeWidth = 2f)
                drawLine(colors.accent, Offset(13f, 28f), Offset(w * 0.48f, 28f), strokeWidth = 2f)
            }
        }
    }
}

/**
 * Schematic vault door empty state matching `empty_section_state` across all empty sections.
 */
@Composable
fun EmptySectionState(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalStillColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(92.dp)) {
            val c = center
            drawRoundRect(
                color = colors.surface,
                topLeft = Offset(size.width * 0.14f, size.height * 0.14f),
                size = Size(size.width * 0.72f, size.height * 0.72f),
                cornerRadius = CornerRadius(14.dp.toPx())
            )
            drawRoundRect(
                color = colors.borderStrong,
                topLeft = Offset(size.width * 0.14f, size.height * 0.14f),
                size = Size(size.width * 0.72f, size.height * 0.72f),
                cornerRadius = CornerRadius(14.dp.toPx()),
                style = Stroke(1.8.dp.toPx())
            )
            drawCircle(color = colors.accent, radius = size.minDimension * 0.14f, center = c, style = Stroke(2.dp.toPx()))
            for (i in 0..3) {
                val angle = Math.toRadians((i * 90).toDouble())
                drawLine(
                    color = colors.inkTertiary,
                    start = Offset((c.x + size.minDimension * 0.14f * kotlin.math.cos(angle)).toFloat(), (c.y + size.minDimension * 0.14f * kotlin.math.sin(angle)).toFloat()),
                    end = Offset((c.x + size.minDimension * 0.24f * kotlin.math.cos(angle)).toFloat(), (c.y + size.minDimension * 0.24f * kotlin.math.sin(angle)).toFloat()),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        StillPrimaryButton(
            text = actionLabel,
            glyph = StillGlyph.PLUS,
            onClick = onAction,
            modifier = Modifier.fillMaxWidth(0.7f)
        )
    }
}

fun formatStorageCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}
