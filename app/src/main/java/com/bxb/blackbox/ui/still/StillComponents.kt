package com.bxb.blackbox.ui.still

import android.view.MotionEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.security.AirgapAudit
import com.bxb.blackbox.security.AirgapCheckRow
import com.bxb.core.cards.BinLookupEngine
import com.bxb.core.cards.CardNetwork
import com.bxb.core.cards.CardNumberUtils
import com.bxb.core.cards.OfflineBinDetector
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Compact B×B mark badge strictly for logo/wordmark headers.
 */
@Composable
fun BxBMarkBadge(modifier: Modifier = Modifier) {
    val colors = LocalStillColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("B", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("×", color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("B", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Matte archival container with crisp 1dp border, optional 3dp extruded lower bevel, and tactile spring press.
 */
@Composable
fun StillSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    borderColor: Color? = null,
    backgroundColor: Color? = null,
    extruded: Boolean = false,
    padding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalStillColors.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val faceBg = backgroundColor ?: colors.surface
    val faceBorder = borderColor ?: colors.border
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val offsetY by animateDpAsState(
        targetValue = if (pressed && onClick != null) 2.dp else 0.dp,
        animationSpec = if (pressed) tween(StillMotion.PRESS_MS, easing = StillMotion.Easing) else StillMotion.tactileSpring(),
        label = "cardSurfacePress"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && onClick != null && !extruded) 0.985f else 1f,
        animationSpec = StillMotion.tactileSpring(),
        label = "cardSurfaceScale"
    )

    val clickMod = if (onClick != null) {
        Modifier.clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    } else {
        Modifier
    }

    if (!extruded) {
        Box(
            modifier = modifier
                .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                .clip(shape)
                .background(if (pressed && onClick != null) colors.surfacePressed else faceBg)
                .border(1.dp, faceBorder, shape)
                .then(clickMod)
                .padding(padding),
            content = content
        )
    } else {
        Box(modifier = modifier) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(top = 3.dp)
                    .clip(shape)
                    .background(colors.borderStrong)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 3.dp)
                    .offset { IntOffset(0, offsetY.roundToPx()) }
                    .clip(shape)
                    .background(if (pressed && onClick != null) colors.surfacePressed else faceBg)
                    .border(1.dp, faceBorder, shape)
                    .then(clickMod)
                    .padding(padding),
                content = content
            )
        }
    }
}

/**
 * Weighted spring stagger container used uniformly across Home tiles, section lists, and media grids.
 */
@Composable
fun StillStaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    initialOffsetDp: Dp = 18.dp,
    initialScale: Float = 0.96f,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val initialPx = remember(initialOffsetDp, density) { with(density) { initialOffsetDp.toPx() } }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        val delayMs = (index.coerceIn(0, 10) * 36L)
        if (delayMs > 0L) delay(delayMs)
        progress.animateTo(1f, animationSpec = StillMotion.cardFanSpring())
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p.coerceIn(0f, 1f)
            translationY = (1f - p) * initialPx
            val s = initialScale + (1f - initialScale) * p
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}

/**
 * A19 NeoPOP-inspired tactile "plunk" modifier (70 ms sink 2.dp, 220 ms EaseStill release, no ripple).
 * Supports both pointer press gestures and semantic accessibility/test clicks with zero per-frame recomposition.
 */
fun Modifier.plunk(
    enabled: Boolean = true,
    cornerRadius: Dp = 10.dp,
    edgeColor: Color? = null,
    externalSink: Animatable<Float, AnimationVector1D>? = null,
    onClick: () -> Unit
): Modifier = composed {
    val sink = externalSink ?: remember { Animatable(0f) }
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberStillHaptics()
    val scope = rememberCoroutineScopeCompat()

    this
        .drawBehind {
            if (enabled && edgeColor != null) {
                val radiusPx = cornerRadius.toPx()
                val baseDrop = 3.dp.toPx()
                drawRoundRect(
                    color = edgeColor,
                    topLeft = Offset(0f, baseDrop),
                    size = Size(size.width, (size.height - baseDrop).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        }
        .graphicsLayer {
            translationY = if (enabled && !reduceMotion) sink.value * 2.dp.toPx() else 0f
        }
        .pointerInput(enabled, reduceMotion, onClick) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    if (!reduceMotion) {
                        scope.launch {
                            sink.animateTo(1f, tween(StillMotion.PRESS_MS, easing = StillMotion.EaseStill))
                        }
                    }
                    haptics.tick()
                    tryAwaitRelease()
                    if (!reduceMotion) {
                        scope.launch {
                            sink.animateTo(0f, tween(StillMotion.RELEASE_MS, easing = StillMotion.EaseStill))
                        }
                    }
                },
                onTap = { onClick() }
            )
        }
        .semantics {
            role = Role.Button
            if (enabled) {
                onClick(action = {
                    onClick()
                    true
                })
            }
        }
}

