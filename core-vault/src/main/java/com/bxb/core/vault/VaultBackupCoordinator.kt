package com.bxb.core.vault

import com.bxb.core.cards.CardCategory
import com.bxb.core.crypto.Argon2KeyDeriver
import com.bxb.core.crypto.Argon2Params
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.crypto.VaultFormatV1
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.CRC32

@Serializable
data class PortableBackupBundle(
    val formatVersion: Int = 2,
    val exportedAtEpochMs: Long,
    val items: List<PortableBackupItem>,
    val customTemplates: List<ItemTemplate> = emptyList(),
    val binOverrides: List<PortableBinOverride> = emptyList()
)

@Serializable
data class PortableBinOverride(
    val prefix: String,
    val bankName: String,
    val category: String? = null
)

@Serializable
data class PortableBackupItem(
    val templateId: String,
    val templateVersion: Int,
    val category: String,
    val subsection: String = "",
    val title: String,
    val issuer: String,
    val maskedSubtitle: String,
    val tags: List<String>,
    val ocrText: String = "",
    val expiryMonthYear: String?,
    val billingCycleDay: Int?,
    val helplineNumber: String,
    val favorite: Boolean,
    val perItemBiometricRequired: Boolean,
    val colorToken: String,
    val tier0And1Values: Map<String, String>,
    val tier2PlainValues: Map<String, String>,
    val attachments: List<PortableAttachment> = emptyList()
)

data class TransferStats(
    val itemCount: Int,
    val totalAttachmentBytes: Long,
    val estimatedPayloadBytes: Long,
    val canTransferViaOpticalQr: Boolean
)

@Serializable
data class PortableAttachment(
    val kind: String,
    val displayName: String,
    val mimeType: String,
    val losslessPreserved: Boolean,
    val dataB64: String
)

/**
 * Coordinates BxB Vault Format v1 (.enc files) and Multi-QR chunked offline transfers.
 */
object VaultBackupCoordinator {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    const val QR_MAX_ATTACHMENT_BYTES = 16_384 // QR transfer excludes heavy photos/videos
    const val FILE_MAX_SINGLE_ATTACHMENT_BYTES = 32 * 1024 * 1024

    suspend fun exportVaultToBytes(
        vaultRepo: VaultRepository,
        passphrase: CharArray,
        argon2Params: Argon2Params,
        includeAttachments: Boolean = true,
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): ByteArray {
        val items = vaultRepo.getAllItemsFull()
        val portableItems = items.map { item ->
            val tier2Plain = mutableMapOf<String, String>()
            item.sealedTier2Values.forEach { (key, sealed) ->
                val chars = vaultRepo.decryptTier2Chars(item.id, key, sealed)
                tier2Plain[key] = String(chars)
                SensitiveBuffer.wipe(chars)
            }
            val portableAtts = if (includeAttachments) {
                item.attachments.mapNotNull { att ->
                    if (att.byteSize > FILE_MAX_SINGLE_ATTACHMENT_BYTES) null
                    else {
                        val raw = vaultRepo.decryptAttachmentBytes(att.uuid, FILE_MAX_SINGLE_ATTACHMENT_BYTES)
                        val b64 = Base64.getEncoder().encodeToString(raw)
                        SensitiveBuffer.wipe(raw)
                        PortableAttachment(
                            kind = att.kind.name,
                            displayName = att.displayName,
                            mimeType = att.mimeType,
                            losslessPreserved = att.losslessPreserved,
                            dataB64 = b64
                        )
                    }
                }
            } else emptyList()

            PortableBackupItem(
                templateId = item.templateId,
                templateVersion = item.templateVersion,
                category = item.category.name,
                subsection = item.subsection,
                title = item.title,
                issuer = item.issuer,
                maskedSubtitle = item.maskedSubtitle,
                tags = item.tags,
                ocrText = item.ocrText,
                expiryMonthYear = item.expiryMonthYear,
                billingCycleDay = item.billingCycleDay,
                helplineNumber = item.helplineNumber,
                favorite = item.favorite,
                perItemBiometricRequired = item.perItemBiometricRequired,
                colorToken = item.colorToken,
                tier0And1Values = item.tier0And1Values,
                tier2PlainValues = tier2Plain,
                attachments = portableAtts
            )
        }

        val customTemplates = vaultRepo.templates.value.filter { it.isCustom }
        val overrides = vaultRepo.binOverrides.value.map { (prefix, pair) ->
            PortableBinOverride(prefix, pair.first, pair.second?.name)
        }
        val bundle = PortableBackupBundle(
            exportedAtEpochMs = System.currentTimeMillis(),
            items = portableItems,
            customTemplates = customTemplates,
            binOverrides = overrides
        )
        val plainJsonBytes = json.encodeToString(PortableBackupBundle.serializer(), bundle).toByteArray(Charsets.UTF_8)
        return try {
            VaultFormatV1.encryptToBytes(plainJsonBytes, passphrase, argon2Params, kdf)
        } finally {
            SensitiveBuffer.wipe(plainJsonBytes)
        }
    }

