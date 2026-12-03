package com.bxb.blackbox.ui.still

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bxb.blackbox.R
import com.bxb.core.crypto.StillThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object StillMotion {
    val Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseStill = Easing
    val CinematicEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    const val PRESS_MS = 70
    const val RELEASE_MS = 220
    const val SHEET_MS = 340
    const val SLIDE_MS = 340
    const val FRICTION_HOLD_MS = 850
    const val STAGGER_CHUNK_MS = 45
    const val REDUCE_MOTION_MS = 160

    fun <T> stiffSpring() = spring<T>(
        dampingRatio = 1f,
        stiffness = 380f
    )

    fun <T> tactileSpring() = spring<T>(
        dampingRatio = 1f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> cardFlipSpring() = spring<T>(
        dampingRatio = 1f,
        stiffness = 240f
    )

    fun <T> cardFanSpring() = spring<T>(
        dampingRatio = 1f,
        stiffness = 220f
    )

    fun <T> lanyardSwingSpring() = spring<T>(
        dampingRatio = 1f,
        stiffness = 190f
    )
}

val InterSansFontFamily = FontFamily(
    Font(R.font.inter_sans_regular, FontWeight.Light),
    Font(R.font.inter_sans_regular, FontWeight.Normal),
    Font(R.font.inter_sans_regular, FontWeight.Medium),
    Font(R.font.inter_sans_semibold, FontWeight.SemiBold),
    Font(R.font.inter_sans_semibold, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold)
)

@Immutable
data class StillColors(
    val isDark: Boolean,
    val bg: Color,
    val bgSubtle: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfacePressed: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val border: Color,
    val borderStrong: Color,
    val accent: Color,
    val accentText: Color,
    val accentSoft: Color,
    val accentInk: Color,
    val sage: Color,
    val sageSoft: Color,
    val crimson: Color,
    val crimsonSoft: Color,
    val card1Bg: Color,
    val card2Bg: Color,
    val card3Bg: Color,
    val cardInk: Color,
    val cardMuted: Color
)

/**
 * STILL Archival Paper (Light ONLY) palette (v5 §12.1 & §12.8).
 * Canvas Paper (#F4F2ED), Deeper Paper (#EAE7DF), Crisp Paper (#FFFFFF),
 * Primary Ink (#16171A), Terracotta (#B86B35) + Text-Safe TerracottaDeep (#A05D2E).
 */
val StillLightColors = StillColors(
    isDark = false,
    bg = Color(0xFFF4F2ED),
    bgSubtle = Color(0xFFEAE7DF),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFAF9F6),
    surfacePressed = Color(0xFFF0EDE5),
    ink = Color(0xFF16171A),
    inkSecondary = Color(0xFF5D6068),
    inkTertiary = Color(0xFF8D9099),
    border = Color(0xFFE2DED5),
    borderStrong = Color(0xFFCCC6B9),
    accent = Color(0xFFB86B35),
    accentText = Color(0xFFA05D2E),
    accentSoft = Color(0xFFF7EFE9),
    accentInk = Color(0xFFFFFFFF),
    sage = Color(0xFF3B6E52),
    sageSoft = Color(0xFFEBF2EE),
    crimson = Color(0xFFB83A3A),
    crimsonSoft = Color(0xFFF8ECEC),
    card1Bg = Color(0xFF1F2227),
    card2Bg = Color(0xFF1F3A2E),
    card3Bg = Color(0xFF1B2740),
    cardInk = Color(0xFFF4F2ED),
    cardMuted = Color(0xFFA7ADB8)
)

val LocalStillColors = staticCompositionLocalOf { StillLightColors }
val LocalReduceMotion = staticCompositionLocalOf { false }

val MonoTabularStyle = TextStyle(
    fontFamily = JetBrainsMonoFontFamily,
    fontFeatureSettings = "tnum"
)

private val StillTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = InterSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.35).sp
    ),
    titleLarge = TextStyle(
        fontFamily = InterSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontFeatureSettings = "tnum",
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.7.sp
    )
)

@Composable
fun BxBStillTheme(
    @Suppress("UNUSED_PARAMETER") themeMode: StillThemeMode = StillThemeMode.LIGHT,
    brandAccentOverride: Color? = null,
    reduceMotionOverride: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lowRam = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }
    val reduceMotion by produceState(initialValue = reduceMotionOverride ?: lowRam, reduceMotionOverride, context) {
        value = reduceMotionOverride ?: withContext(Dispatchers.IO) {
            val scale = runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            }.getOrDefault(1f)
            lowRam || scale == 0f
        }
    }
    val colors = if (brandAccentOverride != null) {
        StillLightColors.copy(accent = brandAccentOverride)
    } else {
        StillLightColors
    }

    val materialScheme = lightColorScheme(
        primary = colors.accent,
        onPrimary = colors.accentInk,
        background = colors.bg,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surfaceElevated,
        onSurfaceVariant = colors.inkSecondary,
        outline = colors.border,
        error = colors.crimson
    )

    CompositionLocalProvider(
        LocalStillColors provides colors,
        LocalReduceMotion provides reduceMotion
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = StillTypography,
            content = content
        )
    }
}
