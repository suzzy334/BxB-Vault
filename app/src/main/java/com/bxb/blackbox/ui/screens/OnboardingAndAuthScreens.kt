package com.bxb.blackbox.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.bxb.blackbox.ui.still.BxBMarkBadge
import com.bxb.blackbox.ui.still.LocalOnlyVerificationSheet
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillDetentToggle
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillGraduatedFrictionButton
import com.bxb.blackbox.ui.still.StillIcon
import com.bxb.blackbox.ui.still.StillLocalOnlyPill
import com.bxb.blackbox.ui.still.StillMotion
import com.bxb.blackbox.ui.still.StillPinDotsRow
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.still.StillSecondaryButton
import com.bxb.blackbox.ui.still.StillSecretOutlinedField
import com.bxb.blackbox.ui.still.StillSecureKeypad
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.blackbox.ui.viewmodel.AuthUiState
import com.bxb.blackbox.ui.viewmodel.SessionUiState
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricHardwareStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Minimal Luxury opening seal sequence (data-free per A5/A12).
 * Full AN-01 Stamp-Forge + AN-02 Opening Seal land in step V2.
 */
@Composable
fun OpeningSealScreen(
    onFinished: () -> Unit
) {
    val colors = LocalStillColors.current
    val density = LocalDensity.current.density
    val dialProgress = remember { Animatable(0f) }
    val monolithPop = remember { Animatable(0f) }
    val sheenSweep = remember { Animatable(-0.5f) }
    val irisPulse = remember { Animatable(0f) }
    val textReveal = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch {
            dialProgress.animateTo(1f, tween(durationMillis = 880, easing = StillMotion.CinematicEase))
        }
        delay(140L)
        launch {
            monolithPop.animateTo(1f, animationSpec = StillMotion.cardFanSpring())
        }
        delay(220L)
        launch {
            sheenSweep.animateTo(1.6f, tween(durationMillis = 780, easing = StillMotion.CinematicEase))
        }
        delay(180L)
        launch {
            irisPulse.animateTo(1f, tween(durationMillis = 680, easing = StillMotion.CinematicEase))
        }
        launch {
            textReveal.animateTo(1f, tween(durationMillis = 520, easing = StillMotion.CinematicEase))
        }
        delay(980L)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StillLocalOnlyPill(onClick = {})
            Text(
                text = "Skip",
                color = colors.inkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onFinished)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            Box(
                modifier = Modifier.size(196.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val p = dialProgress.value
                    val pulse = irisPulse.value
                    val c = center
                    val rOuter = size.minDimension * 0.45f
                    val rMid = size.minDimension * 0.37f

                    if (pulse > 0f && pulse < 1f) {
                        drawCircle(
                            color = colors.accent.copy(alpha = (1f - pulse) * 0.35f),
                            radius = rOuter * (0.72f + pulse * 0.45f),
                            center = c,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }

                    drawCircle(
                        color = colors.borderStrong.copy(alpha = 0.65f * p),
                        radius = rOuter,
                        center = c,
                        style = Stroke(width = 1.dp.toPx())
                    )

                    rotate(degrees = (1f - p) * -42f, pivot = c) {
                        for (i in 0 until 24) {
                            val angle = Math.toRadians((i * 15).toDouble())
                            val major = i % 6 == 0
                            val len = if (major) 9.dp.toPx() else 4.dp.toPx()
                            val start = Offset(
                                (c.x + (rOuter - len) * cos(angle)).toFloat(),
                                (c.y + (rOuter - len) * sin(angle)).toFloat()
                            )
                            val end = Offset(
                                (c.x + rOuter * cos(angle)).toFloat(),
                                (c.y + rOuter * sin(angle)).toFloat()
                            )
                            drawLine(
                                color = (if (major) colors.accent else colors.inkTertiary).copy(alpha = p),
                                start = start,
                                end = end,
                                strokeWidth = if (major) 1.8.dp.toPx() else 1.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    drawArc(
                        color = colors.accent.copy(alpha = p),
                        startAngle = -90f + p * 45f,
                        sweepAngle = 140f * p,
                        useCenter = false,
                        topLeft = Offset(c.x - rMid, c.y - rMid),
                        size = Size(rMid * 2f, rMid * 2f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = colors.ink.copy(alpha = 0.72f * p),
                        startAngle = 90f + p * 45f,
                        sweepAngle = 140f * p,
                        useCenter = false,
                        topLeft = Offset(c.x - rMid, c.y - rMid),
                        size = Size(rMid * 2f, rMid * 2f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                val m = monolithPop.value.coerceAtLeast(0.01f)
                val sx = sheenSweep.value
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .graphicsLayer {
                            val s = 0.72f + 0.28f * m
                            scaleX = s
                            scaleY = s
                            alpha = m.coerceIn(0f, 1f)
                            rotationX = (1f - m) * 24f
                            cameraDistance = 12f * density
                        }
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF070809))
                        .padding(bottom = 3.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.ink)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width * sx
                        val span = size.width * 0.55f
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(Color.Transparent, colors.accent.copy(alpha = 0.28f), Color.White.copy(alpha = 0.14f), Color.Transparent),
                                start = Offset(w - span, 0f),
                                end = Offset(w + span, size.height)
                            )
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("B", color = Color(0xFFF8F6F1), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("×", color = colors.accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("B", color = Color(0xFFF8F6F1), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Column(
                modifier = Modifier.graphicsLayer {
                    val tr = textReveal.value
                    alpha = tr.coerceIn(0f, 1f)
                    translationY = (1f - tr) * 14f * density
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "BXB VAULT",
                    color = colors.ink,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 4.5.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "Sealed locally. Only yours.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Text(
            text = "OFFLINE ENCLAVE · ZERO NETWORK PERMISSION",
            color = colors.inkTertiary,
            style = MonoTabularStyle,
            fontSize = 9.sp,
            letterSpacing = 0.9.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { alpha = textReveal.value.coerceIn(0f, 1f) }
        )
    }
}

/**
 * A17 Onboarding: 6-digit PIN setup -> Confirm PIN -> Biometric & Lock Mode (Fast / Strict) -> Recovery Code.
 * Zero Vault Password fields.
 */
@Composable
fun OnboardingScreen(
    sessionState: SessionUiState,
    authState: AuthUiState,
    onSetupComplete: (FragmentActivity?, CharArray, AuthSecurityMode, Boolean) -> Unit,
    onConfirmRecoverySaved: () -> Unit,
    onEmergencyWipeReset: () -> Unit,
    onCopyRecoveryCode: (String) -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as? FragmentActivity
    var step by remember { mutableIntStateOf(0) } // 0 = create PIN, 1 = confirm PIN, 2 = biometric/mode
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var mismatchTrigger by remember { mutableIntStateOf(0) }
    val bioReady = sessionState.biometricStatus == BiometricHardwareStatus.Ready
    var enableBiometrics by remember(bioReady) { mutableStateOf(bioReady) }
    var strictModeSelected by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showAirgapSheet by remember { mutableStateOf(false) }

    if (showAirgapSheet) {
        LocalOnlyVerificationSheet(onDismiss = { showAirgapSheet = false })
    }

    if (authState.pendingOnboardingRecoveryAck && authState.onboardingGeneratedRecoveryCode != null) {
        val code = authState.onboardingGeneratedRecoveryCode
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .safeDrawingPadding()
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BxBMarkBadge()
                StillLocalOnlyPill(onClick = { showAirgapSheet = true })
            }
            Text(
                text = "Save Your Recovery Key",
                color = colors.ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "BxB operates 100% offline. Keep this 20-character Recovery Code offline in case you forget your PIN or change phone biometrics.",
                color = colors.inkSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            StillSurfaceCard(backgroundColor = colors.accentSoft, borderColor = colors.accent, extruded = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SLOT R · OFFLINE RECOVERY CODE", color = colors.accentText, style = MonoTabularStyle, fontSize = 10.sp)
                    Text(
                        text = code,
                        color = colors.ink,
                        style = MonoTabularStyle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    StillSecondaryButton(
                        text = "Copy Temporarily (15s burn)",
                        glyph = StillGlyph.COPY,
                        onClick = { onCopyRecoveryCode(code) }
                    )
                }
            }
            StillPrimaryButton(
                text = "I Saved My Key · Enter BxB",
                glyph = StillGlyph.LOCK_DETENT,
                accentFill = true,
                onClick = onConfirmRecoverySaved
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(horizontal = 22.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    text = "BXB Vault",
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StillLocalOnlyPill(onClick = { showAirgapSheet = true }, compact = true)
        }

        if (sessionState.metadataCorrupted) {
            StillSurfaceCard(backgroundColor = colors.crimsonSoft, borderColor = colors.crimson) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Keystore Reset Required", color = colors.crimson, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = "Android Keystore cannot unwrap previous local metadata. Initialize a clean vault below.",
                        color = colors.inkSecondary,
                        fontSize = 12.sp
                    )
                    StillGraduatedFrictionButton(
                        idleLabel = "Hold to Reset Local Keystore",
                        completedLabel = "Reset Complete",
                        onConfirmed = onEmergencyWipeReset
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            repeat(3) { i ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (i <= step) colors.accent else colors.border)
                )
            }
        }

        when (step) {
            0 -> {
                Text("Step 1 · Create 6-Digit PIN", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Bound to device Keystore hardware. Encrypted on this device.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp
                )
                StillSurfaceCard {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StillPinDotsRow(
                            length = 6,
                            filled = firstPin.length,
                            errorTrigger = mismatchTrigger,
                            isError = localError != null
                        )
                        StillSecureKeypad(
                            onDigit = { ch ->
                                if (firstPin.length < 6) {
                                    val next = firstPin + ch
                                    firstPin = next
                                    localError = null
                                    if (next.length == 6) {
                                        step = 1
                                    }
                                }
                            },
                            onBackspace = { if (firstPin.isNotEmpty()) firstPin = firstPin.dropLast(1) },
                            onClearAll = { firstPin = "" }
                        )
                    }
                }
                if (localError != null) {
                    Text(localError!!, color = colors.crimson, fontSize = 12.sp)
                }
            }

            1 -> {
                Text("Step 2 · Confirm 6-Digit PIN", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Re-enter your 6-digit vault PIN to verify.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp
                )
                StillSurfaceCard {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        StillPinDotsRow(
                            length = 6,
                            filled = confirmPin.length,
                            errorTrigger = mismatchTrigger,
                            isError = localError != null
                        )
                        StillSecureKeypad(
                            onDigit = { ch ->
                                if (confirmPin.length < 6) {
                                    val next = confirmPin + ch
                                    confirmPin = next
                                    localError = null
                                    if (next.length == 6) {
                                        if (next == firstPin) {
                                            step = 2
                                        } else {
                                            mismatchTrigger++
                                            confirmPin = ""
                                            localError = "PINs did not match. Try again."
                                        }
                                    }
                                }
                            },
                            onBackspace = { if (confirmPin.isNotEmpty()) confirmPin = confirmPin.dropLast(1) },
                            onClearAll = { confirmPin = "" }
                        )
                    }
                }
                if (localError != null) {
                    Text(localError!!, color = colors.crimson, fontSize = 12.sp)
                }
                StillSecondaryButton(
                    text = "Change First PIN",
                    onClick = {
                        firstPin = ""
                        confirmPin = ""
                        localError = null
                        step = 0
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            else -> {
                Text("Step 3 · Biometric Seal", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "BxB uses Android Class 3 biometrics to guard Slot B and never stores raw fingerprints.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp
                )

                StillSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Class 3 Biometric", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = when (sessionState.biometricStatus) {
                                        BiometricHardwareStatus.Ready -> "Invalidates automatically if new device fingerprints are enrolled"
                                        BiometricHardwareStatus.NoneEnrolled -> "No strong biometric enrolled in OS Settings"
                                        BiometricHardwareStatus.Unavailable -> "Biometric hardware unavailable"
                                    },
                                    color = colors.inkSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            StillDetentToggle(
                                checked = enableBiometrics && bioReady,
                                onCheckedChange = {
                                    if (bioReady) {
                                        enableBiometrics = it
                                        if (!it) strictModeSelected = false
                                    }
                                }
                            )
                        }

                        if (bioReady && enableBiometrics) {
                            HorizontalDivider(color = colors.border)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.bgSubtle)
                                    .border(1.dp, if (!strictModeSelected) colors.accent else colors.border, RoundedCornerShape(10.dp))
                                    .clickable { strictModeSelected = false }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Fast Mode (Default)", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Unlock with 6-digit PIN OR Class 3 biometric.", color = colors.inkSecondary, fontSize = 11.sp)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.bgSubtle)
                                    .border(1.dp, if (strictModeSelected) colors.accent else colors.border, RoundedCornerShape(10.dp))
                                    .clickable { strictModeSelected = true }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Strict Mode", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Requires BOTH 6-digit PIN and Class 3 biometric.", color = colors.inkSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                val err = localError ?: authState.gateErrorMessage
                if (err != null) {
                    Text(err, color = colors.crimson, fontSize = 12.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StillSecondaryButton("Back", onClick = { confirmPin = ""; step = 1 }, modifier = Modifier.weight(1f))
                    StillPrimaryButton(
                        text = if (authState.isBusy) "Calibrating..." else "Create Vault",
                        enabled = !authState.isBusy,
                        accentFill = true,
                        onClick = {
                            val pinChars = firstPin.toCharArray()
                            firstPin = ""
                            confirmPin = ""
                            val mode = if (strictModeSelected && enableBiometrics && bioReady) {
                                AuthSecurityMode.MAXIMUM
                            } else {
                                AuthSecurityMode.STANDARD
                            }
                            onSetupComplete(activity, pinChars, mode, enableBiometrics && bioReady)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * A17 Unified Login Screen: 6-digit PIN keypad (plunk keys + AN-04 dots) + Class 3 Biometric button only.
 */
@Composable
fun PinLoginScreen(
    sessionState: SessionUiState,
    authState: AuthUiState,
    onDigit: (Char, FragmentActivity?) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onTriggerBiometric: (FragmentActivity?) -> Unit,
    onOpenRecoveryDialog: (Boolean) -> Unit,
    onSubmitRecoveryCode: (CharArray) -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as? FragmentActivity
    var showAirgapSheet by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var autoBioTriggered by remember { mutableStateOf(false) }

    val bioCanTrigger = sessionState.biometricEnabled &&
        !sessionState.biometricInvalidated &&
        !authState.bioInvalidatedPrompt &&
        !authState.awaitingPinAfterBiometric &&
        authState.lockoutRemainingSeconds == 0L

    LaunchedEffect(bioCanTrigger, sessionState.authSecurityMode, authState.awaitingBiometricSecondFactor) {
        if (bioCanTrigger && (!autoBioTriggered || authState.awaitingBiometricSecondFactor)) {
            autoBioTriggered = true
            onTriggerBiometric(activity)
        }
    }

    if (showAirgapSheet) {
        LocalOnlyVerificationSheet(onDismiss = { showAirgapSheet = false })
    }

    if (authState.recoveryDialogVisible) {
        AlertDialog(
            onDismissRequest = { onOpenRecoveryDialog(false) },
            containerColor = colors.surface,
            title = { Text("Emergency Recovery Code", color = colors.ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your 20-character offline Recovery Code to unwrap the Vault Master Key.",
                        color = colors.inkSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = { recoveryInput = it.uppercase() },
                        label = { Text("Recovery Code (XXXX-XXXX-...)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chars = recoveryInput.trim().toCharArray()
                        recoveryInput = ""
                        onSubmitRecoveryCode(chars)
                    }
                ) {
                    Text("Recover Vault", color = colors.accentText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { onOpenRecoveryDialog(false) }) {
                    Text("Cancel", color = colors.inkSecondary)
                }
            }
        )
    }

    val modeLabel = if (sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM) {
        "STRICT · PIN + BIOMETRIC"
    } else {
        "FAST · PIN OR BIOMETRIC"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BxBMarkBadge()
            StillLocalOnlyPill(
                riskAlert = sessionState.tamperReport.hasAnyRisk,
                onClick = { showAirgapSheet = true }
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StillSurfaceCard(padding = 14.dp, cornerRadius = 16.dp, extruded = true) {
                StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = null, size = 24.dp, filled = true, tint = colors.ink)
            }
            Text(
                text = when {
                    authState.awaitingPinAfterBiometric -> "Biometric verified · Enter PIN"
                    authState.awaitingBiometricSecondFactor -> "PIN verified · Confirm biometric"
                    else -> "Unseal vault"
                },
                color = colors.ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = modeLabel,
                color = colors.accentText,
                style = MonoTabularStyle,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp
            )

            Spacer(Modifier.height(4.dp))

            Box(modifier = Modifier.testTag("pinDotsRow")) {
                StillPinDotsRow(
                    length = 6,
                    filled = authState.pinInput.length,
                    errorTrigger = authState.pinErrorTrigger,
                    isError = authState.gateErrorMessage != null,
                    isSuccess = authState.pinSuccess
                )
            }

            if (authState.lockoutRemainingSeconds > 0L) {
                val total = authState.lockoutTotalSeconds.coerceAtLeast(1L)
                val fraction = (authState.lockoutRemainingSeconds.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(0.72f)
                ) {
                    Text(
                        text = "Cooldown · ${authState.lockoutRemainingSeconds}s",
                        color = colors.crimson,
                        style = MonoTabularStyle,
                        fontSize = 11.sp
                    )
                    // AN-04 thin terracotta lockout countdown line
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.bgSubtle)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(3.dp)
                                .background(colors.accent)
                        )
                    }
                }
            } else if (authState.gateErrorMessage != null) {
                Text(
                    text = authState.gateErrorMessage,
                    color = colors.crimson,
                    fontSize = 12.sp
                )
            } else if (sessionState.biometricInvalidated || authState.bioInvalidatedPrompt) {
                Text(
                    text = if (sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                        "Biometrics changed · Use Recovery Code"
                    } else {
                        "Biometrics changed · Enter PIN then re-enroll"
                    },
                    color = colors.accentText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (sessionState.biometricEnabled && !sessionState.biometricInvalidated && !authState.awaitingPinAfterBiometric) {
                StillSecondaryButton(
                    text = if (authState.awaitingBiometricSecondFactor) "Tap to Verify Biometric" else "Unlock with Biometric",
                    glyph = StillGlyph.BIOMETRIC,
                    enabled = !authState.isBusy && authState.lockoutRemainingSeconds == 0L,
                    onClick = { onTriggerBiometric(activity) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            StillSecureKeypad(
                onDigit = { ch -> onDigit(ch, activity) },
                onBackspace = onBackspace,
                enabled = !authState.isBusy && authState.lockoutRemainingSeconds == 0L,
                onClearAll = if (!bioCanTrigger) onClear else null,
                onBiometricShortcut = if (bioCanTrigger) ({ onTriggerBiometric(activity) }) else null
            )

            Text(
                text = if (authState.bioInvalidatedPrompt || sessionState.biometricInvalidated) {
                    "Use Emergency Recovery Code →"
                } else {
                    "Use Emergency Recovery Code"
                },
                color = if (authState.bioInvalidatedPrompt || sessionState.biometricInvalidated) colors.accentText else colors.inkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenRecoveryDialog(true) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * One-time migration screen shown ONLY if a legacy pre-V1 password-based test vault exists.
 */
@Composable
fun LegacyVaultMigrationScreen(
    sessionState: SessionUiState,
    authState: AuthUiState,
    onMigrate: (FragmentActivity?, CharArray, CharArray, AuthSecurityMode, Boolean) -> Unit,
    onResetVault: () -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as? FragmentActivity
    var oldPassword by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    val bioReady = sessionState.biometricStatus == BiometricHardwareStatus.Ready
    var enableBio by remember(bioReady) { mutableStateOf(bioReady) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(22.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BxBMarkBadge()
        Text("Update Unlock to 6-Digit PIN", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text(
            text = "Vault Password login was replaced by hardware-bound 6-digit PIN + Biometric (A17). Unlock once with your previous password to keep all records, or reset the test vault.",
            color = colors.inkSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        StillSurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StillSecretOutlinedField(
                    value = oldPassword,
                    onValueChange = { oldPassword = it; localError = null },
                    label = "Previous Vault Password",
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { s -> newPin = s.filter { it.isDigit() }.take(6); localError = null },
                    label = { Text("New 6-digit Login PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { s -> confirmPin = s.filter { it.isDigit() }.take(6); localError = null },
                    label = { Text("Confirm 6-digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
                )
                if (bioReady) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Bind Class 3 Biometric", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        StillDetentToggle(checked = enableBio, onCheckedChange = { enableBio = it })
                    }
                }
            }
        }

        val err = localError ?: authState.gateErrorMessage
        if (err != null) {
            Text(err, color = colors.crimson, fontSize = 12.sp)
        }

        StillPrimaryButton(
            text = if (authState.isBusy) "Migrating Key Slots..." else "Migrate to 6-Digit PIN",
            accentFill = true,
            enabled = !authState.isBusy,
            onClick = {
                if (oldPassword.isEmpty()) {
                    localError = "Enter your previous password."
                    return@StillPrimaryButton
                }
                if (newPin.length != 6 || newPin != confirmPin) {
                    localError = "Enter matching 6-digit PINs."
                    return@StillPrimaryButton
                }
                val pwChars = oldPassword.toCharArray()
                val pinChars = newPin.toCharArray()
                oldPassword = ""
                newPin = ""
                confirmPin = ""
                onMigrate(activity, pwChars, pinChars, AuthSecurityMode.STANDARD, enableBio && bioReady)
            }
        )

        StillGraduatedFrictionButton(
            idleLabel = "Hold 0.85s to Reset Local Test Vault",
            completedLabel = "Vault Reset",
            onConfirmed = onResetVault
        )
    }
}