    suspend fun importVaultFromBytes(
        vaultRepo: VaultRepository,
        containerBytes: ByteArray,
        passphrase: CharArray,
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): Int {
        val plainBytes = VaultFormatV1.decryptFromBytes(containerBytes, passphrase, kdf)
        val bundle = try {
            json.decodeFromString<PortableBackupBundle>(String(plainBytes, Charsets.UTF_8))
        } finally {
            SensitiveBuffer.wipe(plainBytes)
        }

        bundle.customTemplates.forEach { tpl ->
            vaultRepo.saveCustomTemplate(tpl.copy(isCustom = true))
        }
        bundle.binOverrides.forEach { ov ->
            val cat = ov.category?.let { runCatching { CardCategory.valueOf(it) }.getOrNull() }
            vaultRepo.saveBinOverride(ov.prefix, ov.bankName, cat)
        }

        var count = 0
        bundle.items.forEach { dto ->
            val draft = VaultItem(
                templateId = dto.templateId,
                templateVersion = dto.templateVersion,
                category = runCatching { VaultGroupCategory.valueOf(dto.category) }
                    .getOrDefault(VaultGroupCategory.NOTES_MEDIA),
                subsection = dto.subsection,
                title = dto.title,
                issuer = dto.issuer,
                maskedSubtitle = dto.maskedSubtitle,
                tags = dto.tags,
                ocrText = dto.ocrText,
                expiryMonthYear = dto.expiryMonthYear,
                billingCycleDay = dto.billingCycleDay,
                helplineNumber = dto.helplineNumber,
                favorite = dto.favorite,
                perItemBiometricRequired = dto.perItemBiometricRequired,
                colorToken = dto.colorToken,
                tier0And1Values = dto.tier0And1Values
            )
            val tier2Chars = dto.tier2PlainValues.mapValues { it.value.toCharArray() }
            val newId = vaultRepo.saveItem(draft, tier2Chars)

            dto.attachments.forEach { att ->
                val raw = Base64.getDecoder().decode(att.dataB64)
                val kind = runCatching { AttachmentKind.valueOf(att.kind) }.getOrDefault(AttachmentKind.OTHER)
                vaultRepo.attachStreamToItem(
                    itemId = newId,
                    stream = ByteArrayInputStream(raw),
                    kind = kind,
                    displayName = att.displayName,
                    mimeType = att.mimeType,
                    losslessPreserved = att.losslessPreserved
                )
                SensitiveBuffer.wipe(raw)
            }
            count++
        }
        return count
    }

