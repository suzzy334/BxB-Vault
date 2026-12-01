package com.bxb.blackbox.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillExtrudedChip
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillIcon
import com.bxb.blackbox.ui.still.StillMotion
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillStaggeredEntrance
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultSection
import kotlinx.coroutines.delay

/**
 * Shared Archival Paper Section Screen rendering bespoke artifact cards & category-specific
 * tactile spring animations across Identity, Tickets, Reports & Certs, Vehicle, Education & Work,
 * Crypto & Keys, Files, Media, and Secret Notes.
 */
@Composable
fun SectionListScreen(
    section: VaultSection,
    items: List<VaultItemSummary>,
    selectedSubsection: String,
    onSelectSubsection: (String) -> Unit,
    onBackHome: () -> Unit,
    onAddItem: (VaultSection, String) -> Unit,
    onOpenItem: (Long) -> Unit,
    onQuickScanDoc: () -> Unit,
    onQuickImportFile: () -> Unit
) {
    if (section == VaultSection.EDUCATION_WORK) {
        EducationWorkSectionScreen(
            items = items,
            selectedSubsection = selectedSubsection,
            onSelectSubsection = onSelectSubsection,
            onBackHome = onBackHome,
            onAddItem = { onAddItem(VaultSection.EDUCATION_WORK, selectedSubsection) },
            onOpenItem = onOpenItem
        )
        return
    }

    val colors = LocalStillColors.current
    val filtered = remember(items, selectedSubsection) {
        items.filter { VaultSection.matchesSubsection(it, selectedSubsection) }
    }
    val totalBytes = remember(filtered) { filtered.sumOf { it.totalAttachmentBytes } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SectionTopHeader(
                title = section.title,
                count = filtered.size,
                onBackHome = onBackHome,
                onAdd = { onAddItem(section, selectedSubsection) }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                section.subsections.forEach { sub ->
                    StillExtrudedChip(
                        label = sub,
                        selected = sub.equals(selectedSubsection, ignoreCase = true),
                        onClick = { onSelectSubsection(sub) }
                    )
                }
            }

            if (section == VaultSection.FILES || section == VaultSection.MEDIA || section == VaultSection.REPORTS_CERTS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StillSecondaryButton(
                        text = if (section == VaultSection.MEDIA) "Capture" else "Scan Doc",
                        glyph = StillGlyph.SCANNER_FRAME,
                        onClick = onQuickScanDoc,
                        modifier = Modifier.weight(1f)
                    )
                    StillSecondaryButton(
                        text = if (section == VaultSection.MEDIA) "Import Media" else "Import File",
                        glyph = StillGlyph.DOC_FOLIO,
                        onClick = onQuickImportFile,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptySectionState(
                    title = "No items in ${section.title}",
                    actionLabel = "Add to ${section.title}",
                    onAction = { onAddItem(section, selectedSubsection) },
                    modifier = Modifier.weight(1f)
                )
            } else {
                when (section) {
                    VaultSection.IDENTITY -> IdentityList(filtered, onOpenItem)
                    VaultSection.TICKETS -> TicketsList(filtered, onOpenItem)
                    VaultSection.REPORTS_CERTS -> ReportsFolioGrid(filtered, onOpenItem)
                    VaultSection.VEHICLE -> VehicleSectionContent(filtered, onOpenItem)
                    VaultSection.CRYPTO_KEYS -> CryptoSeedList(filtered, onOpenItem)
                    VaultSection.FILES -> FilesSectionContent(filtered, totalBytes, onOpenItem)
                    VaultSection.MEDIA -> MediaVaultGrid(filtered, totalBytes, onOpenItem)
                    else -> SecretNotesList(filtered, onOpenItem)
                }
            }
        }
    }
}

@Composable
private fun SectionTopHeader(
    title: String,
    count: Int,
    onBackHome: () -> Unit,
    onAdd: () -> Unit
) {
    val colors = LocalStillColors.current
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (count == 1) "1 RECORD" else "$count RECORDS",
                    color = colors.inkTertiary,
                    style = MonoTabularStyle,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.ink)
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center
        ) {
            StillIcon(glyph = StillGlyph.PLUS, contentDescription = "Add", size = 16.dp, tint = Color.White)
        }
    }
}

/**
 * Identity sleeve slide-out cards with subtle champagne hologram sheen sweep on portrait badge.
 */
