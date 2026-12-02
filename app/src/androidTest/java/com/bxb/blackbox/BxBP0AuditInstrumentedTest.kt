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
import com.bxb.core.crypto.Gate2UnlockResult
import com.bxb.core.crypto.KeystoreManager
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
        val secRepo = VaultSecurityRepository(context, KeystoreManager(context), prefs)
        val fastParams = Argon2Params(
            memoryKib = Argon2Params.MIN_MEMORY_KIB,
            iterations = Argon2Params.MIN_ITERATIONS,
            parallelism = 1
        )
        val kdf = com.bxb.core.crypto.Argon2KeyDeriver()

        val setupVmk = com.bxb.core.crypto.AesGcmCipher.generateRandomKey256()
        val gate2Pw = "AuditRealPass!99".toCharArray()
        val decoyPw = "AuditDecoyPass!11".toCharArray()

        val realSalt = kdf.generateSalt(16)
        val realKek = kdf.deriveKey256(gate2Pw, realSalt, fastParams)
        val sealedReal = com.bxb.core.crypto.AesGcmCipher.encrypt(realKek, setupVmk, "bxb.std.v2".toByteArray())
        SensitiveBuffer.wipe(realKek)

        prefs.saveMetadata(
            com.bxb.core.crypto.VaultSecurityMetadata(
                schemaVersion = 2,
                isOnboarded = true,
                authSecurityMode = AuthSecurityMode.STANDARD,
                argon2Params = fastParams,
                gate1PinHash = kdf.hashSecretForStorage("135791".toCharArray(), fastParams),
                gate2SaltB64 = java.util.Base64.getEncoder().encodeToString(realSalt),
                gate2SlotIvB64 = java.util.Base64.getEncoder().encodeToString(sealedReal.iv),
                gate2SlotCipherB64 = java.util.Base64.getEncoder().encodeToString(sealedReal.ciphertext),
                biometricEnabled = false
            )
        )
        secRepo.configureGhostVault(decoyPw.copyOf())

        val ghostUnlock = secRepo.unlockGate2WithPassword(decoyPw.copyOf())
        assertTrue(ghostUnlock is Gate2UnlockResult.UnlockedGhost)
        val realUnlock = secRepo.unlockGate2WithPassword(gate2Pw.copyOf())
        assertTrue(realUnlock is Gate2UnlockResult.UnlockedReal)

        val repo = VaultRepository(context)
        repo.openGhostVault((ghostUnlock as Gate2UnlockResult.UnlockedGhost).ghostVaultKey)
        val ghostItems = repo.getAllItemsFull()
        assertTrue(ghostItems.isNotEmpty())
        assertFalse(ghostItems.any { it.tier0And1Values["number"] == "4111111111111111" })

        val vmk = (realUnlock as Gate2UnlockResult.UnlockedReal).vaultMasterKey
        repo.openRealVault(vmk)

        // Cards-only PIN isolation check (K_cards)
        val cardsPinMgr = CardsPinManager(prefs)
        val cardsKey = cardsPinMgr.setupPin("4829".toCharArray(), vmk)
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
        val pinRes = cardsPinMgr.verifyPin("4829".toCharArray(), vmk)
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