    suspend fun exportItemsToMultiQrChunks(
        vaultRepo: VaultRepository,
        passphrase: CharArray,
        argon2Params: Argon2Params,
        chunkSizeChars: Int = 900,
        maxTotalChunks: Int = 24,
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): List<String> {
        val rawBytes = exportVaultToBytes(
            vaultRepo = vaultRepo,
            passphrase = passphrase,
            argon2Params = argon2Params,
            includeAttachments = false,
            kdf = kdf
        )
        val armored = VaultFormatV1.TEXT_ARMOR_PREFIX + Base64.getEncoder().encodeToString(rawBytes)
        val chunks = armored.chunked(chunkSizeChars)
        require(chunks.size <= maxTotalChunks) {
            "Vault text exceeds multi-QR transfer limit (${chunks.size} QR frames). Use .enc file export instead."
        }
        val total = chunks.size
        return chunks.mapIndexed { idx, part ->
            val crcHex = "%08x".format(CRC32().apply { update(part.toByteArray(Charsets.UTF_8)) }.value)
            "BxBV1Q:${idx + 1}/$total:$crcHex:$part"
        }
    }

    fun estimateTransferStats(summaries: List<VaultItemSummary>): TransferStats {
        val count = summaries.size
        val attBytes = summaries.sumOf { it.totalAttachmentBytes }
        // Structured metadata averages ~1.5 KB per item plus binary attachments + AEAD overhead
        val estimatedTotal = count * 1_536L + attBytes
        val qrFriendly = attBytes <= 128 * 1024L && count <= 60
        return TransferStats(
            itemCount = count,
            totalAttachmentBytes = attBytes,
            estimatedPayloadBytes = estimatedTotal,
            canTransferViaOpticalQr = qrFriendly
        )
    }
}

/**
 * Stateful collector for scanning Multi-QR chunks (handles any order, validates per-chunk CRC32).
 */
class MultiQrTransferAssembler {
    private var expectedTotal: Int? = null
    private val collected = mutableMapOf<Int, String>()

    sealed class ScanChunkResult {
        data class Progress(val received: Int, val total: Int) : ScanChunkResult()
        data class Complete(val fullArmoredPayload: String) : ScanChunkResult()
        data class Invalid(val reason: String) : ScanChunkResult()
    }

    fun acceptFrame(frame: String): ScanChunkResult {
        if (!frame.startsWith("BxBV1Q:")) {
            // Also support direct single-frame BxBV1: armored QR
            if (frame.startsWith(VaultFormatV1.TEXT_ARMOR_PREFIX)) {
                return ScanChunkResult.Complete(frame)
            }
            return ScanChunkResult.Invalid("Not a valid BxB transfer QR frame.")
        }
        val firstColon = frame.indexOf(':')
        val secondColon = frame.indexOf(':', firstColon + 1)
        val thirdColon = frame.indexOf(':', secondColon + 1)
        if (secondColon <= firstColon || thirdColon <= secondColon) {
            return ScanChunkResult.Invalid("Malformed BxB QR frame header.")
        }

        val indexTotal = frame.substring(firstColon + 1, secondColon).split('/')
        if (indexTotal.size != 2) return ScanChunkResult.Invalid("Invalid chunk index.")
        val idx = indexTotal[0].toIntOrNull() ?: return ScanChunkResult.Invalid("Bad frame index.")
        val total = indexTotal[1].toIntOrNull() ?: return ScanChunkResult.Invalid("Bad total count.")
        val expectedCrc = frame.substring(secondColon + 1, thirdColon)
        val body = frame.substring(thirdColon + 1)

        val actualCrc = "%08x".format(CRC32().apply { update(body.toByteArray(Charsets.UTF_8)) }.value)
        if (!actualCrc.equals(expectedCrc, ignoreCase = true)) {
            return ScanChunkResult.Invalid("QR frame $idx failed checksum verification.")
        }

        if (expectedTotal != null && expectedTotal != total) {
            collected.clear()
        }
        expectedTotal = total
        collected[idx] = body

        return if (collected.size == total) {
            val assembled = (1..total).joinToString("") { collected[it].orEmpty() }
            ScanChunkResult.Complete(assembled)
        } else {
            ScanChunkResult.Progress(collected.size, total)
        }
    }

    fun reset() {
        expectedTotal = null
        collected.clear()
    }
}
