package com.bxb.blackbox.ui.still

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/**
 * AN-18 haptic choreography backed by VibrationEffect.Composition primitives where supported,
 * with OS fallback constants for API 26–29 or devices missing primitive hardware support.
 */
class StillHapticController(
    private val view: View,
    private val composeHaptic: HapticFeedback,
    private val vibrator: Vibrator?
) {
    private enum class PrimitiveKind { TICK, THUD, CLICK, LOW_TICK }

    fun tick() {
        if (!view.isHapticFeedbackEnabled) return
        if (playComposition(listOf(Triple(PrimitiveKind.TICK, 0.5f, 0)))) return
        if (!view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)) {
            composeHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun thud() {
        if (!view.isHapticFeedbackEnabled) return
        if (playComposition(listOf(Triple(PrimitiveKind.THUD, 0.8f, 0)))) return
        composeHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun success() {
        if (!view.isHapticFeedbackEnabled) return
        val steps = listOf(
            Triple(PrimitiveKind.CLICK, 0.7f, 0),
            Triple(PrimitiveKind.CLICK, 0.9f, 60)
        )
        if (playComposition(steps)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    fun error() {
        if (!view.isHapticFeedbackEnabled) return
        val steps = listOf(
            Triple(PrimitiveKind.TICK, 0.75f, 0),
            Triple(PrimitiveKind.TICK, 0.75f, 70)
        )
        if (playComposition(steps)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
        } else {
            composeHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun pageSettle() {
        if (!view.isHapticFeedbackEnabled) return
        if (playComposition(listOf(Triple(PrimitiveKind.LOW_TICK, 0.5f, 0)))) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun playComposition(steps: List<Triple<PrimitiveKind, Float, Int>>): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val vib = vibrator ?: return false
        val allSupported = steps.all { (kind, _, _) -> isKindSupported(vib, kind) }
        if (!allSupported) return false

        val comp = VibrationEffect.startComposition()
        for ((kind, scale, delayMs) in steps) {
            addKindToComposition(comp, kind, scale, delayMs)
        }
        vib.vibrate(comp.compose())
        return true
    }

    private fun isKindSupported(vib: Vibrator, kind: PrimitiveKind): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return runCatching {
            when (kind) {
                PrimitiveKind.TICK ->
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
                PrimitiveKind.CLICK ->
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
                PrimitiveKind.THUD ->
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)
                PrimitiveKind.LOW_TICK ->
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            }
        }.getOrDefault(false)
    }

    private fun addKindToComposition(
        comp: VibrationEffect.Composition,
        kind: PrimitiveKind,
        scale: Float,
        delayMs: Int
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        when (kind) {
            PrimitiveKind.TICK ->
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale, delayMs)
            PrimitiveKind.CLICK ->
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale, delayMs)
            PrimitiveKind.THUD -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, scale, delayMs)
            }
            PrimitiveKind.LOW_TICK -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale, delayMs)
            }
        }
    }
}

@Composable
fun rememberStillHaptics(): StillHapticController {
    val context = LocalContext.current
    val view = LocalView.current
    val composeHaptic = LocalHapticFeedback.current
    return remember(context, view, composeHaptic) {
        val vibrator = resolveVibrator(context)
        StillHapticController(view = view, composeHaptic = composeHaptic, vibrator = vibrator)
    }
}

@Suppress("DEPRECATION")
private fun resolveVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}