@Composable
private fun IdentityList(
    items: List<VaultItemSummary>,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    val holoSweep = remember { Animatable(-0.5f) }
    LaunchedEffect(items.size) {
        holoSweep.snapTo(-0.5f)
        holoSweep.animateTo(1.5f, tween(950, easing = StillMotion.CinematicEase))
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val sub = VaultSection.resolveSubsection(item)
            StillStaggeredEntrance(index = idx, initialOffsetDp = 24.dp) {
                StillSurfaceCard(
                    extruded = true,
                    padding = 14.dp,
                    onClick = { onOpenItem(item.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 46.dp, height = 56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.bgSubtle)
                                .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val hx = size.width * holoSweep.value
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(Color.Transparent, colors.accent.copy(alpha = 0.22f), Color.Transparent),
                                        start = Offset(hx - 24f, 0f),
                                        end = Offset(hx + 24f, size.height)
                                    )
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent.copy(alpha = 0.85f))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(width = 24.dp, height = 10.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.ink.copy(alpha = 0.82f))
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = sub.uppercase(),
                                color = colors.accent,
                                style = MonoTabularStyle,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(item.title, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.maskedSubtitle, color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 16.dp, tint = colors.inkTertiary)
                    }
                }
            }
        }
    }
}

/**
 * Notched boarding-pass cards with press-down snap & stub perforation shimmer.
 */
