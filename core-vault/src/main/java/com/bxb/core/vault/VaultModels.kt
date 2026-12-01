package com.bxb.core.vault

import kotlinx.serialization.Serializable

@Serializable
enum class SensitivityTier {
    TIER_0_SEARCHABLE,
    TIER_1_PRIVATE,
    TIER_2_CRITICAL
}

@Serializable
enum class FieldType {
    TEXT,
    NUMBER,
    DATE,
    SECRET,
    SELECT,
    PHONE,
    BARCODE,
    SEED_PHRASE,
    MULTILINE
}

@Serializable
enum class VaultGroupCategory(val label: String) {
    CARDS("Cards"),
    IDS("IDs"),
    CRYPTO("Crypto"),
    TICKETS("Tickets"),
    BANKING("Banking"),
    RECORDS("Docs & Certs"),
    NOTES_MEDIA("Media & Files")
}

/**
 * The 10 primary Archival Sections and their subsections matching the v4 visual architecture.
 * Only [CARDS] gates entry behind the separate 4-digit Cards PIN (K_cards).
 */
enum class VaultSection(
    val title: String,
    val subtitleHint: String,
    val subsections: List<String>,
    val requiresCardsPinGate: Boolean = false
) {
    CARDS("Cards", "Credit, Debit, Gift", listOf("All", "Credit", "Debit", "Prepaid", "Gift"), requiresCardsPinGate = true),
    IDENTITY("Identity", "Aadhaar, PAN, Passport", listOf("All", "Aadhaar", "PAN", "Voter ID", "Driving Lic", "Passport", "Ration", "Health ID")),
    TICKETS("Tickets", "Flight, Train, Metro", listOf("All", "Flight", "Train", "Bus", "Metro", "Cab", "Ferry", "Events")),
    REPORTS_CERTS("Reports & Certs", "Medical, Lab, Degrees", listOf("All", "Medical", "Lab", "Insurance", "Certificates", "Legal")),
    VEHICLE("Vehicle", "RC, Insurance, PUC", listOf("All", "RC Book", "Insurance", "PUC", "Licence")),
    EDUCATION_WORK("Education & Work", "Student, Employee ID", listOf("All", "Student ID", "Employee ID", "Marksheets", "Offer Letters")),
    CRYPTO_KEYS("Crypto & Keys", "Seed phrases", listOf("All", "Seed Phrases", "Watch-Only", "Recovery Codes")),
    FILES("Files", "PDF, DOCX, Books", listOf("All", "PDF", "Word", "PPT", "Excel", "Books", "Archives", "Other")),
    MEDIA("Media", "Original Photos & Video", listOf("All", "Photos", "Videos", "Audio")),
    SECRET_NOTES("Secret Notes", "Bank, Wi-Fi, Custom", listOf("All", "Bank", "Wi-Fi", "Licence Keys", "Custom"));

    companion object {
        fun resolveSection(summary: VaultItemSummary): VaultSection {
            if (summary.subsection.equals("Marksheets", ignoreCase = true) ||
                summary.subsection.equals("Offer Letters", ignoreCase = true) ||
                summary.templateId in setOf("student_id", "employee_id", "access_card", "marksheet_transcript", "offer_letter")
            ) {
                return EDUCATION_WORK
            }
            if (summary.subsection.equals("Vehicle", ignoreCase = true) ||
                summary.templateId == "vehicle_rc_insurance" ||
                summary.tags.any { it.equals("vehicle", true) || it.equals("puc", true) || it.equals("rc", true) }
            ) {
                return VEHICLE
            }
            if (summary.templateId == "recovery_codes" ||
                summary.templateId == "watch_only_wallet" ||
                summary.category == VaultGroupCategory.CRYPTO
            ) {
                return CRYPTO_KEYS
            }
            if (summary.templateId == "media_vault_folder" ||
                (summary.category == VaultGroupCategory.NOTES_MEDIA && summary.subsection.equals("Media", ignoreCase = true))
            ) {
                return MEDIA
            }
            if (summary.templateId == "encrypted_file_folder") {
                val sub = summary.subsection.uppercase()
                return if (sub in setOf("PHOTOS", "VIDEOS", "AUDIO", "MEDIA")) MEDIA else FILES
            }
            return when (summary.category) {
                VaultGroupCategory.CARDS -> CARDS
                VaultGroupCategory.IDS -> IDENTITY
                VaultGroupCategory.TICKETS -> TICKETS
                VaultGroupCategory.RECORDS -> REPORTS_CERTS
                VaultGroupCategory.CRYPTO -> CRYPTO_KEYS
                VaultGroupCategory.BANKING -> SECRET_NOTES
                VaultGroupCategory.NOTES_MEDIA -> SECRET_NOTES
            }
        }

        fun resolveSubsection(summary: VaultItemSummary): String {
            if (summary.subsection.isNotBlank()) return summary.subsection
            return when (summary.templateId) {
                "credit_card" -> "Credit"
                "debit_card" -> "Debit"
                "prepaid_forex_card" -> "Prepaid"
                "gift_card" -> "Gift"
                "aadhaar_card" -> "Aadhaar"
                "pan_card" -> "PAN"
                "voter_id" -> "Voter ID"
                "driving_licence" -> "Driving Lic"
                "passport" -> "Passport"
                "ration_card" -> "Ration"
                "abha_health_id" -> "Health ID"
                "flight_ticket" -> "Flight"
                "train_ticket" -> "Train"
                "bus_ticket" -> "Bus"
                "metro_transit_card" -> "Metro"
                "cab_booking" -> "Cab"
                "ferry_event_pass" -> "Events"
                "medical_report" -> "Medical"
                "insurance_policy" -> "Insurance"
                "certificate_record" -> "Certificates"
                "legal_property_deed" -> "Legal"
                "vehicle_rc_insurance" -> "RC Book"
                "student_id" -> "Student ID"
                "employee_id", "access_card" -> "Employee ID"
                "marksheet_transcript" -> "Marksheets"
                "offer_letter" -> "Offer Letters"
                "bitcoin_crypto_wallet" -> "Seed Phrases"
                "watch_only_wallet" -> "Watch-Only"
                "recovery_codes" -> "Recovery Codes"
                "bank_account", "upi_id" -> "Bank"
                "wifi_network" -> "Wi-Fi"
                "software_licence" -> "Licence Keys"
                "encrypted_file_folder" -> "PDF"
                else -> "Custom"
            }
        }

        fun matchesSubsection(summary: VaultItemSummary, subsection: String): Boolean {
            if (subsection.equals("All", ignoreCase = true)) return true
            val resolved = resolveSubsection(summary)
            if (resolved.equals(subsection, ignoreCase = true)) return true
            if (summary.tags.any { it.equals(subsection, ignoreCase = true) }) return true
            if (summary.title.contains(subsection, ignoreCase = true)) return true
            return false
        }
    }
}

