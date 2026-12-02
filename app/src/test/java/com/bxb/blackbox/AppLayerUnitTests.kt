package com.bxb.blackbox

import android.net.TrafficStats
import android.view.View
import com.bxb.blackbox.autofill.AutofillCardFieldRole
import com.bxb.blackbox.autofill.AutofillHintClassifier
import com.bxb.blackbox.security.AirgapAudit
import com.bxb.blackbox.security.AirgapProbeSnapshot
import com.bxb.blackbox.ui.viewmodel.VaultSessionCoordinator
import com.bxb.core.vault.VaultSection
import com.bxb.core.vault.VaultBackupCoordinator
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.crypto.AutoLockTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLayerUnitTests {

    @Test
    fun `autofill hint classifier matches standard Android and W3C WebView credit card hints`() {
        assertEquals(
            AutofillCardFieldRole.PAN,
            AutofillHintClassifier.classifyHints(listOf(View.AUTOFILL_HINT_CREDIT_CARD_NUMBER), null)
        )
        assertEquals(
            AutofillCardFieldRole.PAN,
            AutofillHintClassifier.classifyHints(listOf("cc-number"), null)
        )
        assertEquals(
            AutofillCardFieldRole.CVV,
            AutofillHintClassifier.classifyHints(listOf("cc-csc"), null)
        )
        assertEquals(
            AutofillCardFieldRole.EXPIRY_FULL,
            AutofillHintClassifier.classifyHints(listOf("cc-exp"), null)
        )
        assertEquals(
            AutofillCardFieldRole.EXPIRY_MONTH,
            AutofillHintClassifier.classifyHints(listOf(View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_MONTH), null)
        )
        assertEquals(
            AutofillCardFieldRole.CVV,
            AutofillHintClassifier.classifyHints(emptyList(), "Security Code (CVV)")
        )
        assertNull(
            AutofillHintClassifier.classifyHints(listOf("username"), "Email Address")
        )
    }

    @Test
    fun `mdm forced auto-lock caps user background timeout cleanly`() {
        assertEquals(
            15_000L,
            VaultSessionCoordinator.effectiveBackgroundTimeoutMs(AutoLockTimeout.MINUTES_5, mdmMaxSeconds = 15)
        )
        assertEquals(
            0L,
            VaultSessionCoordinator.effectiveBackgroundTimeoutMs(AutoLockTimeout.MINUTE_1, mdmMaxSeconds = 0)
        )
        assertEquals(
            60_000L,
            VaultSessionCoordinator.effectiveBackgroundTimeoutMs(AutoLockTimeout.MINUTE_1, mdmMaxSeconds = 300)
        )
        assertEquals(
            300_000L,
            VaultSessionCoordinator.effectiveBackgroundTimeoutMs(AutoLockTimeout.MINUTES_5, mdmMaxSeconds = null)
        )
    }

    @Test
    fun `expiry detector flags expired and near-expiry dates safely`() {
        assertTrue(VaultSessionCoordinator.isMonthYearExpiringOrExpired("01/20"))
        assertFalse(VaultSessionCoordinator.isMonthYearExpiringOrExpired("12/45"))
        assertFalse(VaultSessionCoordinator.isMonthYearExpiringOrExpired(null))
        assertFalse(VaultSessionCoordinator.isMonthYearExpiringOrExpired("bad-format"))
    }

    @Test
    fun `v4 archival sections enforce cards-only pin gate and resolve all 10 sections`() {
        assertEquals(10, VaultSection.entries.size)
        assertTrue(VaultSection.CARDS.requiresCardsPinGate)
        VaultSection.entries.filter { it != VaultSection.CARDS }.forEach { sec ->
            assertFalse("${sec.name} must not gate behind Cards PIN", sec.requiresCardsPinGate)
        }
        val card = VaultItemSummary(
            id = 1L,
            templateId = "credit_card",
            templateName = "Credit Card",
            category = VaultGroupCategory.CARDS,
            subsection = "Credit",
            title = "HDFC Regalia",
            issuer = "HDFC Bank",
            maskedSubtitle = "•••• 4421"
        )
        assertEquals(VaultSection.CARDS, VaultSection.resolveSection(card))
        assertTrue(VaultSection.matchesSubsection(card, "Credit"))
        assertFalse(VaultSection.matchesSubsection(card, "Debit"))
        val stats = VaultBackupCoordinator.estimateTransferStats(listOf(card))
        assertEquals(1, stats.itemCount)
        assertTrue(stats.canTransferViaOpticalQr)
    }

    @Test
    fun `airgap audit verifies live probe states and hides unsupported traffic stats`() {
        val clean = AirgapAudit.evaluateSnapshot(
            AirgapProbeSnapshot(
                uidTxBytes = 0L,
                hasInternetPermission = false,
                allowBackupFlagSet = false,
                dataExtractionRulesComplete = true
            )
        )
        assertEquals(5, clean.size)
        assertTrue(clean.all { it.passed })

        val unsupported = AirgapAudit.evaluateSnapshot(
            AirgapProbeSnapshot(
                uidTxBytes = TrafficStats.UNSUPPORTED.toLong(),
                hasInternetPermission = false,
                allowBackupFlagSet = false,
                dataExtractionRulesComplete = true
            )
        )
        assertEquals(4, unsupported.size)
        assertFalse(unsupported.any { it.id == "tx_bytes" })

        val compromised = AirgapAudit.evaluateSnapshot(
            AirgapProbeSnapshot(
                uidTxBytes = 128L,
                hasInternetPermission = true,
                allowBackupFlagSet = true,
                dataExtractionRulesComplete = false
            )
        )
        val byId = compromised.associateBy { it.id }
        assertFalse(byId.getValue("tx_bytes").passed)
        assertTrue(byId.getValue("tx_bytes").failureReason.orEmpty().contains("128"))
        assertFalse(byId.getValue("no_internet").passed)
        assertFalse(byId.getValue("backup_disabled").passed)
    }
}
