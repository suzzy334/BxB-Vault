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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.bxb.blackbox.ui.still.StillSecureKeypad
import com.bxb.blackbox.ui.still.StillSurfaceCard
import com.bxb.blackbox.ui.viewmodel.AuthUiState
import com.bxb.blackbox.ui.viewmodel.SessionUiState
import com.bxb.core.cards.PassphraseGenerator
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricHardwareStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Minimal Luxury cinematic B×B vault-seal opening sequence:
 * Concentric mechanical iris rings align, central obsidian monolith tilts upright with specular
 * champagne-terracotta sheen sweep, and tracked ivory wordmark rises cleanly.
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

                    // Expanding luxury hairline acoustic wave on seal lock
                    if (pulse > 0f && pulse < 1f) {
                        drawCircle(
                            color = colors.accent.copy(alpha = (1f - pulse) * 0.35f),
                            radius = rOuter * (0.72f + pulse * 0.45f),
                            center = c,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }

                    // Outer ivory ring & 24 precision Swiss chronograph ticks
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

                    // Counter-rotating champagne terracotta calibration arcs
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

                // 3D spring-tilting NeoPOP obsidian vault monolith with diagonal sheen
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

@Composable
fun OnboardingScreen(
    sessionState: SessionUiState,
    authState: AuthUiState,
    onGeneratePassphrase: () -> String,
    onSetupComplete: (FragmentActivity, CharArray, CharArray, AuthSecurityMode, Boolean) -> Unit,
    onConfirmRecoverySaved: () -> Unit,
    onEmergencyWipeReset: () -> Unit,
    onCopyRecoveryCode: (String) -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as FragmentActivity
    var step by remember { mutableIntStateOf(0) }
    var pinInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    val bioReady = sessionState.biometricStatus == BiometricHardwareStatus.Ready
    var maximumModeSelected by remember(bioReady) { mutableStateOf(bioReady) }
    var enableBiometrics by remember(bioReady) { mutableStateOf(bioReady) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showAirgapSheet by remember { mutableStateOf(false) }

    if (showAirgapSheet) {
        LocalOnlyVerificationSheet(
            hasInternetPermission = sessionState.tamperReport.hasInternetPermissionInManifest,
            hasTamperWarning = sessionState.tamperReport.hasAnyRisk,
            onDismiss = { showAirgapSheet = false }
        )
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
                text = "BxB (Blackbox) operates 100% offline. Keep this offline recovery code in a physical ledger or safe location.",
                color = colors.inkSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            StillSurfaceCard(backgroundColor = colors.accentSoft, borderColor = colors.accent, extruded = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ONE-TIME RECOVERY CODE", color = colors.accent, style = MonoTabularStyle, fontSize = 10.sp)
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
            repeat(4) { i ->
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
                Spacer(Modifier.height(6.dp))
                StillSurfaceCard(padding = 20.dp, extruded = true) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StillIcon(glyph = StillGlyph.VAULT, contentDescription = null, size = 32.dp, filled = true, tint = colors.accent)
                        Text(
                            text = "Your Identity.\nSealed. Local. Yours.",
                            color = colors.ink,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 32.sp
                        )
                        Text(
                            text = "Offline encrypted vault for cards, IDs, tickets, folios, vehicle records, seeds, files, and lossless media.",
                            color = colors.inkSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
                StillSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FeatureFact("0 KB Network Usage", "No INTERNET, Wi-Fi, or telemetry permissions.")
                        HorizontalDivider(color = colors.border)
                        FeatureFact("Hardware Encryption", "AES-256-GCM + SQLCipher + Argon2id locally.")
                        HorizontalDivider(color = colors.border)
                        FeatureFact("Cards-Only PIN Lock", "Cards lock behind an extra 4-digit room PIN.")
                    }
                }
                StillPrimaryButton(text = "Continue", onClick = { step = 1 })
            }

            1 -> {
                Text("10 Archival Sections", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Everything lives inside calm archival folders — offline BIN detection, 4-corner scanner, and QR transfer.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp
                )
                StillSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FeatureFact("Cards & Quick Pay", "Offline 3-layer BIN lookup, NFC chip read, OCR & 15s clipboard burn.")
                        HorizontalDivider(color = colors.border)
                        FeatureFact("IDs, Tickets & Folios", "Instant boarding pass brightness lock, medical folios & Aadhaar checks.")
                        HorizontalDivider(color = colors.border)
                        FeatureFact("Files & Lossless Media", "Byte-for-byte original photos, PDF reader, and chunked video playback.")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StillSecondaryButton("Back", onClick = { step = 0 }, modifier = Modifier.weight(1f))
                    StillPrimaryButton("Set Gate 1 PIN", onClick = { step = 2 }, modifier = Modifier.weight(1f))
                }
            }

            2 -> {
                Text("Step 1 · Opening PIN", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "6-digit fast entry PIN.",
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
                            filled = pinInput.length,
                            errorTrigger = authState.pinErrorTrigger,
                            isError = false
                        )
                        StillSecureKeypad(
                            onDigit = { ch -> if (pinInput.length < 6) pinInput += ch },
                            onBackspace = { if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1) },
                            onClearAll = { pinInput = "" }
                        )
                    }
                }
                if (localError != null) {
                    Text(localError!!, color = colors.crimson, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StillSecondaryButton("Back", onClick = { step = 1 }, modifier = Modifier.weight(1f))
                    StillPrimaryButton(
                        text = "Next · Seal Password",
                        enabled = pinInput.length == 6,
                        onClick = {
                            localError = null
                            step = 3
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            3 -> {
                Text("Step 2 · Vault Seal Password", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Derives your local Vault Master Key.",
                    color = colors.inkSecondary,
                    fontSize = 13.sp
                )

                val strengthScore = remember(passwordInput) { PassphraseGenerator.evaluateStrengthScore(passwordInput) }

                StillSurfaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it; localError = null },
                            label = { Text("Vault Password (min 8 chars)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Strength: $strengthScore%",
                                style = MonoTabularStyle,
                                color = if (strengthScore >= 60) colors.sage else colors.accent,
                                fontSize = 11.sp
                            )
                            Text(
                                text = "Suggest Passphrase",
                                color = colors.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    val generated = onGeneratePassphrase()
                                    passwordInput = generated
                                    confirmPasswordInput = generated
                                }
                            )
                        }
                        OutlinedTextField(
                            value = confirmPasswordInput,
                            onValueChange = { confirmPasswordInput = it; localError = null },
                            label = { Text("Confirm Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )

                        HorizontalDivider(color = colors.border)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Class 3 Biometrics", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = when (sessionState.biometricStatus) {
                                        BiometricHardwareStatus.Ready -> "Hardware fingerprint ready"
                                        BiometricHardwareStatus.NoneEnrolled -> "No strong biometrics enrolled"
                                        BiometricHardwareStatus.Unavailable -> "Biometric sensor unavailable"
                                    },
                                    color = colors.inkSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            StillDetentToggle(
                                checked = enableBiometrics && bioReady,
                                onCheckedChange = { if (bioReady) enableBiometrics = it }
                            )
                        }

                        if (bioReady && enableBiometrics) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.bgSubtle)
                                    .border(1.dp, if (maximumModeSelected) colors.accent else colors.border, RoundedCornerShape(10.dp))
                                    .clickable { maximumModeSelected = !maximumModeSelected }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (maximumModeSelected) "Maximum Mode (Dual-Factor · Default)" else "Standard Mode (Either Factor)",
                                        color = colors.ink,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (maximumModeSelected) {
                                            "Requires BOTH registered fingerprint + Vault Password."
                                        } else {
                                            "Unlocks with Vault Password OR registered biometric."
                                        },
                                        color = colors.inkSecondary,
                                        fontSize = 11.sp
                                    )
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
                    StillSecondaryButton("Back", onClick = { step = 2 }, modifier = Modifier.weight(1f))
                    StillPrimaryButton(
                        text = if (authState.isBusy) "Calibrating..." else "Create Vault",
                        enabled = !authState.isBusy,
                        accentFill = true,
                        onClick = {
                            if (passwordInput.length < 8) {
                                localError = "Use at least 8 characters for Vault Password."
                                return@StillPrimaryButton
                            }
                            if (passwordInput != confirmPasswordInput) {
                                localError = "Vault passwords do not match."
                                return@StillPrimaryButton
                            }
                            val pinChars = pinInput.toCharArray()
                            val pwChars = passwordInput.toCharArray()
                            pinInput = ""
                            passwordInput = ""
                            confirmPasswordInput = ""
                            val mode = if (maximumModeSelected && enableBiometrics && bioReady) {
                                AuthSecurityMode.MAXIMUM
                            } else {
                                AuthSecurityMode.STANDARD
                            }
                            onSetupComplete(activity, pinChars, pwChars, mode, enableBiometrics && bioReady)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FeatureFact(title: String, subtitle: String) {
    val colors = LocalStillColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = colors.inkSecondary, fontSize = 12.sp)
    }
}

@Composable
fun Gate1PinScreen(
    sessionState: SessionUiState,
    authState: AuthUiState,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit
) {
    val colors = LocalStillColors.current
    var showAirgapSheet by remember { mutableStateOf(false) }

    if (showAirgapSheet) {
        LocalOnlyVerificationSheet(
            hasInternetPermission = sessionState.tamperReport.hasInternetPermissionInManifest,
            hasTamperWarning = sessionState.tamperReport.hasAnyRisk,
            onDismiss = { showAirgapSheet = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StillSurfaceCard(padding = 14.dp, cornerRadius = 16.dp, extruded = true) {
                StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = null, size = 24.dp, filled = true, tint = colors.ink)
            }
            Text("Unseal vault", color = colors.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                text = if (authState.lockoutRemainingSeconds > 0L) {
                    "Security cooldown · ${authState.lockoutRemainingSeconds}s"
                } else {
                    "6-digit opening PIN"
                },
                color = if (authState.lockoutRemainingSeconds > 0L) colors.crimson else colors.inkSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(4.dp))
            StillPinDotsRow(
                length = 6,
                filled = authState.gate1PinInput.length,
                errorTrigger = authState.pinErrorTrigger,
                isError = authState.gateErrorMessage != null
            )
            if (authState.gateErrorMessage != null) {
                Text(
                    text = authState.gateErrorMessage,
                    color = colors.crimson,
                    fontSize = 12.sp
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StillSecureKeypad(
                onDigit = onDigit,
                onBackspace = onBackspace,
                onClearAll = onClear
            )
            Text(
                text = "BIOMETRIC READY AT GATE 2",
                color = colors.inkTertiary,
                style = MonoTabularStyle,
                fontSize = 9.sp,
                letterSpacing = 0.7.sp
            )
        }
    }
}

@Composable
fun Gate2VaultAuthScreen(
    sessionState: SessionUiState,
    authState: AuthUiState,
    onTriggerBiometric: (FragmentActivity) -> Unit,
    onSubmitPassword: (CharArray) -> Unit,
    onOpenRecoveryDialog: (Boolean) -> Unit,
    onSubmitRecoveryCode: (CharArray) -> Unit
) {
    val colors = LocalStillColors.current
    val activity = LocalActivity.current as FragmentActivity
    var passwordInput by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }

    LaunchedEffect(sessionState.biometricEnabled, authState.awaitingPasswordAfterBiometric) {
        if (sessionState.biometricEnabled &&
            !authState.awaitingPasswordAfterBiometric &&
            !authState.bioInvalidatedRecoveryPrompt &&
            authState.lockoutRemainingSeconds == 0L
        ) {
            onTriggerBiometric(activity)
        }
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
                    Text("Recover Vault", color = colors.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { onOpenRecoveryDialog(false) }) {
                    Text("Cancel", color = colors.inkSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BxBMarkBadge()
            Text(
                text = if (sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM) "2-FACTOR SEAL" else "STANDARD SEAL",
                color = colors.accent,
                style = MonoTabularStyle,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        StillSurfaceCard(padding = 20.dp, extruded = true) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = if (authState.awaitingPasswordAfterBiometric) {
                        "Enter Vault Password"
                    } else if (sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                        "Fingerprint Verified Check"
                    } else {
                        "Unseal Vault Password"
                    },
                    color = colors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (authState.awaitingPasswordAfterBiometric) {
                        "Hardware fingerprint confirmed. Enter your Vault Password."
                    } else if (sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM && sessionState.biometricEnabled) {
                        "Step 1 of 2 · Confirm registered Class 3 biometric."
                    } else {
                        "Unlock with Vault Password or registered fingerprint."
                    },
                    color = colors.inkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                if (sessionState.biometricEnabled && !authState.awaitingPasswordAfterBiometric) {
                    StillPrimaryButton(
                        text = "Verify Biometric",
                        glyph = StillGlyph.BIOMETRIC,
                        accentFill = sessionState.authSecurityMode == AuthSecurityMode.MAXIMUM,
                        enabled = !authState.isBusy && authState.lockoutRemainingSeconds == 0L,
                        onClick = { onTriggerBiometric(activity) }
                    )
                }

                if (sessionState.authSecurityMode != AuthSecurityMode.MAXIMUM || authState.awaitingPasswordAfterBiometric) {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Vault Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    StillPrimaryButton(
                        text = if (authState.isBusy) "Deriving Key..." else "Unseal Vault",
                        enabled = passwordInput.isNotEmpty() && !authState.isBusy && authState.lockoutRemainingSeconds == 0L,
                        onClick = {
                            val chars = passwordInput.toCharArray()
                            passwordInput = ""
                            onSubmitPassword(chars)
                        }
                    )
                }

                if (authState.lockoutRemainingSeconds > 0L) {
                    Text(
                        text = "Too many attempts. Wait ${authState.lockoutRemainingSeconds}s.",
                        color = colors.crimson,
                        fontSize = 12.sp
                    )
                } else if (authState.gateErrorMessage != null) {
                    Text(authState.gateErrorMessage, color = colors.crimson, fontSize = 12.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (authState.bioInvalidatedRecoveryPrompt) {
                    "Biometric changed? Unlock with Recovery Code →"
                } else {
                    "Use Emergency Recovery Code"
                },
                color = if (authState.bioInvalidatedRecoveryPrompt) colors.accent else colors.inkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable { onOpenRecoveryDialog(true) }
            )
        }
    }
}
