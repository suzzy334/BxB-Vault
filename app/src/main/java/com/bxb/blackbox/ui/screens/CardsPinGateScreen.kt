package com.bxb.blackbox.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.ui.still.LocalOnlyVerificationSheet
import com.bxb.blackbox.ui.still.LocalStillColors
import com.bxb.blackbox.ui.still.MonoTabularStyle
import com.bxb.blackbox.ui.still.StillGlyph
import com.bxb.blackbox.ui.still.StillIcon
import com.bxb.blackbox.ui.still.StillLocalOnlyPill
import com.bxb.blackbox.ui.still.StillPinDotsRow
import com.bxb.blackbox.ui.still.StillSecureKeypad
import com.bxb.blackbox.ui.viewmodel.CardsPinGateMode
import com.bxb.blackbox.ui.viewmodel.CardsPinUiState
import com.bxb.blackbox.ui.viewmodel.SessionUiState

/**
 * Dedicated 6-digit Cards-Only Section PIN Gate (A10 + A17).
 * Gates entry exclusively to the Cards section while IDs, Tickets, Files, etc. stay one tap away.
 */
@Composable
fun CardsPinGateScreen(
    uiState: CardsPinUiState,
    sessionState: SessionUiState,
    onBack: () -> Unit,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit
) {
    val colors = LocalStillColors.current
    var showAirgapSheet by remember { mutableStateOf(false) }

    if (showAirgapSheet) {
        LocalOnlyVerificationSheet(onDismiss = { showAirgapSheet = false })
    }

    val headline = when (uiState.mode) {
        CardsPinGateMode.VERIFY -> "Cards PIN"
        CardsPinGateMode.LEGACY_UPGRADE_OLD_4 -> "Upgrade Cards PIN"
        CardsPinGateMode.CREATE_FIRST -> "Set 6-Digit Cards PIN"
        CardsPinGateMode.CONFIRM_NEW -> "Confirm Cards PIN"
    }

    val subtitle = when (uiState.mode) {
        CardsPinGateMode.LEGACY_UPGRADE_OLD_4 -> "Enter your previous 4-digit PIN once to upgrade"
        CardsPinGateMode.CREATE_FIRST -> "Must differ from your vault login PIN"
        CardsPinGateMode.CONFIRM_NEW -> "Re-enter 6-digit Cards PIN"
        CardsPinGateMode.VERIFY -> "Encrypted locally · Hardware bound"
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
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                StillIcon(glyph = StillGlyph.BACK_ARROW, contentDescription = "Back", size = 18.dp, tint = colors.ink)
            }
            StillLocalOnlyPill(
                riskAlert = sessionState.tamperReport.hasAnyRisk,
                onClick = { showAirgapSheet = true }
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(width = 128.dp, height = 74.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cw = size.width * 0.68f
                    val ch = size.height * 0.7f
                    rotate(-10f, pivot = center) {
                        drawRoundRect(
                            color = Color(0xFF1F3A2E),
                            topLeft = Offset(center.x - cw / 2f - 10f, center.y - ch / 2f),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(10.dp.toPx())
                        )
                    }
                    rotate(10f, pivot = center) {
                        drawRoundRect(
                            color = Color(0xFFB86B35),
                            topLeft = Offset(center.x - cw / 2f + 10f, center.y - ch / 2f),
                            size = Size(cw, ch),
                            cornerRadius = CornerRadius(10.dp.toPx())
                        )
                    }
                    drawRoundRect(
                        color = Color(0xFF1F2227),
                        topLeft = Offset(center.x - cw / 2f, center.y - ch / 2f + 4f),
                        size = Size(cw, ch),
                        cornerRadius = CornerRadius(10.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color(0xFFD5B77A),
                        topLeft = Offset(center.x - cw / 2f + 12f, center.y - ch / 2f + 16f),
                        size = Size(12.dp.toPx(), 9.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    StillIcon(glyph = StillGlyph.LOCK_DETENT, contentDescription = null, size = 14.dp, filled = true, tint = colors.accent)
                }
            }

            Text(
                text = headline,
                color = colors.ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = colors.inkSecondary,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(2.dp))

            StillPinDotsRow(
                length = uiState.requiredPinLength,
                filled = uiState.pinInput.length,
                errorTrigger = uiState.errorTrigger,
                isError = uiState.errorMessage != null,
                isSuccess = uiState.pinSuccess
            )

            val statusText = when {
                uiState.lockoutRemainingSeconds > 0L -> "Cooldown · ${uiState.lockoutRemainingSeconds}s"
                uiState.errorMessage != null -> uiState.errorMessage
                else -> null
            }
            if (statusText != null) {
                Text(
                    text = statusText,
                    color = colors.crimson,
                    style = MonoTabularStyle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Spacer(Modifier.height(14.dp))
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StillSecureKeypad(
                onDigit = onDigit,
                onBackspace = onBackspace,
                enabled = !uiState.isBusy && uiState.lockoutRemainingSeconds == 0L,
                onClearAll = onClear
            )
            Text(
                text = "6-DIGIT SECTION PIN · LOCAL ONLY",
                color = colors.inkTertiary,
                style = MonoTabularStyle,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp
            )
        }
    }
}