@Serializable
enum class AttachmentKind(val label: String) {
    FRONT("Front Photo"),
    BACK("Back Photo"),
    SCAN_PAGE("Scanned Doc"),
    PHOTO("Lossless Photo"),
    PDF("PDF"),
    OFFICE_DOC("Word / PPT"),
    EBOOK("Book / ePub"),
    VIDEO("Encrypted Video"),
    AUDIO("Audio"),
    OTHER("File")
}

@Serializable
data class TemplateFieldSpec(
    val key: String,
    val label: String,
    val type: FieldType = FieldType.TEXT,
    val tier: SensitivityTier = SensitivityTier.TIER_1_PRIVATE,
    val required: Boolean = false,
    val mask: Boolean = false,
    val validator: String? = null,
    val hint: String = "",
    val options: List<String> = emptyList()
)

@Serializable
data class FaceLayoutSpec(
    val primaryKeys: List<String> = emptyList(),
    val secondaryKeys: List<String> = emptyList(),
    val backKeys: List<String> = emptyList()
)

@Serializable
data class ItemTemplate(
    val id: String,
    val version: Int = 1,
    val name: String,
    val iconKey: String = "vault",
    val category: VaultGroupCategory = VaultGroupCategory.NOTES_MEDIA,
    val isCustom: Boolean = false,
    val supportsNfc: Boolean = false,
    val supportsBinLookup: Boolean = false,
    val supportsBarcode: Boolean = false,
    val recommendPerItemAuth: Boolean = false,
    val defaultSubsection: String = "",
    val fields: List<TemplateFieldSpec> = emptyList(),
    val faceLayout: FaceLayoutSpec = FaceLayoutSpec()
)

/**
 * Lightweight list/home summary holding strictly Tier 0 metadata (never full Tier 1 or Tier 2 secrets).
 */
@Serializable
data class VaultItemSummary(
    val id: Long,
    val templateId: String,
    val templateName: String,
    val category: VaultGroupCategory,
    val subsection: String = "",
    val title: String,
    val issuer: String,
    val maskedSubtitle: String,
    val tags: List<String> = emptyList(),
    val expiryMonthYear: String? = null,
    val billingCycleDay: Int? = null,
    val favorite: Boolean = false,
    val perItemBiometricRequired: Boolean = false,
    val colorToken: String = "CARD_GRAPHITE",
    val attachmentCount: Int = 0,
    val totalAttachmentBytes: Long = 0L,
    val lastUsedAt: Long = 0L,
    val sortOrder: Int = 0,
    val updatedAt: Long = 0L
)

/**
 * Full item record with Tier 0 + Tier 1 fields decrypted inside SQLCipher, while Tier 2
 * critical fields remain stored as HKDF AES-GCM envelopes until fresh biometric / PIN reveal.
 */
@Serializable
data class SealedTier2Value(
    val ivB64: String,
    val cipherB64: String,
    val lengthHint: Int = 0,
    val keyScope: String = KEY_SCOPE_VMK
) {
    companion object {
        const val KEY_SCOPE_VMK = "VMK"
        const val KEY_SCOPE_CARDS_PIN = "CARDS_PIN"
    }
}

data class VaultAttachment(
    val id: Long = 0L,
    val itemId: Long,
    val uuid: String,
    val kind: AttachmentKind,
    val displayName: String,
    val mimeType: String,
    val byteSize: Long,
    val losslessPreserved: Boolean,
    val sha256Hex: String,
    val createdAt: Long
)

data class VaultItem(
    val id: Long = 0L,
    val templateId: String,
    val templateVersion: Int = 1,
    val category: VaultGroupCategory,
    val subsection: String = "",
    val title: String,
    val issuer: String = "",
    val maskedSubtitle: String = "",
    val tags: List<String> = emptyList(),
    val ocrText: String = "",
    val expiryMonthYear: String? = null,
    val billingCycleDay: Int? = null,
    val helplineNumber: String = "",
    val favorite: Boolean = false,
    val perItemBiometricRequired: Boolean = false,
    val colorToken: String = "CARD_GRAPHITE",
    val sortOrder: Int = 0,
    val lastUsedAt: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val tier0And1Values: Map<String, String> = emptyMap(),
    val sealedTier2Values: Map<String, SealedTier2Value> = emptyMap(),
    val attachments: List<VaultAttachment> = emptyList()
)

data class IntruderEvent(
    val id: Long = 0L,
    val timestampEpochMs: Long,
    val gateStage: String,
    val detail: String,
    val photoAttachmentUuid: String? = null
)
