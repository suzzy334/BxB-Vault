package com.bxb.core.vault

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val templateId: String,
    val templateVersion: Int,
    val category: String,
    val subsection: String = "",
    val title: String,
    val issuer: String,
    val maskedSubtitle: String,
    val tagsJson: String,
    val ocrText: String = "",
    val expiryMonthYear: String?,
    val billingCycleDay: Int?,
    val helplineNumber: String,
    val favorite: Boolean,
    val perItemBiometricRequired: Boolean,
    val colorToken: String,
    val sortOrder: Int,
    val lastUsedAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val payloadBlobJson: String
)

/**
 * Tier-0-only + local scan OCR shadow table backing FTS full-text search inside SQLCipher.
 * Never holds Tier 1 or Tier 2 secrets (card digits, CVVs, Aadhaar, seed phrases, PINs).
 */
@Entity(tableName = "tier0_search_docs")
data class VaultItemSearchEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Long,
    val title: String,
    val issuer: String,
    val templateName: String,
    val tagsText: String,
    val expiryMonthYear: String,
    val ocrText: String = ""
)

@Fts4(contentEntity = VaultItemSearchEntity::class)
@Entity(tableName = "vault_items_fts")
data class VaultItemFtsEntity(
    val title: String,
    val issuer: String,
    val templateName: String,
    val tagsText: String,
    val expiryMonthYear: String,
    val ocrText: String = ""
)

@Entity(tableName = "item_templates")
data class ItemTemplateEntity(
    @PrimaryKey
    val id: String,
    val version: Int,
    val name: String,
    val category: String,
    val definitionJson: String,
    val createdAt: Long
)

@Entity(tableName = "item_attachments")
data class ItemAttachmentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val itemId: Long,
    val uuid: String,
    val kind: String,
    val displayName: String,
    val mimeType: String,
    val byteSize: Long,
    val losslessPreserved: Boolean,
    val sha256Hex: String,
    val wrappedFileKeyIvB64: String,
    val wrappedFileKeyCipherB64: String,
    val createdAt: Long
)

@Entity(tableName = "bin_overrides")
data class BinOverrideEntity(
    @PrimaryKey
    val binPrefix: String,
    val bankName: String,
    val cardCategory: String?,
    val updatedAt: Long
)

@Entity(tableName = "intruder_events")
data class IntruderEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampEpochMs: Long,
    val gateStage: String,
    val detail: String,
    val photoAttachmentUuid: String?
)
