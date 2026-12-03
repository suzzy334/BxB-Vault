package com.bxb.blackbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bxb.blackbox.ui.screens.OnboardingScreen
import com.bxb.blackbox.ui.screens.PinLoginScreen
import com.bxb.blackbox.ui.still.BxBStillTheme
import com.bxb.blackbox.ui.still.StillPinDotsRow
import com.bxb.blackbox.ui.still.StillPrimaryButton
import com.bxb.blackbox.ui.viewmodel.AuthUiState
import com.bxb.blackbox.ui.viewmodel.SessionUiState
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricHardwareStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * V1 Compose UI & Animation Clock Tests (A17, A18, A19, §8):
 * Verifies Modifier.plunk press/release timing, AN-04 PIN dot shake/reduce-motion,
 * 6-digit PIN + Biometric only login (zero Vault Password), and 320 dp / 1.3x font layout safety.
 */
@RunWith(AndroidJUnit4::class)
class BxBV1ComposeAuthTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun plunk_button_sinks_2dp_on_press_in_70ms_and_releases_without_bounce() {
        composeRule.mainClock.autoAdvance = false
        var clickedCount = 0

        composeRule.setContent {
            BxBStillTheme(reduceMotionOverride = false) {
                StillPrimaryButton(
                    text = "Unseal",
                    accentFill = true,
                    onClick = { clickedCount++ },
                    modifier = Modifier.testTag("plunkBtn")
                )
            }
        }

        val initialTop = composeRule.onNodeWithText("Unseal").getUnclippedBoundsInRoot().top.value

        composeRule.onNodeWithText("Unseal").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(35L)
        val midTop = composeRule.onNodeWithText("Unseal").getUnclippedBoundsInRoot().top.value
        assertTrue("Expected partial sink by 35ms ($midTop > $initialTop)", midTop > initialTop)

        composeRule.mainClock.advanceTimeBy(45L)
        val pressedTop = composeRule.onNodeWithText("Unseal").getUnclippedBoundsInRoot().top.value
        assertTrue("Expected full ~2dp sink at 70ms+ ($pressedTop >= $midTop)", pressedTop >= midTop)

        composeRule.onNodeWithText("Unseal").performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(260L)
        val releasedTop = composeRule.onNodeWithText("Unseal").getUnclippedBoundsInRoot().top.value
        assertTrue(
            "Expected return to rest after 220ms release ($releasedTop <= ${initialTop + 0.2f})",
            releasedTop <= initialTop + 0.2f
        )
        assertEquals(1, clickedCount)
    }

    @Test
    fun an04_pin_dots_shake_4dp_over_280ms_and_skip_translation_in_reduce_motion() {
        composeRule.mainClock.autoAdvance = false
        var errorTriggerState by mutableIntStateOf(0)
        var reduceState by mutableStateOf(false)

        composeRule.setContent {
            BxBStillTheme(reduceMotionOverride = reduceState) {
                StillPinDotsRow(
                    length = 6,
                    filled = 6,
                    errorTrigger = errorTriggerState,
                    isError = errorTriggerState > 0,
                    isSuccess = false,
                    modifier = Modifier.testTag("dotsRow")
                )
            }
        }

        val restLeft = composeRule.onNodeWithTag("dotsRow").getUnclippedBoundsInRoot().left.value
        errorTriggerState = 1
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(65L)
        val rightShift = composeRule.onNodeWithTag("dotsRow").getUnclippedBoundsInRoot().left.value
        assertTrue("Expected positive horizontal shake ($rightShift > $restLeft)", rightShift > restLeft + 1f)

        composeRule.mainClock.advanceTimeBy(135L)
        val leftShift = composeRule.onNodeWithTag("dotsRow").getUnclippedBoundsInRoot().left.value
        assertTrue("Expected negative counter-shake ($leftShift < $restLeft)", leftShift < restLeft - 0.5f)

        composeRule.mainClock.advanceTimeBy(120L)
        val settledLeft = composeRule.onNodeWithTag("dotsRow").getUnclippedBoundsInRoot().left.value
        assertEquals(restLeft, settledLeft, 0.2f)

        // Verify reduce-motion twin does not translate horizontally on error
        reduceState = true
        composeRule.mainClock.advanceTimeByFrame()
        errorTriggerState = 2
        composeRule.mainClock.advanceTimeBy(70L)
        val reduceLeft = composeRule.onNodeWithTag("dotsRow").getUnclippedBoundsInRoot().left.value
        assertEquals(restLeft, reduceLeft, 0.05f)
    }

    @Test
    fun pin_login_fits_320dp_at_1_3x_font_scale_with_zero_vault_password() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)
            ) {
                BxBStillTheme(reduceMotionOverride = true) {
                    var auth by remember { mutableStateOf(AuthUiState()) }
                    Box(modifier = Modifier.width(320.dp)) {
                        PinLoginScreen(
                            sessionState = SessionUiState(
                                biometricStatus = BiometricHardwareStatus.Ready,
                                biometricEnabled = true,
                                authSecurityMode = AuthSecurityMode.STANDARD
                            ),
                            authState = auth,
                            onDigit = { ch, _ -> auth = auth.copy(pinInput = (auth.pinInput + ch).take(6)) },
                            onBackspace = { auth = auth.copy(pinInput = auth.pinInput.dropLast(1)) },
                            onClear = { auth = auth.copy(pinInput = "") },
                            onTriggerBiometric = {},
                            onOpenRecoveryDialog = {},
                            onSubmitRecoveryCode = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Unseal vault").assertIsDisplayed()
        composeRule.onNodeWithText("Unlock with Biometric").assertIsDisplayed()
        composeRule.onNodeWithText("1").performClick()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("0").assertIsDisplayed()
        composeRule.onNodeWithText("Use Emergency Recovery Code").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasText("Vault Password", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun onboarding_fits_320dp_at_1_3x_font_scale_with_zero_vault_password() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)
            ) {
                BxBStillTheme(reduceMotionOverride = true) {
                    Box(modifier = Modifier.width(320.dp)) {
                        OnboardingScreen(
                            sessionState = SessionUiState(biometricStatus = BiometricHardwareStatus.Ready),
                            authState = AuthUiState(),
                            onSetupComplete = { _, _, _, _ -> },
                            onConfirmRecoverySaved = {},
                            onEmergencyWipeReset = {},
                            onCopyRecoveryCode = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Step 1 · Create 6-Digit PIN").assertIsDisplayed()
        composeRule.onNodeWithText("0").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasText("Vault Password", substring = true)).fetchSemanticsNodes().size)
    }
}
