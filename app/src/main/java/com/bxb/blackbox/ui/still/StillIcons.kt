package com.bxb.blackbox.ui.still

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class StillGlyph {
    VAULT,
    AIRGAP,
    CARDS,
    BIOMETRIC,
    HOLD_EYE,
    PASSKEY,
    DOC_FOLIO,
    LOCK_DETENT,
    BURN_TIMER,
    PRIVACY_VEIL,
    SECRET_NOTE,
    EXPORT_KEY,
    PAY_TAP,
    SETTINGS_DIAL,
    SCANNER_FRAME,
    NFC_WAVE,
    BACK_ARROW,
    PLUS,
    SEARCH,
    COPY,
    TRASH,
    CHECK,
    BACKSPACE,
    FLIP,
    KEYPAD_HIDE,
    TRANSFER_QR,
    QR_CODE,
    VEHICLE_CAR,
    EDUCATION_CAP,
    MEDIA_PLAY,
    BRIGHTNESS_MAX,
    CHEVRON_RIGHT,
    SHIELD_CHECK,
    ROTATE_CW
}

/**
 * Custom 24x24dp STILL geometric 1.75dp stroke iconography (replaces material-icons-extended).
 * Outlined = Available / Idle, Filled Accent = Active / Sealed.
 */
@Composable
fun StillIcon(
    glyph: StillGlyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    filled: Boolean = false,
    tint: Color = LocalStillColors.current.ink
) {
    val activeFill = tint.copy(alpha = 0.18f)
    Canvas(
        modifier = modifier
            .size(size)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
    ) {
        val u = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.75f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)

        when (glyph) {
            StillGlyph.VAULT -> {
                if (filled) {
                    drawRoundRect(activeFill, p(3.5f, 3.5f), Size(17f * u, 17f * u), CornerRadius(3f * u))
                }
                drawRoundRect(tint, p(3.5f, 3.5f), Size(17f * u, 17f * u), CornerRadius(3f * u), style = stroke)
                if (filled) {
                    drawCircle(tint, 3f * u, p(12f, 12f), style = Fill)
                } else {
                    drawCircle(tint, 3f * u, p(12f, 12f), style = stroke)
                }
                drawLine(tint, p(12f, 7f), p(12f, 9f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(12f, 15f), p(12f, 17f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(7f, 12f), p(9f, 12f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(15f, 12f), p(17f, 12f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.AIRGAP -> {
                drawArc(tint, 225f, 90f, false, p(4f, 6f), Size(16f * u, 12f * u), style = stroke)
                drawArc(tint, 225f, 90f, false, p(7.5f, 10f), Size(9f * u, 7f * u), style = stroke)
                drawCircle(tint, 2f * u, p(12f, 18f), style = if (filled) Fill else stroke)
                drawLine(tint, p(4f, 4f), p(20f, 20f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.CARDS -> {
                val topLine = Path().apply {
                    moveTo(5f * u, 7.5f * u)
                    lineTo(5f * u, 5.5f * u)
                    lineTo(19f * u, 5.5f * u)
                    lineTo(19f * u, 7.5f * u)
                }
                drawPath(topLine, tint, style = stroke)
                if (filled) {
                    drawRoundRect(activeFill, p(3f, 7.5f), Size(18f * u, 12.5f * u), CornerRadius(2.5f * u))
                }
                drawRoundRect(tint, p(3f, 7.5f), Size(18f * u, 12.5f * u), CornerRadius(2.5f * u), style = stroke)
                drawLine(tint, p(3f, 12f), p(21f, 12f), strokeWidth = 1.75f * u)
                drawLine(tint, p(7f, 16f), p(11f, 16f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.BIOMETRIC -> {
                if (filled) drawCircle(activeFill, 9f * u, p(12f, 12f))
                drawArc(tint, 195f, 150f, false, p(4f, 4f), Size(16f * u, 16f * u), style = stroke)
                drawArc(tint, 205f, 130f, false, p(7f, 7f), Size(10f * u, 12f * u), style = stroke)
                drawLine(tint, p(12f, 10f), p(12f, 17.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawArc(tint, 15f, 75f, false, p(10f, 9f), Size(6f * u, 10f * u), style = stroke)
            }

            StillGlyph.HOLD_EYE -> {
                val eye = Path().apply {
                    moveTo(2.5f * u, 12f * u)
                    cubicTo(6f * u, 6.5f * u, 18f * u, 6.5f * u, 21.5f * u, 12f * u)
                    cubicTo(18f * u, 17.5f * u, 6f * u, 17.5f * u, 2.5f * u, 12f * u)
                    close()
                }
                if (filled) drawPath(eye, activeFill)
                drawPath(eye, tint, style = stroke)
                drawCircle(tint, 2.5f * u, p(12f, 12f), style = if (filled) Fill else stroke)
            }

            StillGlyph.PASSKEY -> {
                if (filled) drawCircle(activeFill, 4f * u, p(8.5f, 12f))
                drawCircle(tint, 4f * u, p(8.5f, 12f), style = stroke)
                drawLine(tint, p(12.5f, 12f), p(20.5f, 12f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(17f, 12f), p(17f, 15.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(20.5f, 12f), p(20.5f, 14.8f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.DOC_FOLIO -> {
                val doc = Path().apply {
                    moveTo(6f * u, 3.5f * u)
                    lineTo(14f * u, 3.5f * u)
                    lineTo(18.5f * u, 8f * u)
                    lineTo(18.5f * u, 20f * u)
                    lineTo(5f * u, 20f * u)
                    lineTo(5f * u, 4.5f * u)
                    close()
                }
                if (filled) drawPath(doc, activeFill)
                drawPath(doc, tint, style = stroke)
                drawLine(tint, p(14f, 3.5f), p(14f, 8f), strokeWidth = 1.75f * u)
                drawLine(tint, p(14f, 8f), p(18.5f, 8f), strokeWidth = 1.75f * u)
                drawLine(tint, p(8.5f, 13f), p(15f, 13f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(8.5f, 16.5f), p(13f, 16.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.LOCK_DETENT -> {
                if (filled) {
                    drawRoundRect(activeFill, p(5f, 10.5f), Size(14f * u, 10f * u), CornerRadius(2f * u))
                }
                drawRoundRect(tint, p(5f, 10.5f), Size(14f * u, 10f * u), CornerRadius(2f * u), style = stroke)
                drawArc(tint, 180f, 180f, false, p(8.5f, 4f), Size(7f * u, 13f * u), style = stroke)
                drawLine(tint, p(12f, 14.5f), p(12f, 16.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.BURN_TIMER -> {
                if (filled) drawCircle(activeFill, 7.5f * u, p(12f, 13f))
                drawCircle(tint, 7.5f * u, p(12f, 13f), style = stroke)
                drawLine(tint, p(12f, 13f), p(12f, 9f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(12f, 13f), p(15f, 14.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(9.5f, 3f), p(14.5f, 3f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.PRIVACY_VEIL -> {
                if (filled) {
                    drawRoundRect(activeFill, p(3.5f, 4.5f), Size(17f * u, 15f * u), CornerRadius(2.5f * u))
                }
                drawRoundRect(tint, p(3.5f, 4.5f), Size(17f * u, 15f * u), CornerRadius(2.5f * u), style = stroke)
                drawLine(tint, p(3.5f, 9.5f), p(20.5f, 9.5f), strokeWidth = 1.75f * u)
                drawLine(tint, p(3.5f, 14.5f), p(20.5f, 14.5f), strokeWidth = 1.75f * u)
            }

            StillGlyph.SECRET_NOTE -> {
                if (filled) {
                    drawRoundRect(activeFill, p(4.5f, 3.5f), Size(15f * u, 17f * u), CornerRadius(2.5f * u))
                }
                drawRoundRect(tint, p(4.5f, 3.5f), Size(15f * u, 17f * u), CornerRadius(2.5f * u), style = stroke)
                drawLine(tint, p(8f, 8.5f), p(16f, 8.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(8f, 12.5f), p(16f, 12.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(8f, 16.5f), p(12f, 16.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.EXPORT_KEY -> {
                val tray = Path().apply {
                    moveTo(4.5f * u, 14f * u)
                    lineTo(4.5f * u, 19.5f * u)
                    lineTo(19.5f * u, 19.5f * u)
                    lineTo(19.5f * u, 14f * u)
                }
                drawPath(tray, tint, style = stroke)
                val arrow = Path().apply {
                    moveTo(8.5f * u, 8f * u)
                    lineTo(12f * u, 4.5f * u)
                    lineTo(15.5f * u, 8f * u)
                }
                drawPath(arrow, tint, style = stroke)
                drawLine(tint, p(12f, 4.5f), p(12f, 15f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.PAY_TAP -> {
                if (filled) drawRoundRect(activeFill, p(3f, 5f), Size(18f * u, 14f * u), CornerRadius(2.5f * u))
                drawRoundRect(tint, p(3f, 5f), Size(18f * u, 14f * u), CornerRadius(2.5f * u), style = stroke)
                drawArc(tint, -45f, 90f, false, p(11f, 8.5f), Size(6f * u, 7f * u), style = stroke)
                drawArc(tint, -45f, 90f, false, p(8.5f, 10f), Size(4f * u, 4f * u), style = stroke)
            }

            StillGlyph.SETTINGS_DIAL -> {
                drawLine(tint, p(4f, 7f), p(20f, 7f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(4f, 12f), p(20f, 12f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(4f, 17f), p(20f, 17f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawCircle(tint, 2f * u, p(9f, 7f), style = Fill)
                drawCircle(tint, 2f * u, p(15f, 12f), style = Fill)
                drawCircle(tint, 2f * u, p(10f, 17f), style = Fill)
            }

            StillGlyph.SCANNER_FRAME -> {
                val len = 5f
                val tl = Path().apply { moveTo(4f * u, (4f + len) * u); lineTo(4f * u, 4f * u); lineTo((4f + len) * u, 4f * u) }
                val tr = Path().apply { moveTo((20f - len) * u, 4f * u); lineTo(20f * u, 4f * u); lineTo(20f * u, (4f + len) * u) }
                val br = Path().apply { moveTo(20f * u, (20f - len) * u); lineTo(20f * u, 20f * u); lineTo((20f - len) * u, 20f * u) }
                val bl = Path().apply { moveTo((4f + len) * u, 20f * u); lineTo(4f * u, 20f * u); lineTo(4f * u, (20f - len) * u) }
                listOf(tl, tr, br, bl).forEach { drawPath(it, tint, style = stroke) }
                drawLine(tint, p(6f, 12f), p(18f, 12f), strokeWidth = 1.5f * u, cap = StrokeCap.Round)
            }

            StillGlyph.NFC_WAVE -> {
                drawCircle(tint, 1.5f * u, p(6f, 12f), style = Fill)
                drawArc(tint, -50f, 100f, false, p(5f, 8.5f), Size(7f * u, 7f * u), style = stroke)
                drawArc(tint, -55f, 110f, false, p(6.5f, 6f), Size(11f * u, 12f * u), style = stroke)
                drawArc(tint, -60f, 120f, false, p(8f, 3.5f), Size(14f * u, 17f * u), style = stroke)
            }

            StillGlyph.BACK_ARROW -> {
                drawLine(tint, p(19f, 12f), p(5f, 12f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                val head = Path().apply {
                    moveTo(11f * u, 6f * u)
                    lineTo(5f * u, 12f * u)
                    lineTo(11f * u, 18f * u)
                }
                drawPath(head, tint, style = stroke)
            }

            StillGlyph.PLUS -> {
                drawLine(tint, p(12f, 5f), p(12f, 19f), strokeWidth = 1.9f * u, cap = StrokeCap.Round)
                drawLine(tint, p(5f, 12f), p(19f, 12f), strokeWidth = 1.9f * u, cap = StrokeCap.Round)
            }

            StillGlyph.SEARCH -> {
                drawCircle(tint, 6.5f * u, p(10.5f, 10.5f), style = stroke)
                drawLine(tint, p(15.5f, 15.5f), p(20f, 20f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.COPY -> {
                drawRoundRect(tint, p(9f, 9f), Size(11f * u, 11f * u), CornerRadius(2f * u), style = stroke)
                val back = Path().apply {
                    moveTo(5.5f * u, 15f * u)
                    lineTo(4f * u, 15f * u)
                    lineTo(4f * u, 4f * u)
                    lineTo(15f * u, 4f * u)
                    lineTo(15f * u, 5.5f * u)
                }
                drawPath(back, tint, style = stroke)
            }

            StillGlyph.TRASH -> {
                drawLine(tint, p(4f, 7f), p(20f, 7f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawLine(tint, p(9f, 4f), p(15f, 4f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                drawRoundRect(tint, p(6f, 7f), Size(12f * u, 13f * u), CornerRadius(1.5f * u), style = stroke)
                drawLine(tint, p(10f, 11f), p(10f, 16f), strokeWidth = 1.5f * u, cap = StrokeCap.Round)
                drawLine(tint, p(14f, 11f), p(14f, 16f), strokeWidth = 1.5f * u, cap = StrokeCap.Round)
            }

            StillGlyph.CHECK -> {
                val tick = Path().apply {
                    moveTo(5f * u, 12.5f * u)
                    lineTo(10f * u, 17.5f * u)
                    lineTo(19f * u, 7f * u)
                }
                drawPath(tick, tint, style = stroke)
            }

            StillGlyph.BACKSPACE -> {
                val outline = Path().apply {
                    moveTo(8f * u, 6f * u)
                    lineTo(20f * u, 6f * u)
                    lineTo(20f * u, 18f * u)
                    lineTo(8f * u, 18f * u)
                    lineTo(3.5f * u, 12f * u)
                    close()
                }
                drawPath(outline, tint, style = stroke)
                drawLine(tint, p(11.5f, 9.5f), p(16.5f, 14.5f), strokeWidth = 1.6f * u, cap = StrokeCap.Round)
                drawLine(tint, p(16.5f, 9.5f), p(11.5f, 14.5f), strokeWidth = 1.6f * u, cap = StrokeCap.Round)
            }

            StillGlyph.FLIP -> {
                drawArc(tint, 200f, 140f, false, p(4f, 6f), Size(16f * u, 12f * u), style = stroke)
                val arrow = Path().apply {
                    moveTo(16f * u, 7f * u)
                    lineTo(20f * u, 9.5f * u)
                    lineTo(16.5f * u, 12.5f * u)
                }
                drawPath(arrow, tint, style = stroke)
            }

            StillGlyph.KEYPAD_HIDE -> {
                drawRoundRect(tint, p(3f, 5f), Size(18f * u, 10f * u), CornerRadius(2f * u), style = stroke)
                val chev = Path().apply {
                    moveTo(8.5f * u, 18f * u)
                    lineTo(12f * u, 21f * u)
                    lineTo(15.5f * u, 18f * u)
                }
                drawPath(chev, tint, style = stroke)
            }

            StillGlyph.TRANSFER_QR -> {
                drawLine(tint, p(4f, 8.5f), p(17f, 8.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                val rHead = Path().apply {
                    moveTo(13.5f * u, 5f * u)
                    lineTo(17f * u, 8.5f * u)
                    lineTo(13.5f * u, 12f * u)
                }
                drawPath(rHead, tint, style = stroke)
                drawLine(tint, p(20f, 15.5f), p(7f, 15.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
                val lHead = Path().apply {
                    moveTo(10.5f * u, 12f * u)
                    lineTo(7f * u, 15.5f * u)
                    lineTo(10.5f * u, 19f * u)
                }
                drawPath(lHead, tint, style = stroke)
            }

            StillGlyph.QR_CODE -> {
                drawRoundRect(tint, p(3.5f, 3.5f), Size(6.5f * u, 6.5f * u), CornerRadius(1f * u), style = stroke)
                drawRoundRect(tint, p(14f, 3.5f), Size(6.5f * u, 6.5f * u), CornerRadius(1f * u), style = stroke)
                drawRoundRect(tint, p(3.5f, 14f), Size(6.5f * u, 6.5f * u), CornerRadius(1f * u), style = stroke)
                drawCircle(tint, 1.2f * u, p(15.5f, 15.5f), style = Fill)
                drawCircle(tint, 1.2f * u, p(19f, 19f), style = Fill)
                drawLine(tint, p(14f, 19f), p(16.5f, 19f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.VEHICLE_CAR -> {
                val body = Path().apply {
                    moveTo(4f * u, 13f * u)
                    lineTo(6.5f * u, 7.5f * u)
                    lineTo(17.5f * u, 7.5f * u)
                    lineTo(20f * u, 13f * u)
                    lineTo(20f * u, 17f * u)
                    lineTo(4f * u, 17f * u)
                    close()
                }
                if (filled) drawPath(body, activeFill)
                drawPath(body, tint, style = stroke)
                drawCircle(tint, 1.5f * u, p(7.5f, 17.5f), style = Fill)
                drawCircle(tint, 1.5f * u, p(16.5f, 17.5f), style = Fill)
            }

            StillGlyph.EDUCATION_CAP -> {
                val diamond = Path().apply {
                    moveTo(12f * u, 5f * u)
                    lineTo(21f * u, 9.5f * u)
                    lineTo(12f * u, 14f * u)
                    lineTo(3f * u, 9.5f * u)
                    close()
                }
                if (filled) drawPath(diamond, activeFill)
                drawPath(diamond, tint, style = stroke)
                drawArc(tint, 0f, 180f, false, p(7f, 11.5f), Size(10f * u, 6f * u), style = stroke)
                drawLine(tint, p(20f, 10f), p(20f, 16.5f), strokeWidth = 1.75f * u, cap = StrokeCap.Round)
            }

            StillGlyph.MEDIA_PLAY -> {
                if (filled) drawRoundRect(activeFill, p(3.5f, 4.5f), Size(17f * u, 15f * u), CornerRadius(3f * u))
                drawRoundRect(tint, p(3.5f, 4.5f), Size(17f * u, 15f * u), CornerRadius(3f * u), style = stroke)
                val tri = Path().apply {
                    moveTo(10f * u, 9f * u)
                    lineTo(15.5f * u, 12f * u)
                    lineTo(10f * u, 15f * u)
                    close()
                }
                drawPath(tri, tint, style = Fill)
            }

            StillGlyph.BRIGHTNESS_MAX -> {
                drawCircle(tint, 4f * u, p(12f, 12f), style = if (filled) Fill else stroke)
                val rays = listOf(
                    p(12f, 3f) to p(12f, 5.5f),
                    p(12f, 18.5f) to p(12f, 21f),
                    p(3f, 12f) to p(5.5f, 12f),
                    p(18.5f, 12f) to p(21f, 12f),
                    p(5.6f, 5.6f) to p(7.4f, 7.4f),
                    p(16.6f, 16.6f) to p(18.4f, 18.4f),
                    p(18.4f, 5.6f) to p(16.6f, 7.4f),
                    p(7.4f, 16.6f) to p(5.6f, 18.4f)
                )
                rays.forEach { (a, b) -> drawLine(tint, a, b, strokeWidth = 1.75f * u, cap = StrokeCap.Round) }
            }

            StillGlyph.CHEVRON_RIGHT -> {
                val chev = Path().apply {
                    moveTo(9f * u, 6f * u)
                    lineTo(15.5f * u, 12f * u)
                    lineTo(9f * u, 18f * u)
                }
                drawPath(chev, tint, style = stroke)
            }

            StillGlyph.SHIELD_CHECK -> {
                val shield = Path().apply {
                    moveTo(12f * u, 3.5f * u)
                    lineTo(19f * u, 6.2f * u)
                    lineTo(19f * u, 12f * u)
                    cubicTo(19f * u, 16.5f * u, 12f * u, 20.5f * u, 12f * u, 20.5f * u)
                    cubicTo(12f * u, 20.5f * u, 5f * u, 16.5f * u, 5f * u, 12f * u)
                    lineTo(5f * u, 6.2f * u)
                    close()
                }
                if (filled) drawPath(shield, activeFill)
                drawPath(shield, tint, style = stroke)
                val check = Path().apply {
                    moveTo(9f * u, 12.2f * u)
                    lineTo(11.3f * u, 14.5f * u)
                    lineTo(15.5f * u, 9.8f * u)
                }
                drawPath(check, tint, style = stroke)
            }

            StillGlyph.ROTATE_CW -> {
                drawArc(tint, -45f, 270f, false, p(5f, 5f), Size(14f * u, 14f * u), style = stroke)
                val arrow = Path().apply {
                    moveTo(16f * u, 4.5f * u)
                    lineTo(19.5f * u, 6.5f * u)
                    lineTo(17f * u, 9.5f * u)
                }
                drawPath(arrow, tint, style = stroke)
            }
        }
    }
}