@Composable
private fun TicketsList(
    items: List<VaultItemSummary>,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val sub = VaultSection.resolveSubsection(item)
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val offsetY by animateDpAsState(
                targetValue = if (pressed) 2.dp else 0.dp,
                animationSpec = if (pressed) tween(StillMotion.PRESS_MS) else StillMotion.tactileSpring(),
                label = "ticketPress"
            )

            StillStaggeredEntrance(index = idx, initialOffsetDp = 22.dp) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(top = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.borderStrong)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 3.dp)
                            .offset { IntOffset(0, offsetY.roundToPx()) }
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (pressed) colors.surfacePressed else colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                            .clickable(interactionSource = interactionSource, indication = null) { onOpenItem(item.id) }
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sub.uppercase(), color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            StillIcon(glyph = StillGlyph.QR_CODE, contentDescription = "Boarding QR", size = 18.dp, tint = colors.ink)
                        }

                        Text(item.title, color = colors.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)

                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
                                drawLine(
                                    color = colors.borderStrong,
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(size.width, size.height / 2f),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.maskedSubtitle,
                                color = colors.inkSecondary,
                                style = MonoTabularStyle,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.expiryMonthYear ?: "PASS QR",
                                color = colors.inkTertiary,
                                style = MonoTabularStyle,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reports & Certs 2-column archival paper folios that spring-fan softly into desk angle.
 */
@Composable
private fun ReportsFolioGrid(
    items: List<VaultItemSummary>,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val targetTilt = if (idx % 2 == 0) -0.9f else 0.9f
            val animTilt by animateFloatAsState(targetValue = targetTilt, animationSpec = StillMotion.cardFanSpring(), label = "folioTilt$idx")
            val sub = VaultSection.resolveSubsection(item)

            StillStaggeredEntrance(index = idx) {
                StillSurfaceCard(
                    extruded = true,
                    padding = 14.dp,
                    onClick = { onOpenItem(item.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { rotationZ = animTilt }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .border(1.dp, colors.crimson, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text("SEALED", color = colors.crimson, style = MonoTabularStyle, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = sub.uppercase(),
                                color = colors.inkTertiary,
                                style = MonoTabularStyle,
                                fontSize = 9.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(item.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.issuer.ifBlank { item.templateName }, color = colors.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = formatStorageCompact(item.totalAttachmentBytes),
                            color = colors.inkTertiary,
                            style = MonoTabularStyle,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

/**
 * Embossed IND license-plate chassis with weighted spring press slam.
 */
@Composable
private fun VehicleSectionContent(
    items: List<VaultItemSummary>,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val sub = VaultSection.resolveSubsection(item)
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val offsetY by animateDpAsState(
                targetValue = if (pressed) 2.dp else 0.dp,
                animationSpec = if (pressed) tween(StillMotion.PRESS_MS) else StillMotion.tactileSpring(),
                label = "platePress"
            )

            StillStaggeredEntrance(index = idx, initialOffsetDp = 24.dp) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(top = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.ink)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 3.dp)
                            .offset { IntOffset(0, offsetY.roundToPx()) }
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (pressed) colors.surfacePressed else Color.White)
                            .border(1.5.dp, colors.ink, RoundedCornerShape(14.dp))
                            .clickable(interactionSource = interactionSource, indication = null) { onOpenItem(item.id) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(74.dp)
                                .background(Color(0xFF1D4ED8)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("IND", color = Color.White, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(item.title.uppercase(), color = colors.ink, style = MonoTabularStyle, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "$sub · ${item.expiryMonthYear ?: item.maskedSubtitle}",
                                color = colors.inkSecondary,
                                style = MonoTabularStyle,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(modifier = Modifier.padding(end = 14.dp)) {
                            StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 16.dp, tint = colors.inkTertiary)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Standalone Education & Work Screen featuring damped pendulum-swing Lanyard Badges + academic/offer folios.
 */
@Composable
fun EducationWorkSectionScreen(
    items: List<VaultItemSummary>,
    selectedSubsection: String,
    onSelectSubsection: (String) -> Unit,
    onBackHome: () -> Unit,
    onAddItem: () -> Unit,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    val filtered = remember(items, selectedSubsection) {
        items.filter { VaultSection.matchesSubsection(it, selectedSubsection) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SectionTopHeader(
                title = VaultSection.EDUCATION_WORK.title,
                count = filtered.size,
                onBackHome = onBackHome,
                onAdd = onAddItem
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VaultSection.EDUCATION_WORK.subsections.forEach { sub ->
                    StillExtrudedChip(
                        label = sub,
                        selected = sub.equals(selectedSubsection, ignoreCase = true),
                        onClick = { onSelectSubsection(sub) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptySectionState(
                    title = "No student IDs or transcripts",
                    actionLabel = "Add ID or folio",
                    onAction = onAddItem,
                    modifier = Modifier.weight(1f)
                )
            } else {
                val badgeIds = filtered.filter { it.templateId in setOf("student_id", "employee_id", "access_card") }
                val documents = filtered.filterNot { it.templateId in setOf("student_id", "employee_id", "access_card") }

                LazyColumn(
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (badgeIds.isNotEmpty()) {
                        item {
                            Text("LANYARD BADGES", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                        }
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                badgeIds.forEachIndexed { idx, badge ->
                                    // Real damped pendulum physics anchored at top lanyard slot
                                    val swingDeg = remember { Animatable(if (idx % 2 == 0) -7.5f else 7.5f) }
                                    LaunchedEffect(badge.id) {
                                        delay(idx * 55L)
                                        swingDeg.animateTo(0f, animationSpec = StillMotion.lanyardSwingSpring())
                                    }

                                    StillSurfaceCard(
                                        extruded = true,
                                        padding = 14.dp,
                                        onClick = { onOpenItem(badge.id) },
                                        modifier = Modifier
                                            .width(160.dp)
                                            .graphicsLayer {
                                                rotationZ = swingDeg.value
                                                transformOrigin = TransformOrigin(0.5f, 0.05f)
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 34.dp, height = 7.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(colors.accent)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.bgSubtle)
                                                    .border(1.dp, colors.borderStrong, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                StillIcon(glyph = StillGlyph.EDUCATION_CAP, contentDescription = null, size = 20.dp, tint = colors.ink)
                                            }
                                            Text(badge.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(badge.issuer.ifBlank { VaultSection.resolveSubsection(badge) }, color = colors.accent, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(badge.maskedSubtitle, color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (documents.isNotEmpty()) {
                        item {
                            Text("MARKSHEETS & OFFER LETTERS", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, letterSpacing = 0.7.sp)
                        }
                        itemsIndexed(documents, key = { _, it -> it.id }) { idx, doc ->
                            StillStaggeredEntrance(index = idx) {
                                StillSurfaceCard(
                                    extruded = true,
                                    padding = 14.dp,
                                    onClick = { onOpenItem(doc.id) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(doc.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${VaultSection.resolveSubsection(doc)} · ${doc.issuer.ifBlank { doc.maskedSubtitle }}", color = colors.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 15.dp, tint = colors.inkTertiary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Crypto Cold Key Vault Cards with NeoPOP obsidian bevel and tactile press.
 */
@Composable
private fun CryptoSeedList(
    items: List<VaultItemSummary>,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val sub = VaultSection.resolveSubsection(item)
            val isWatchOnly = item.templateId == "watch_only_wallet"
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val offsetY by animateDpAsState(
                targetValue = if (pressed) 2.dp else 0.dp,
                animationSpec = if (pressed) tween(StillMotion.PRESS_MS) else StillMotion.tactileSpring(),
                label = "cryptoPress"
            )

            StillStaggeredEntrance(index = idx) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .padding(top = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isWatchOnly) colors.borderStrong else Color(0xFF070809))
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 3.dp)
                            .offset { IntOffset(0, offsetY.roundToPx()) }
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isWatchOnly) colors.surface else Color(0xFF1A1D22))
                            .border(1.dp, if (isWatchOnly) colors.border else Color(0xFF343842), RoundedCornerShape(14.dp))
                            .clickable(interactionSource = interactionSource, indication = null) { onOpenItem(item.id) }
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = sub.uppercase(),
                                color = colors.accent,
                                style = MonoTabularStyle,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = item.title,
                                color = if (isWatchOnly) colors.ink else Color(0xFFF8F6F1),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isWatchOnly) item.maskedSubtitle else "BIOMETRIC-SEALED COLD KEY",
                                color = if (isWatchOnly) colors.inkSecondary else Color(0xFFA7ADB8),
                                style = MonoTabularStyle,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        StillIcon(
                            glyph = if (isWatchOnly) StillGlyph.QR_CODE else StillGlyph.BIOMETRIC,
                            contentDescription = null,
                            size = 20.dp,
                            tint = colors.accent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilesSectionContent(
    items: List<VaultItemSummary>,
    totalBytes: Long,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            StillSurfaceCard(padding = 12.dp, backgroundColor = colors.bgSubtle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ENCRYPTED ARCHIVE", color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 10.sp, maxLines = 1, softWrap = false)
                    Text(formatStorageCompact(totalBytes), color = colors.ink, style = MonoTabularStyle, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val extLabel = VaultSection.resolveSubsection(item).uppercase().take(4)
            StillStaggeredEntrance(index = idx) {
                StillSurfaceCard(
                    extruded = true,
                    padding = 14.dp,
                    onClick = { onOpenItem(item.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.accentSoft)
                                .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(extLabel, color = colors.accent, style = MonoTabularStyle, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.title, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${formatStorageCompact(item.totalAttachmentBytes)} · ${item.issuer.ifBlank { item.maskedSubtitle }}",
                                color = colors.inkSecondary,
                                style = MonoTabularStyle,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StillIcon(glyph = StillGlyph.CHEVRON_RIGHT, contentDescription = null, size = 15.dp, tint = colors.inkTertiary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaVaultGrid(
    items: List<VaultItemSummary>,
    totalBytes: Long,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("LOSSLESS VAULT", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 10.sp, maxLines = 1, softWrap = false)
            Text(formatStorageCompact(totalBytes), color = colors.sage, style = MonoTabularStyle, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
                val isVideo = item.subsection.equals("Videos", true) || item.title.endsWith(".mp4", true)
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (pressed) 0.94f else 1f,
                    animationSpec = StillMotion.tactileSpring(),
                    label = "mediaPress$idx"
                )

                StillStaggeredEntrance(index = idx, initialScale = 0.86f, initialOffsetDp = 12.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1A1D22))
                            .border(1.dp, Color(0xFF353841), RoundedCornerShape(10.dp))
                            .clickable(interactionSource = interactionSource, indication = null) { onOpenItem(item.id) }
                            .padding(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.sage)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(if (isVideo) "VIDEO" else "ORIG", color = Color.White, style = MonoTabularStyle, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                        StillIcon(
                            glyph = if (isVideo) StillGlyph.MEDIA_PLAY else StillGlyph.DOC_FOLIO,
                            contentDescription = null,
                            size = 24.dp,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.align(Alignment.Center)
                        )
                        Text(
                            text = item.title,
                            color = Color(0xFFF8F6F1),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecretNotesList(
    items: List<VaultItemSummary>,
    onOpenItem: (Long) -> Unit
) {
    val colors = LocalStillColors.current
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            StillStaggeredEntrance(index = idx) {
                StillSurfaceCard(
                    extruded = true,
                    padding = 14.dp,
                    onClick = { onOpenItem(item.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(VaultSection.resolveSubsection(item).uppercase(), color = colors.accent, style = MonoTabularStyle, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Text(item.title, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.maskedSubtitle, color = colors.inkSecondary, style = MonoTabularStyle, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        StillIcon(glyph = StillGlyph.SECRET_NOTE, contentDescription = null, size = 18.dp, tint = colors.inkTertiary)
                    }
                }
            }
        }
    }
}