@Composable
private fun rememberCoroutineScopeCompat() = androidx.compose.runtime.rememberCoroutineScope()

@Composable
private fun PlunkPlateContainer(
    faceHeight: Dp,
    cornerRadius: Dp,
    faceColor: Color,
    edgeColor: Color,
    borderColor: Color,
    enabled: Boolean,
    expandWidth: Boolean,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val sink = remember { Animatable(0f) }
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val totalHeight = faceHeight + 3.dp
    val widthMod = if (expandWidth) Modifier.fillMaxWidth() else Modifier.width(IntrinsicSize.Max)

    Box(
        modifier = modifier
            .then(widthMod)
            .height(totalHeight)
            .drawBehind {
                if (enabled) {
                    val radiusPx = cornerRadius.toPx()
                    val lipPx = 3.dp.toPx()
                    drawRoundRect(
                        color = edgeColor,
                        topLeft = Offset(0f, lipPx),
                        size = Size(size.width, (size.height - lipPx).coerceAtLeast(0f)),
                        cornerRadius = CornerRadius(radiusPx, radiusPx)
                    )
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(faceHeight)
                .plunk(
                    enabled = enabled,
                    cornerRadius = cornerRadius,
                    edgeColor = null,
                    externalSink = sink,
                    onClick = onClick
                )
                .clip(shape)
                .background(faceColor)
                .border(1.dp, borderColor, shape)
                .padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/**
 * Tactile 3dp plunk primary button (52dp face, 10dp radius, 70ms sink / 220ms EaseStill release, no ripple).
 */
@Composable
fun StillPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: StillGlyph? = null,
    accentFill: Boolean = false,
    destructive: Boolean = false,
    expandWidth: Boolean = true
) {
    val colors = LocalStillColors.current
    val faceColor = when {
        !enabled -> colors.bgSubtle
        destructive -> colors.crimsonSoft
        accentFill -> colors.accent
        else -> colors.ink
    }
    val edgeColor = when {
        !enabled -> colors.borderStrong
        destructive -> Color(0xFF8C2424)
        accentFill -> Color(0xFF6E3A15)
        else -> Color(0xFF070809)
    }
    val borderCol = when {
        !enabled -> colors.border
        destructive -> colors.crimson
        accentFill -> Color(0xFF945326)
        else -> Color(0xFF16171A)
    }
    val fg = when {
        !enabled -> colors.inkTertiary
        destructive -> colors.crimson
        accentFill -> colors.accentInk
        else -> Color.White
    }

    PlunkPlateContainer(
        faceHeight = 52.dp,
        cornerRadius = 10.dp,
        faceColor = faceColor,
        edgeColor = edgeColor,
        borderColor = borderCol,
        enabled = enabled,
        expandWidth = expandWidth,
        horizontalPadding = 16.dp,
        modifier = modifier,
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (glyph != null) {
                StillIcon(glyph = glyph, contentDescription = null, size = 16.dp, tint = fg)
            }
            Text(
                text = text,
                color = fg,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Tactile 3dp plunk secondary paper plate button (>= 48dp touch height, 10dp radius).
 */
@Composable
fun StillSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: StillGlyph? = null
) {
    val colors = LocalStillColors.current
    PlunkPlateContainer(
        faceHeight = 46.dp,
        cornerRadius = 10.dp,
        faceColor = if (!enabled) colors.bgSubtle else colors.surfaceElevated,
        edgeColor = colors.borderStrong,
        borderColor = colors.border,
        enabled = enabled,
        expandWidth = false,
        horizontalPadding = 14.dp,
        modifier = modifier,
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (glyph != null) {
                StillIcon(glyph = glyph, contentDescription = null, size = 15.dp, tint = if (enabled) colors.ink else colors.inkTertiary)
            }
            Text(
                text = text,
                color = if (enabled) colors.ink else colors.inkTertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Subsection filter chip styled as an extruded tactile hardware tab with press bounce.
 */
@Composable
fun StillExtrudedChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalStillColors.current
    val shape = remember { RoundedCornerShape(10.dp) }
    Column(
        modifier = modifier
            .width(IntrinsicSize.Max)
            .clip(shape)
            .background(if (selected) Color(0xFF070809) else colors.borderStrong)
            .padding(bottom = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(if (selected) colors.ink else colors.surface)
                .border(1.dp, if (selected) colors.ink else colors.border, shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 13.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) Color.White else colors.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Graduated-friction 850ms press-and-hold destructive erase plate.
 */
@Composable
fun StillGraduatedFrictionButton(
    idleLabel: String,
    completedLabel: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalStillColors.current
    var holding by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(holding) {
        if (!holding) {
            if (!completed) progress = 0f
            return@LaunchedEffect
        }
        val startMs = System.currentTimeMillis()
        while (isActive && holding && !completed) {
            val elapsed = System.currentTimeMillis() - startMs
            progress = (elapsed.toFloat() / StillMotion.FRICTION_HOLD_MS).coerceIn(0f, 1f)
            if (progress >= 1f) {
                completed = true
                holding = false
                onConfirmed()
                break
            }
            delay(16L)
        }
    }

    val shape = remember { RoundedCornerShape(12.dp) }
    val pastHalf = progress > 0.45f || completed

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(colors.crimsonSoft)
            .border(1.dp, colors.crimson.copy(alpha = 0.5f), shape)
            .pointerInput(completed) {
                detectTapGestures(
                    onPress = {
                        if (completed) return@detectTapGestures
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(progress)
                .background(colors.crimson)
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StillIcon(glyph = StillGlyph.TRASH, contentDescription = null, size = 15.dp, tint = if (pastHalf) Color.White else colors.crimson)
                Text(
                    text = if (completed) completedLabel else idleLabel,
                    color = if (pastHalf) Color.White else colors.crimson,
                    style = MonoTabularStyle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = if (completed) "✓" else "${(progress * 100).roundToInt()}%",
                color = if (pastHalf) Color.White else colors.crimson,
                style = MonoTabularStyle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Mechanical detent stepped toggle switch from STILL system.
 */
@Composable
fun StillDetentToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalStillColors.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = tween(durationMillis = 200, easing = StillMotion.Easing),
        label = "stillDetentOffset"
    )
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (checked) "ON" else "OFF",
            color = if (checked) colors.accent else colors.inkTertiary,
            style = MonoTabularStyle,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (checked) colors.accent else colors.bgSubtle)
                .border(1.dp, if (checked) colors.accent else colors.borderStrong, RoundedCornerShape(7.dp))
                .clickable { onCheckedChange(!checked) }
                .padding(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                    .size(20.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.surface)
                    .border(1.dp, if (checked) Color.Transparent else colors.border, RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(8.dp)
                        .background(colors.borderStrong, RoundedCornerShape(1.dp))
                )
            }
        }
    }
}

/**
 * Calm Sage "LOCAL ONLY" pill opening the cryptographic airgap verification sheet.
 */
@Composable
fun StillLocalOnlyPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    riskAlert: Boolean = false,
    compact: Boolean = false
) {
    val colors = LocalStillColors.current
    val fg = if (riskAlert) colors.crimson else colors.sage
    val bg = if (riskAlert) colors.crimsonSoft else colors.sageSoft
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.size(6.dp).background(fg, RoundedCornerShape(1.dp)))
        Text(
            text = when {
                riskAlert -> if (compact) "ALERT" else "INTEGRITY ALERT"
                compact -> "LOCAL"
                else -> "LOCAL ONLY"
            },
            color = fg,
            style = MonoTabularStyle,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Live-verified Airgap panel (§4.4): exactly the five live checks, no subtitle,
 * no promotional copy or badge. Any failing check renders in crimson with reason.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalOnlyVerificationSheet(
    onDismiss: () -> Unit
) {
    val colors = LocalStillColors.current
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<AirgapCheckRow>>(emptyList()) }
    LaunchedEffect(context) {
        rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AirgapAudit.runLiveChecks(context)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Airgap",
                color = colors.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            StillSurfaceCard(backgroundColor = colors.surfaceElevated, padding = 0.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    rows.forEachIndexed { idx, row ->
                        AirgapCheckItemRow(row)
                        if (idx < rows.lastIndex) {
                            HorizontalDivider(color = colors.border)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun AirgapCheckItemRow(row: AirgapCheckRow) {
    val colors = LocalStillColors.current
    val tint = if (row.passed) colors.sage else colors.crimson
    val rowBg = if (row.passed) Color.Transparent else colors.crimsonSoft
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = row.label,
                color = if (row.passed) colors.ink else colors.crimson,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            if (!row.passed && !row.failureReason.isNullOrBlank()) {
                Text(
                    text = row.failureReason,
                    color = colors.crimson,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        if (row.passed) {
            StillIcon(
                glyph = StillGlyph.CHECK,
                contentDescription = "Verified",
                size = 18.dp,
                tint = tint
            )
        } else {
            Text(
                text = "FAIL",
                color = colors.crimson,
                style = MonoTabularStyle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Non-deprecated archival secret input backed by Compose BasicSecureTextField.
 */
@Composable
fun StillSecretOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Password,
    placeholder: String? = null
) {
    val colors = LocalStillColors.current
    val state = rememberTextFieldState(initialText = value)
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != value) onValueChange(current)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            color = colors.inkSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(colors.bgSubtle)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(6.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            if (state.text.isEmpty() && !placeholder.isNullOrBlank()) {
                Text(
                    text = placeholder,
                    color = colors.inkTertiary,
                    fontSize = 14.sp
                )
            }
            BasicSecureTextField(
                state = state,
                textStyle = TextStyle(color = colors.ink, fontSize = 15.sp),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = keyboardType
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Live 15-second shrinking clipboard burn banner inside Quick Pay and active session.
 */
@Composable
fun StillClipboardBurnBanner(
    secondsRemaining: Int,
    onClearNow: () -> Unit,
    modifier: Modifier = Modifier,
    totalSeconds: Int = 15
) {
    if (secondsRemaining <= 0) return
    val colors = LocalStillColors.current
    val frac = (secondsRemaining.toFloat() / totalSeconds.coerceAtLeast(1)).coerceIn(0f, 1f)
    val animatedFrac by animateFloatAsState(
        targetValue = frac,
        animationSpec = tween(durationMillis = 280, easing = StillMotion.Easing),
        label = "clipboardBurnFrac"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedFrac)
                .height(3.dp)
                .background(colors.accent)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Clipboard clears in ${secondsRemaining} s",
                color = colors.inkSecondary,
                style = MonoTabularStyle,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "CLEAR NOW",
                color = colors.accent,
                style = MonoTabularStyle,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onClearNow)
            )
        }
    }
}

/**
 * Custom anti-keylogger 3x4 numeric keypad with 3dp extruded white hardware keycaps.
 */
@Composable
fun StillSecureKeypad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClearAll: (() -> Unit)? = null,
    onBiometricShortcut: (() -> Unit)? = null
) {
    val colors = LocalStillColors.current
    val rows = remember {
        listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'))
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { d ->
                    StillKeyCap(modifier = Modifier.weight(1f), enabled = enabled, onClick = { onDigit(d) }) {
                        Text(
                            text = d.toString(),
                            color = if (enabled) colors.ink else colors.inkTertiary,
                            style = MonoTabularStyle,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onBiometricShortcut != null || onClearAll != null) {
                StillKeyCap(
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    accentBorder = onBiometricShortcut != null,
                    onClick = {
                        if (onBiometricShortcut != null) onBiometricShortcut() else onClearAll?.invoke()
                    }
                ) {
                    if (onBiometricShortcut != null) {
                        StillIcon(glyph = StillGlyph.BIOMETRIC, contentDescription = "Biometric", size = 20.dp, tint = if (enabled) colors.accent else colors.inkTertiary)
                    } else {
                        Text("CLR", color = if (enabled) colors.inkSecondary else colors.inkTertiary, style = MonoTabularStyle, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            StillKeyCap(modifier = Modifier.weight(1f), enabled = enabled, onClick = { onDigit('0') }) {
                Text("0", color = if (enabled) colors.ink else colors.inkTertiary, style = MonoTabularStyle, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            StillKeyCap(modifier = Modifier.weight(1f), enabled = enabled, onClick = onBackspace) {
                StillIcon(glyph = StillGlyph.BACKSPACE, contentDescription = "Backspace", size = 20.dp, tint = if (enabled) colors.inkSecondary else colors.inkTertiary)
            }
        }
    }
}

@Composable
private fun StillKeyCap(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentBorder: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalStillColors.current
    PlunkPlateContainer(
        faceHeight = 52.dp,
        cornerRadius = 10.dp,
        faceColor = if (enabled) colors.surface else colors.bgSubtle,
        edgeColor = colors.borderStrong,
        borderColor = if (accentBorder && enabled) colors.accent else colors.border,
        enabled = enabled,
        expandWidth = true,
        horizontalPadding = 4.dp,
        modifier = modifier,
        onClick = onClick,
        content = content
    )
}

/**
 * AN-04 PIN dots row:
 * - Press fill: 120 ms scale 0.6 -> 1.0 (critically damped, graphicsLayer only).
 * - Wrong PIN: 4 dp horizontal shake (280 ms) + crimson dots + AN-18 error haptic.
 * - Success: dots turn sage (80 ms) + AN-18 confirm haptic.
 */
@Composable
fun StillPinDotsRow(
    length: Int,
    filled: Int,
    errorTrigger: Int,
    isError: Boolean,
    modifier: Modifier = Modifier,
    isSuccess: Boolean = false
) {
    val colors = LocalStillColors.current
    val reduceMotion = LocalReduceMotion.current
    val haptics = rememberStillHaptics()
    val density = LocalDensity.current
    val shakeX = remember { Animatable(0f) }

    LaunchedEffect(errorTrigger) {
        if (errorTrigger > 0) {
            haptics.error()
            if (!reduceMotion) {
                val shiftPx = with(density) { 4.dp.toPx() }
                shakeX.animateTo(shiftPx, tween(70, easing = StillMotion.EaseStill))
                shakeX.animateTo(-shiftPx, tween(140, easing = StillMotion.EaseStill))
                shakeX.animateTo(0f, tween(70, easing = StillMotion.EaseStill))
            }
        }
    }

    LaunchedEffect(isSuccess) {
        if (isSuccess) {
            haptics.success()
        }
    }

    Row(
        modifier = modifier
            .graphicsLayer { translationX = shakeX.value },
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        repeat(length) { idx ->
            val activeFill = idx < filled || isSuccess
            val dotScale = remember(idx) { Animatable(if (activeFill) 1f else 0.85f) }

            LaunchedEffect(activeFill, reduceMotion) {
                if (activeFill) {
                    if (reduceMotion) {
                        dotScale.snapTo(1f)
                    } else {
                        dotScale.snapTo(0.6f)
                        dotScale.animateTo(
                            1f,
                            animationSpec = tween(durationMillis = 120, easing = StillMotion.EaseStill)
                        )
                    }
                } else {
                    dotScale.animateTo(
                        0.85f,
                        animationSpec = tween(
                            durationMillis = if (reduceMotion) StillMotion.REDUCE_MOTION_MS else 120,
                            easing = StillMotion.EaseStill
                        )
                    )
                }
            }

            val targetDotColor = when {
                isSuccess -> colors.sage
                isError -> colors.crimson
                idx < filled -> colors.accent
                else -> Color.Transparent
            }
            val targetBorderColor = when {
                isSuccess -> colors.sage
                isError -> colors.crimson
                idx < filled -> colors.accent
                else -> colors.borderStrong
            }
            val dotColor by animateColorAsState(
                targetValue = targetDotColor,
                animationSpec = tween(
                    durationMillis = when {
                        isSuccess -> 80
                        reduceMotion -> StillMotion.REDUCE_MOTION_MS
                        else -> 120
                    },
                    easing = StillMotion.EaseStill
                ),
                label = "pinDotColor$idx"
            )
            val borderColor by animateColorAsState(
                targetValue = targetBorderColor,
                animationSpec = tween(
                    durationMillis = if (isSuccess) 80 else 120,
                    easing = StillMotion.EaseStill
                ),
                label = "pinDotBorder$idx"
            )

            Box(
                modifier = Modifier
                    .size(13.dp)
                    .graphicsLayer {
                        val s = dotScale.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(1.5.dp, borderColor, CircleShape)
            )
        }
    }
}

/**
 * CRED-grade physical payment card:
 * - 1.586:1 ISO/IEC 7810 ratio, 16dp radius, deep matte jewel-tone colors
 * - 1dp top inner highlight (#FFFFFF 14%), brushed metallic EMV chip, contactless glyph
 * - Generic two-circle network mark, tabular JetBrains Mono embossed digits
 * - Hold-to-peek active presence reveal + 320ms 3D Y-axis flip
 */
@Composable
fun StillPhysicalCard(
    bankName: String,
    network: CardNetwork,
    categoryLabel: String,
    cardNumber: String,
    holderName: String,
    expiryMmYy: String,
    cvv: String,
    isFlippedToBack: Boolean,
    modifier: Modifier = Modifier,
    colorVariantIndex: Int = 0,
    cardFaceHexOverride: Long? = null,
    colorToken: String? = null,
    revealActiveDigits: Boolean = false,
    allowHoldToPeek: Boolean = false,
    shimmerEnabled: Boolean = false,
    elevatedShadow: Boolean = true,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    onFlipOrTap: (() -> Unit)? = null
) {
    val colors = LocalStillColors.current
    val density = LocalDensity.current.density
    var holdingToPeek by remember { mutableStateOf(false) }
    var visibleChunkCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(holdingToPeek, revealActiveDigits) {
        if (revealActiveDigits) {
            visibleChunkCount = 5
            return@LaunchedEffect
        }
        if (!holdingToPeek) {
            visibleChunkCount = 0
            return@LaunchedEffect
        }
        visibleChunkCount = 1
        delay(45L)
        visibleChunkCount = 2
        delay(45L)
        visibleChunkCount = 3
        delay(45L)
        visibleChunkCount = 4
        delay(45L)
        visibleChunkCount = 5
    }

    val rotationY by animateFloatAsState(
        targetValue = if (isFlippedToBack) 180f else 0f,
        animationSpec = StillMotion.cardFlipSpring(),
        label = "stillCardFlip"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (holdingToPeek) 0.985f else 1f,
        animationSpec = StillMotion.tactileSpring(),
        label = "stillCardPressScale"
    )
    // Lift slightly in 3D space during the middle of a flip for weighted CRED momentum
    val flipLiftScale = 1f + 0.045f * sin(Math.toRadians(rotationY.toDouble())).toFloat().coerceAtLeast(0f)

    // NeoPOP metallic specular sheen sweep on appearance, flip, or hold-to-peek
    val sheenProgress = remember { Animatable(-0.4f) }
    LaunchedEffect(isFlippedToBack, holdingToPeek, revealActiveDigits) {
        sheenProgress.snapTo(-0.4f)
        sheenProgress.animateTo(1.5f, animationSpec = tween(durationMillis = 820, easing = StillMotion.CinematicEase))
    }

    val resolvedHex = cardFaceHexOverride
        ?: if (!colorToken.isNullOrBlank()) {
            OfflineBinDetector.hexForColorToken(colorToken, bankName)
        } else {
            val palette = OfflineBinDetector.jewelTonePalette
            palette[colorVariantIndex.coerceAtLeast(0) % palette.size].second
        }
    val bgColor by animateColorAsState(
        targetValue = Color(resolvedHex),
        animationSpec = tween(durationMillis = 360, easing = StillMotion.Easing),
        label = "cardJewelTone"
    )
    val shape = remember { RoundedCornerShape(16.dp) }
    val (monogram, _) = remember(bankName) { BinLookupEngine.generateIssuerMonogram(bankName) }

    val interactModifier = if (allowHoldToPeek) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    holdingToPeek = true
                    tryAwaitRelease()
                    holdingToPeek = false
                },
                onTap = { onFlipOrTap?.invoke() }
            )
        }
    } else if (onFlipOrTap != null) {
        Modifier.clickable(onClick = onFlipOrTap)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .then(if (elevatedShadow) Modifier.shadow(16.dp, shape, ambientColor = Color(0x3D141518), spotColor = Color(0x3D141518)) else Modifier)
            .graphicsLayer {
                this.rotationY = rotationY
                val s = pressScale * flipLiftScale
                scaleX = s
                scaleY = s
                if (shimmerEnabled) {
                    rotationX = (-tiltY * 4f).coerceIn(-4f, 4f)
                }
                cameraDistance = 14f * density
            }
            .clip(shape)
            .background(Color(0xFF0A0B0D))
            .padding(bottom = 2.dp)
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (holdingToPeek || revealActiveDigits) colors.accent else Color.White.copy(alpha = 0.16f),
                shape = shape
            )
            .then(interactModifier)
    ) {
        // NeoPOP metallic top chamfer reflection & diagonal light sheen sweep
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = Color.White.copy(alpha = 0.20f),
                start = Offset(16.dp.toPx(), 1.dp.toPx()),
                end = Offset(size.width - 16.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            val sx = size.width * sheenProgress.value
            val sheenWidth = size.width * 0.45f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    start = Offset(sx - sheenWidth, 0f),
                    end = Offset(sx + sheenWidth, size.height)
                )
            )
            if (shimmerEnabled) {
                drawCircle(
                    color = colors.accent.copy(alpha = 0.10f),
                    radius = size.maxDimension * 0.45f,
                    center = Offset(size.width * (0.5f + tiltX * 0.35f), size.height * (0.5f + tiltY * 0.35f))
                )
            }
        }

        if (rotationY <= 90f) {
            val digits = CardNumberUtils.digitsOnly(cardNumber)
            val displayChunks = if (visibleChunkCount > 0 || (!allowHoldToPeek && revealActiveDigits)) {
                val formatted = CardNumberUtils.formatCardNumber(digits, network).split(' ')
                formatted.mapIndexed { idx, chunk ->
                    if (idx < visibleChunkCount || revealActiveDigits) chunk else "•".repeat(chunk.length)
                }
            } else {
                CardNumberUtils.formatGroupedLast4OrMask(digits)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Header: Issuer Badge + Contactless / Category
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = monogram,
                                color = colors.accent,
                                style = MonoTabularStyle,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        AnimatedContent(
                            targetState = bankName.ifBlank { "ISSUER BANK" },
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "bankText",
                            modifier = Modifier.weight(1f, fill = false)
                        ) { resolved ->
                            Column {
                                Text(
                                    text = resolved.uppercase(),
                                    color = Color(0xFFF4F2ED),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = categoryLabel.uppercase(),
                                    color = Color(0xFFA5ABB6),
                                    style = MonoTabularStyle,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))
                    StillIcon(
                        glyph = StillGlyph.NFC_WAVE,
                        contentDescription = "Contactless",
                        size = 18.dp,
                        tint = Color(0xFFD0D4DC)
                    )
                }

                // Brushed Gold Metallic EMV Chip
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFCBB174))
                        .border(1.dp, Color(0xFF8C723C), RoundedCornerShape(6.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val lineCol = Color(0xFF7D6330)
                        val sw = 1.dp.toPx()
                        drawLine(lineCol, Offset(0f, size.height * 0.35f), Offset(size.width, size.height * 0.35f), sw)
                        drawLine(lineCol, Offset(0f, size.height * 0.65f), Offset(size.width, size.height * 0.65f), sw)
                        drawLine(lineCol, Offset(size.width * 0.34f, 0f), Offset(size.width * 0.34f, size.height), sw)
                        drawLine(lineCol, Offset(size.width * 0.66f, 0f), Offset(size.width * 0.66f, size.height), sw)
                        drawRoundRect(
                            color = lineCol,
                            topLeft = Offset(size.width * 0.34f, size.height * 0.35f),
                            size = Size(size.width * 0.32f, size.height * 0.30f),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                            style = Stroke(width = sw)
                        )
                    }
                }

                // Embossed Tabular Mono PAN Digits
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (displayChunks.isEmpty() || digits.isEmpty()) {
                        Text(
                            text = "••••  ••••  ••••  ••••",
                            color = Color(0xFFF4F2ED),
                            style = MonoTabularStyle,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    } else {
                        displayChunks.forEach { chunk ->
                            Text(
                                text = chunk,
                                color = Color(0xFFF4F2ED),
                                style = MonoTabularStyle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Footer: Cardholder, Valid Thru, Generic Two-Circle Mark
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text("CARDHOLDER", color = Color(0xFF9EA4AE), style = MonoTabularStyle, fontSize = 8.sp, letterSpacing = 0.8.sp, maxLines = 1, softWrap = false)
                            Text(
                                text = holderName.ifBlank { "VAULT HOLDER" }.uppercase(),
                                color = Color(0xFFF4F2ED),
                                style = MonoTabularStyle,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column {
                            Text("VALID THRU", color = Color(0xFF9EA4AE), style = MonoTabularStyle, fontSize = 8.sp, letterSpacing = 0.8.sp, maxLines = 1, softWrap = false)
                            Text(
                                text = expiryMmYy.ifBlank { "MM/YY" },
                                color = Color(0xFFF4F2ED),
                                style = MonoTabularStyle,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Generic Overlapping Two-Circle Emblem + Subtle Network Label
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (network != CardNetwork.UNKNOWN) {
                            Text(
                                text = network.shortBadge,
                                color = Color(0xFFB5BAC4),
                                style = MonoTabularStyle,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Box(modifier = Modifier.width(34.dp).height(20.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.28f))
                            )
                            Box(
                                modifier = Modifier
                                    .offset(x = 12.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.52f))
                            )
                        }
                    }
                }
            }
        } else {
            // Card back face: Magnetic stripe + signature strip + CVV plate
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.rotationY = 180f }
                    .padding(vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(34.dp).background(Color(0xFF0A0B0D)))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF343841))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text("AUTHORIZED SIGNATURE", color = Color(0xFFA5ABB6), style = MonoTabularStyle, fontSize = 9.sp, letterSpacing = 0.8.sp)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .width(68.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFF4F2ED)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (revealActiveDigits || holdingToPeek) cvv.ifBlank { "•••" } else "•".repeat(cvv.length.coerceAtLeast(3)),
                            color = Color(0xFF16171A),
                            style = MonoTabularStyle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(bankName.ifBlank { "BxB" }.uppercase(), color = Color(0xFFA5ABB6), style = MonoTabularStyle, fontSize = 10.sp)
                    Text(network.shortBadge, color = Color(0xFFF4F2ED), style = MonoTabularStyle, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Opaque matte App-Switcher Privacy Veil matching `privacy_shutter_app_switcher`.
 */
@Composable
fun StillPrivacyVeilOverlay(
    visible: Boolean,
    onUnsealClick: () -> Unit
) {
    if (!visible) return
    val colors = LocalStillColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .pointerInteropFilter { event -> event.action == MotionEvent.ACTION_DOWN; true }
    ) {
        // Subtle archival micro-dot grid
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 20.dp.toPx()
            val r = 1.dp.toPx()
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) {
                    drawCircle(color = colors.border, radius = r, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StillLocalOnlyPill(onClick = {})
                Text(
                    text = "APP ENCLAVE PRIVACY SHUTTER · ACTIVE",
                    color = colors.inkSecondary,
                    style = MonoTabularStyle,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                StillSurfaceCard(padding = 14.dp, cornerRadius = 18.dp, extruded = true, modifier = Modifier.size(82.dp)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Text("01", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 9.sp, modifier = Modifier.align(Alignment.TopStart))
                        StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = null, size = 28.dp, filled = true, tint = colors.ink, modifier = Modifier.align(Alignment.Center))
                        Text("ENC", color = colors.inkTertiary, style = MonoTabularStyle, fontSize = 8.sp, modifier = Modifier.align(Alignment.BottomEnd))
                    }
                }
                Text("BxB · Protected", color = colors.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Hidden automatically while switching apps",
                    color = colors.inkSecondary,
                    style = MonoTabularStyle,
                    fontSize = 12.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.bgSubtle)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StillIcon(glyph = StillGlyph.SHIELD_CHECK, contentDescription = null, size = 16.dp, tint = colors.sage)
                    Text(
                        text = "DISPLAY BUFFER SCRUBBED · ZERO OS SNAPSHOT",
                        color = colors.inkSecondary,
                        style = MonoTabularStyle,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StillSecondaryButton(
                    text = "Tap to unseal",
                    glyph = StillGlyph.BIOMETRIC,
                    onClick = onUnsealClick,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Encrypted on this device",
                    color = colors.inkTertiary,
                    style = MonoTabularStyle,
                    fontSize = 10.sp
                )
            }
        }
    }
}
