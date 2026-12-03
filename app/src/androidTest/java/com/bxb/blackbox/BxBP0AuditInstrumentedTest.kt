package com.bxb.blackbox

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bxb.blackbox.security.AirgapAudit
import com.bxb.blackbox.security.DebugSecureWindowOverride
import com.bxb.core.cards.CardValidationStatus
import com.bxb.core.crypto.Argon2Params
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BxBStreamCipher
import com.bxb.core.crypto.CardsPinManager
import com.bxb.core.crypto.CardsPinUnlockOutcome
import com.bxb.core.crypto.KeystoreHardwareSecretProvider
import com.bxb.core.crypto.KeystoreManager
import com.bxb.core.crypto.PinUnlockResult
import com.bxb.core.crypto.RecoveryUnlockResult
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.crypto.TinkPreferencesStore
import com.bxb.core.crypto.VaultSecurityRepository
import com.bxb.core.vault.AttachmentKind
import com.bxb.core.vault.BinIndexManager
import com.bxb.core.vault.VaultBackupCoordinator
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItem
import com.bxb.core.vault.VaultRepository
import com.bxb.feature.scan.BarcodeGenerator
import com.bxb.feature.scan.DocumentPerspectiveProcessor
import com.bxb.feature.scan.NormalizedQuad
import com.bxb.feature.scan.PassBarcodeFormat
import com.bxb.feature.scan.ScanEnhancementFilter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BxBP0AuditInstrumentedTest {

    private val context = ApplicationProvider.getApplicationContext<BxBApplication>()

    @Before
    fun cleanTestDatabaseState() {
        context.deleteDatabase("bxb_keep_real.db")
        context.deleteDatabase("bxb_keep_ghost.db")
    }

    @Test
    fun airgap_live_checks_pass_on_device_apk() {
        val rows = AirgapAudit.runLiveChecks(context)
        val byId = rows.associateBy { it.id }
        assertTrue(byId.getValue("offline_design").passed)
        assertTrue(byId.getValue("no_internet").passed)
        assertTrue(byId.getValue("no_sync").passed)
        assertTrue(byId.getValue("backup_disabled").passed)
        byId["tx_bytes"]?.let { assertTrue("Expected 0 bytes sent but got ${it.failureReason}", it.passed) }
    }

    @Test
    fun offline_bin_detector_loads_assets_without_sample_test_issuer() {
        runBlocking {
            val manager = BinIndexManager(context)
            val detector = manager.createOfflineBinDetector()
            val sampleRemoved = detector.analyzeCard("4111111111111111")
            assertTrue(sampleRemoved.bankName != "Sample Test Issuer")
            val hdfcPrefix = detector.analyzeCard("43755100")
            assertEquals("HDFC Bank", hdfcPrefix.bankName)
            assertEquals(CardValidationStatus.INCOMPLETE, hdfcPrefix.status)
        }
    }

    @Test
    fun decoy_vault_and_real_sqlcipher_fts_transfer_and_streaming_work() {
        runBlocking {
            val prefs = TinkPreferencesStore(context)
            prefs.wipeAll()
            val keystore = KeystoreManager(context)
            val hwProvider = KeystoreHardwareSecretProvider(keystore, prefs)
            val fastParams = Argon2Params(
                memoryKib = Argon2Params.MIN_MEMORY_KIB,
                iterations = Argon2Params.MIN_ITERATIONS,
                parallelism = 1
            )
            val secRepo = VaultSecurityRepository(
                context = context,
                keystoreManager = keystore,
                preferencesStore = prefs,
                hwSecretProvider = hwProvider
            )

            val loginPin = "135791".toCharArray()
            val decoyPin = "654321".toCharArray()
            val recCode = "AUDT-2345-6789-JKLM".toCharArray()

            val setupVmk = secRepo.setupVaultWithPin(
                pin = loginPin.copyOf(),
                securityMode = AuthSecurityMode.STANDARD,
                biometricEncryptCipher = null,
                recoveryCode = recCode.copyOf(),
                calibrateKdf = false
            )
            secRepo.configureGhostVault(decoyPin.copyOf())

            val ghostUnlock = secRepo.unlockWithPin(decoyPin.copyOf())
            assertTrue(ghostUnlock is PinUnlockResult.UnlockedGhost)
            val realUnlock = secRepo.unlockWithPin(loginPin.copyOf())
            assertTrue(realUnlock is PinUnlockResult.UnlockedReal)
            assertArrayEquals(setupVmk, (realUnlock as PinUnlockResult.UnlockedReal).vaultMasterKey)

            val recUnlock = secRepo.recoverVmkWithRecoveryCode(recCode.copyOf())
            assertTrue(recUnlock is RecoveryUnlockResult.UnlockedReal)

            val repo = VaultRepository(context)
            repo.openGhostVault((ghostUnlock as PinUnlockResult.UnlockedGhost).ghostVaultKey)
            val ghostItems = repo.getAllItemsFull()
            assertTrue(ghostItems.isNotEmpty())
            assertFalse(ghostItems.any { it.tier0And1Values["number"] == "4111111111111111" })

            val vmk = realUnlock.vaultMasterKey
            repo.openRealVault(vmk)

            // 6-digit Cards-only PIN isolation + Keystore S_hw check (A10 + A17)
            val cardsPinMgr = CardsPinManager(prefs, hwProvider)
            val cardsKey = cardsPinMgr.setupPin("482913".toCharArray(), vmk)
            repo.unlockCardsSection(cardsKey)
            val cardId = repo.saveItem(
                draft = VaultItem(
                    templateId = "credit_card",
                    category = VaultGroupCategory.CARDS,
                    subsection = "Credit",
                    title = "Audit HDFC Credit",
                    issuer = "HDFC Bank",
                    maskedSubtitle = "•••• 0008",
                    tier0And1Values = mapOf("holder" to "AUDIT HOLDER", "expiry" to "12/30")
                ),
                tier2Plaintexts = mapOf("cvv" to "912".toCharArray())
            )
            repo.lockCardsSection()
            assertFalse(repo.isCardsSectionUnlocked.value)
            val lockedCard = repo.getItem(cardId)!!
            var sealedBlocked = false
            try {
                repo.decryptTier2Chars(cardId, "cvv", lockedCard.sealedTier2Values.getValue("cvv"))
            } catch (_: IllegalStateException) {
                sealedBlocked = true
            }
            assertTrue("Locked Cards section must block CVV reveal", sealedBlocked)
            val pinRes = cardsPinMgr.verifyPin("482913".toCharArray(), vmk)
            assertTrue(pinRes is CardsPinUnlockOutcome.Unlocked)
            repo.unlockCardsSection((pinRes as CardsPinUnlockOutcome.Unlocked).cardsSectionKey)
            val revealedCvv = repo.decryptTier2Chars(cardId, "cvv", lockedCard.sealedTier2Values.getValue("cvv"))
            assertEquals("912", String(revealedCvv))
            SensitiveBuffer.wipe(revealedCvv)
            repo.deleteItem(cardId)

        val noteId = repo.saveItem(
            VaultItem(
                templateId = "medical_report",
                category = VaultGroupCategory.RECORDS,
                subsection = "Lab",
                title = "Annual Lipid Profile",
                issuer = "Northline Diagnostics",
                maskedSubtitle = "Report PDF",
                tags = listOf("lab", "annual"),
                tier0And1Values = mapOf("patient_name" to "Audit Holder")
            )
        )
        repo.appendOcrSearchText(noteId, "Cholesterol HDL Normal")
        val ftsMatches = repo.searchTier0Ids("Cholesterol")
        assertNotNull(ftsMatches)
        assertTrue(ftsMatches!!.contains(noteId))

        // Streaming attachment BXBS1 + DecryptingMediaDataSource seek across chunk boundary
        val mediaPayload = ByteArray(90_000) { (it % 251).toByte() }
        val att = repo.attachBytesToItem(noteId, mediaPayload, AttachmentKind.VIDEO, "clip.mp4", "video/mp4", true)
        repo.openAttachmentVideoSource(att.uuid).use { ds ->
            assertEquals(mediaPayload.size.toLong(), ds.size)
            val slice = ByteArray(1024)
            val read = ds.readAt(65_000L, slice, 0, 1024)
            assertEquals(1024, read)
            assertArrayEquals(mediaPayload.copyOfRange(65_000, 66_024), slice)
        }

        // Encrypted backup export & import roundtrip
        val pass = "TransferAuditPass#1".toCharArray()
        val backupBytes = VaultBackupCoordinator.exportVaultToBytes(repo, pass.copyOf(), fastParams, includeAttachments = true)
        val qrChunks = VaultBackupCoordinator.exportItemsToMultiQrChunks(repo, pass.copyOf(), fastParams)
        assertTrue(qrChunks.isNotEmpty())
        repo.deleteItem(noteId)
        assertTrue(repo.getAllItemsFull().isEmpty())

        val imported = VaultBackupCoordinator.importVaultFromBytes(repo, backupBytes, pass.copyOf())
        assertEquals(1, imported)
        val restored = repo.getAllItemsFull()
        assertEquals(1, restored.size)
        assertEquals("Annual Lipid Profile", restored.first().title)

            repo.closeAndWipeMemory()
            prefs.wipeAll()
            context.deleteDatabase("bxb_keep_real.db")
            context.deleteDatabase("bxb_keep_ghost.db")
        }
    }

    @Test
    fun perspective_scanner_pdf_and_zxing_barcodes_execute_in_ram() {
        val src = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(src)
        c.drawColor(Color.WHITE)
        c.drawRect(30f, 30f, 370f, 270f, Paint().apply { color = Color.DKGRAY })

        val warped = DocumentPerspectiveProcessor.warpAndEnhance(src, NormalizedQuad(), ScanEnhancementFilter.ARCHIVAL_CLEAN)
        assertTrue(warped.width >= 256 && warped.height >= 256)
        val png = DocumentPerspectiveProcessor.encodeLosslessPng(warped)
        assertTrue(png.size > 100)
        val pdf = DocumentPerspectiveProcessor.buildMultiPagePdfBytes(listOf(warped))
        assertEquals("%PDF", pdf.copyOfRange(0, 4).decodeToString())

        val qr = BarcodeGenerator.generateQrBitmap("BXB_AUDIT_QR_VECTOR", 256)
        assertNotNull(qr)
        PassBarcodeFormat.entries.forEach { fmt ->
            val passBmp = BarcodeGenerator.generatePassBarcode("PNR1234567", fmt)
            assertNotNull("Expected bitmap for $fmt", passBmp)
        }
    }

    @Test
    fun debug_secure_window_override_defaults_secure_and_honors_intent_in_debug() {
        assertFalse(DebugSecureWindowOverride.isBypassActive(context, null))
        val bypassIntent = Intent().putExtra(DebugSecureWindowOverride.EXTRA_ALLOW_CAPTURE, true)
        assertTrue(DebugSecureWindowOverride.isBypassActive(context, bypassIntent))
    }
}
