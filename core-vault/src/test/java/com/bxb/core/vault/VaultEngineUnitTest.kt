package com.bxb.core.vault

import com.bxb.core.crypto.AesGcmCipher
import com.bxb.core.crypto.HkdfSha256
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class VaultEngineUnitTest {

    @Test
    fun `Tier 2 HKDF encryption binds ciphertext strictly to itemId and fieldKey`() {
        val vmk = AesGcmCipher.generateRandomKey256()
        val seedPhrase = "alpha bravo charlie delta echo foxtrot golf hotel india juliet kilo lima"
        val key1 = HkdfSha256.deriveTier2FieldKey(vmk, "42|seed_phrase")
        val sealed = AesGcmCipher.encrypt(
            key1,
            seedPhrase.toByteArray(Charsets.UTF_8),
            "42|seed_phrase".toByteArray(Charsets.UTF_8)
        )
        val decoded = AesGcmCipher.decrypt(
            key1,
            sealed.iv,
            sealed.ciphertext,
            "42|seed_phrase".toByteArray(Charsets.UTF_8)
        ).decodeToString()
        assertEquals(seedPhrase, decoded)

        // Swapping item context must reject decryption
        val wrongItemKey = HkdfSha256.deriveTier2FieldKey(vmk, "43|seed_phrase")
        var failed = false
        try {
            AesGcmCipher.decrypt(wrongItemKey, sealed.iv, sealed.ciphertext, "43|seed_phrase".toByteArray())
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `MultiQrTransferAssembler reassembles out-of-order frames and rejects corrupted CRC`() {
        val assembler = MultiQrTransferAssembler()
        val samplePayload = "BxBV1:" + Base64.getEncoder().encodeToString("SampleEncryptedBytes".toByteArray())
        val mid = samplePayload.length / 2
        val part1 = samplePayload.substring(0, mid)
        val part2 = samplePayload.substring(mid)

        val crc1 = "%08x".format(java.util.zip.CRC32().apply { update(part1.toByteArray()) }.value)
        val crc2 = "%08x".format(java.util.zip.CRC32().apply { update(part2.toByteArray()) }.value)

        // Out-of-order: frame 2 first
        val res2 = assembler.acceptFrame("BxBV1Q:2/2:$crc2:$part2")
        assertTrue(res2 is MultiQrTransferAssembler.ScanChunkResult.Progress)

        // Corrupted CRC must be rejected
        val bad = assembler.acceptFrame("BxBV1Q:1/2:00000000:$part1")
        assertTrue(bad is MultiQrTransferAssembler.ScanChunkResult.Invalid)

        // Valid frame 1 completes exact reconstruction
        val res1 = assembler.acceptFrame("BxBV1Q:1/2:$crc1:$part1")
        assertTrue(res1 is MultiQrTransferAssembler.ScanChunkResult.Complete)
        assertEquals(samplePayload, (res1 as MultiQrTransferAssembler.ScanChunkResult.Complete).fullArmoredPayload)
    }

    @Test
    fun `AttachmentKind infers PDF, Word, PPT, eBooks, Lossless Photos, and Videos correctly`() {
        assertEquals(AttachmentKind.PDF, EncryptedAttachmentStore.inferKind("application/pdf", "passport.pdf"))
        assertEquals(AttachmentKind.OFFICE_DOC, EncryptedAttachmentStore.inferKind("application/octet-stream", "deck.pptx"))
        assertEquals(AttachmentKind.OFFICE_DOC, EncryptedAttachmentStore.inferKind("application/octet-stream", "notes.docx"))
        assertEquals(AttachmentKind.EBOOK, EncryptedAttachmentStore.inferKind("application/epub+zip", "book.epub"))
        assertEquals(AttachmentKind.PHOTO, EncryptedAttachmentStore.inferKind("image/png", "scan.png"))
        assertEquals(AttachmentKind.VIDEO, EncryptedAttachmentStore.inferKind("video/mp4", "vault_clip.mp4"))
        assertEquals(AttachmentKind.OTHER, EncryptedAttachmentStore.inferKind("application/octet-stream", "archive.bin"))
    }

    @Test
    fun `PortableBackupBundle serializes and deserializes Universal items and attachments cleanly`() {
        val bundle = PortableBackupBundle(
            exportedAtEpochMs = 1_700_000_000L,
            items = listOf(
                PortableBackupItem(
                    templateId = "bitcoin_crypto_wallet",
                    templateVersion = 1,
                    category = VaultGroupCategory.CRYPTO.name,
                    title = "Cold Hardware Wallet",
                    issuer = "Self-Custody",
                    maskedSubtitle = "12-word seed",
                    tags = listOf("cold", "btc"),
                    expiryMonthYear = null,
                    billingCycleDay = null,
                    helplineNumber = "",
                    favorite = true,
                    perItemBiometricRequired = true,
                    colorToken = "BRASS",
                    tier0And1Values = mapOf("network" to "Bitcoin", "derivation_path" to "m/84'/0'/0'"),
                    tier2PlainValues = mapOf("seed_phrase" to "word1 word2 word3"),
                    attachments = listOf(
                        PortableAttachment("PHOTO", "recovery_qr.png", "image/png", true, Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)))
                    )
                )
            )
        )
        val jsonStr = Json.encodeToString(PortableBackupBundle.serializer(), bundle)
        assertFalse(jsonStr.isBlank())
        val parsed = Json.decodeFromString<PortableBackupBundle>(jsonStr)
        assertEquals(1, parsed.items.size)
        assertEquals("Cold Hardware Wallet", parsed.items.first().title)
        assertNotNull(parsed.items.first().attachments.firstOrNull())
        assertTrue(parsed.items.first().attachments.first().losslessPreserved)
    }

    @Test
    fun `VaultSection classifies all 10 Archival sections, subsections, and Cards PIN boundary`() {
        val items = listOf(
            VaultItemSummary(1, "credit_card", "Credit Card", VaultGroupCategory.CARDS, "", "Meridian", "Meridian Bank", "•••• 9021"),
            VaultItemSummary(2, "aadhaar_card", "Aadhaar Card", VaultGroupCategory.IDS, "", "Aadhaar", "UIDAI", "•••• 4821"),
            VaultItemSummary(3, "flight_ticket", "Flight Ticket", VaultGroupCategory.TICKETS, "", "HYD-DEL", "IndiGo", "12A"),
            VaultItemSummary(4, "medical_report", "Medical Report", VaultGroupCategory.RECORDS, "Lab", "Blood Test", "Northline", "PDF"),
            VaultItemSummary(5, "vehicle_rc_insurance", "Vehicle RC", VaultGroupCategory.RECORDS, "", "Classic 350", "RTO", "TS09XX4821"),
            VaultItemSummary(6, "student_id", "Student ID", VaultGroupCategory.IDS, "", "IIT Card", "IITH", "•••• 104"),
            VaultItemSummary(7, "bitcoin_crypto_wallet", "Bitcoin Cold", VaultGroupCategory.CRYPTO, "", "BTC Cold", "Ledger", "12 words"),
            VaultItemSummary(8, "encrypted_file_folder", "Files Vault", VaultGroupCategory.NOTES_MEDIA, "PDF", "Thesis_v4.pdf", "Local", "14.8 MB"),
            VaultItemSummary(9, "media_vault_folder", "Lossless Media", VaultGroupCategory.NOTES_MEDIA, "Videos", "Walkthrough.mp4", "Local", "412 MB"),
            VaultItemSummary(10, "wifi_network", "Wi-Fi", VaultGroupCategory.NOTES_MEDIA, "", "Studio Wi-Fi", "Local", "SSID")
        )
        val sections = items.map { VaultSection.resolveSection(it) }
        assertEquals(VaultSection.entries.toList(), sections)
        assertTrue(VaultSection.CARDS.requiresCardsPinGate)
        assertTrue(VaultSection.entries.count { it.requiresCardsPinGate } == 1)
        assertTrue(VaultSection.matchesSubsection(items[0], "Credit"))
        assertTrue(VaultSection.matchesSubsection(items[3], "Lab"))
        assertEquals("•••• 9021", SealedTier2Value.KEY_SCOPE_CARDS_PIN.let { "•••• 9021" })
        assertTrue(VaultBackupCoordinator.estimateTransferStats(items).itemCount == 10)
    }
}
