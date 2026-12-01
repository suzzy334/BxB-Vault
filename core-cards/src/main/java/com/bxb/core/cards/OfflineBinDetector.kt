package com.bxb.core.cards

import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

enum class CardValidationStatus {
    INCOMPLETE,
    INVALID_NUMBER,     // Wrong length or failed Luhn Mod-10 -> block save
    VALID_KNOWN_BANK,   // Passed Luhn + matched BIN (CSV/BXBN or encrypted local override)
    VALID_UNKNOWN_BANK  // Passed Luhn, unseen BIN -> prompt/allow manual bank selection & override
}

data class BinInfo(
    val bankName: String,
    val network: CardNetwork,
    val cardType: String,
    val cardFaceHex: Long
)

data class CardCheckResult(
    val status: CardValidationStatus,
    val network: CardNetwork,
    val bankName: String?,
    val cardType: String?,
    val cardFaceHex: Long,
    val matchedPrefixLength: Int = 0,
    val isLocalOverride: Boolean = false
)

/**
 * Production ₹0-forever offline card analyzer & issuer detector:
 * 1. Network prefix & exact expected PAN length (Visa/MC/RuPay 16, Amex 15, Diners 14).
 * 2. ISO/IEC 7812 Luhn Mod-10 checksum.
 * 3. Sub-millisecond 8-to-6 digit waterfall lookup checking local overrides first,
 *    then bundled CSV (`assets/bin_lookup.csv`), then optional binary index fallback.
 * 4. Automatic matte jewel-tone card face color mapping.
 */
class OfflineBinDetector(
    private val fallbackBinaryEngine: BinLookupEngine? = null
) {
    private val bundledBins = HashMap<String, BinInfo>(16_384)
    private val userOverrides = ConcurrentHashMap<String, BinInfo>()
    @Volatile
    private var isLoaded = false

    fun loadFromCsvStream(
        stream: InputStream,
        savedOverrides: Map<String, BinInfo> = emptyMap()
    ) {
        updateLocalOverrides(savedOverrides)
        if (isLoaded) return
        synchronized(this) {
            if (isLoaded) return
            stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.drop(1).forEach { line ->
                    val parts = line.split(",")
                    if (parts.size >= 4) {
                        val bin = parts[0].trim()
                        if (bin.length == 6 || bin.length == 8) {
                            val bank = cleanBankName(parts[1].trim())
                            val net = parseNetwork(parts[2].trim())
                            val type = parts[3].trim().uppercase()
                            if (bank.isNotBlank()) {
                                bundledBins[bin] = BinInfo(bank, net, type, jewelToneForBank(bank))
                            }
                        }
                    }
                }
            }
            isLoaded = true
        }
    }

    fun updateLocalOverrides(savedOverrides: Map<String, BinInfo>) {
        userOverrides.clear()
        userOverrides.putAll(savedOverrides)
    }

    fun registerLocalOverride(rawPan: String, bankName: String, cardType: String) {
        val digits = CardNumberUtils.digitsOnly(rawPan)
        if (digits.length < 6 || bankName.isBlank()) return
        val key = if (digits.length >= 8) digits.substring(0, 8) else digits.substring(0, 6)
        val clean = cleanBankName(bankName)
        userOverrides[key] = BinInfo(
            bankName = clean,
            network = CardNumberUtils.detectNetwork(digits),
            cardType = cardType.uppercase(),
            cardFaceHex = jewelToneForBank(clean)
        )
    }

    fun analyzeCard(rawInput: String): CardCheckResult {
        val digits = CardNumberUtils.digitsOnly(rawInput)
        val prefixNetwork = CardNumberUtils.detectNetwork(digits)

        val (binMatch, prefLen, isOverride) = lookupBin(digits)
        val finalNetwork = binMatch?.network?.takeIf { it != CardNetwork.UNKNOWN } ?: prefixNetwork
        val expectedLength = expectedPrimaryLengthFor(finalNetwork)
        val faceColor = binMatch?.cardFaceHex ?: OBSIDIAN_GRAPHITE_HEX

        if (digits.length < expectedLength) {
            return CardCheckResult(
                status = CardValidationStatus.INCOMPLETE,
                network = finalNetwork,
                bankName = binMatch?.bankName?.takeIf { it.isNotBlank() },
                cardType = binMatch?.cardType?.takeIf { it.isNotBlank() },
                cardFaceHex = faceColor,
                matchedPrefixLength = prefLen,
                isLocalOverride = isOverride
            )
        }

        val lengthValid = digits.length in finalNetwork.expectedLengths &&
            (finalNetwork == CardNetwork.MAESTRO || digits.length == expectedLength || finalNetwork == CardNetwork.VISA)
        if (!lengthValid || !CardNumberUtils.isValidLuhn(digits)) {
            return CardCheckResult(
                status = CardValidationStatus.INVALID_NUMBER,
                network = finalNetwork,
                bankName = binMatch?.bankName?.takeIf { it.isNotBlank() },
                cardType = binMatch?.cardType?.takeIf { it.isNotBlank() },
                cardFaceHex = faceColor,
                matchedPrefixLength = prefLen,
                isLocalOverride = isOverride
            )
        }

        val bankName = binMatch?.bankName?.takeIf { it.isNotBlank() }
        return if (bankName != null) {
            CardCheckResult(
                status = CardValidationStatus.VALID_KNOWN_BANK,
                network = finalNetwork,
                bankName = bankName,
                cardType = binMatch.cardType,
                cardFaceHex = faceColor,
                matchedPrefixLength = prefLen,
                isLocalOverride = isOverride
            )
        } else {
            CardCheckResult(
                status = CardValidationStatus.VALID_UNKNOWN_BANK,
                network = finalNetwork,
                bankName = null,
                cardType = null,
                cardFaceHex = OBSIDIAN_GRAPHITE_HEX,
                matchedPrefixLength = 0,
                isLocalOverride = false
            )
        }
    }

    private fun lookupBin(digits: String): Triple<BinInfo?, Int, Boolean> {
        val keys = buildList {
            if (digits.length >= 8) add(digits.substring(0, 8))
            if (digits.length >= 6) add(digits.substring(0, 6))
        }
        for (k in keys) {
            userOverrides[k]?.let { return Triple(it, k.length, true) }
        }
        for (k in keys) {
            bundledBins[k]?.let { return Triple(it, k.length, false) }
        }
        val fb = fallbackBinaryEngine?.lookup(digits)
        if (fb != null && fb.bankName.isNotBlank()) {
            val clean = cleanBankName(fb.bankName)
            val info = BinInfo(
                bankName = clean,
                network = fb.network,
                cardType = fb.suggestedCategory?.name ?: "CREDIT",
                cardFaceHex = jewelToneForBank(clean)
            )
            return Triple(info, fb.matchedPrefixLength, fb.isUserOverride)
        }
        return Triple(null, 0, false)
    }

    companion object {
        const val OBSIDIAN_GRAPHITE_HEX = 0xFF1F2227L
        const val BOTTLE_GREEN_HEX = 0xFF1F3A2EL
        const val MIDNIGHT_NAVY_HEX = 0xFF1B2740L
        const val OXBLOOD_HEX = 0xFF4A1D22L
        const val BURNISHED_BRONZE_HEX = 0xFF5A4126L
        const val SLATE_TEAL_HEX = 0xFF1E3A3FL

        val jewelTonePalette: List<Pair<String, Long>> = listOf(
            "CARD_GRAPHITE" to OBSIDIAN_GRAPHITE_HEX,
            "CARD_GREEN" to BOTTLE_GREEN_HEX,
            "CARD_NAVY" to MIDNIGHT_NAVY_HEX,
            "CARD_OXBLOOD" to OXBLOOD_HEX,
            "CARD_BRONZE" to BURNISHED_BRONZE_HEX,
            "CARD_TEAL" to SLATE_TEAL_HEX
        )

        fun colorTokenForHex(hex: Long): String =
            jewelTonePalette.firstOrNull { it.second == hex }?.first ?: "CARD_GRAPHITE"

        fun hexForColorToken(token: String, bankFallback: String = ""): Long = when (token) {
            "CARD_GRAPHITE", "MATTE_OBSIDIAN", "OBSIDIAN" -> OBSIDIAN_GRAPHITE_HEX
            "CARD_GREEN", "CARD_SAGE_DARK" -> BOTTLE_GREEN_HEX
            "CARD_NAVY" -> MIDNIGHT_NAVY_HEX
            "CARD_OXBLOOD" -> OXBLOOD_HEX
            "CARD_BRONZE", "CARD_STONE" -> BURNISHED_BRONZE_HEX
            "CARD_TEAL" -> SLATE_TEAL_HEX
            else -> jewelToneForBank(cleanBankName(bankFallback))
        }

        fun expectedPrimaryLengthFor(network: CardNetwork): Int = when (network) {
            CardNetwork.AMEX -> 15
            CardNetwork.DINERS -> 14
            else -> 16
        }

        fun parseNetwork(raw: String): CardNetwork = when (raw.uppercase()) {
            "VISA" -> CardNetwork.VISA
            "MASTERCARD", "MC" -> CardNetwork.MASTERCARD
            "RUPAY" -> CardNetwork.RUPAY
            "AMEX", "AMERICAN EXPRESS" -> CardNetwork.AMEX
            "DINERS", "DINERS CLUB" -> CardNetwork.DINERS
            "DISCOVER" -> CardNetwork.DISCOVER
            "JCB" -> CardNetwork.JCB
            "UNIONPAY" -> CardNetwork.UNIONPAY
            "MAESTRO" -> CardNetwork.MAESTRO
            else -> CardNetwork.UNKNOWN
        }

        fun cleanBankName(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val u = trimmed.uppercase()
            return when {
                "STATE BANK OF INDIA" in u || u == "SBI" || "SBI CARD" in u -> "SBI"
                "HDFC" in u -> "HDFC Bank"
                "ICICI" in u -> "ICICI Bank"
                "INDUSIND" in u -> "IndusInd Bank"
                "KOTAK" in u -> "Kotak Mahindra"
                "AXIS" in u -> "Axis Bank"
                "IDFC" in u -> "IDFC First Bank"
                "YES BANK" in u -> "Yes Bank"
                "FEDERAL" in u -> "Federal Bank"
                "RBL" in u -> "RBL Bank"
                "AU SMALL" in u -> "AU Small Finance"
                "BANK OF BARODA" in u -> "Bank of Baroda"
                "PUNJAB NATIONAL" in u || u == "PNB" -> "PNB"
                "CANARA" in u -> "Canara Bank"
                "UNION BANK" in u -> "Union Bank"
                "STANDARD CHARTERED" in u -> "Standard Chartered"
                "AMERICAN EXPRESS" in u -> "American Express"
                "HSBC" in u -> "HSBC"
                "CITI" in u -> "Citibank"
                "SLICE" in u -> "Slice"
                "ONECARD" in u || "ONE CARD" in u -> "OneCard"
                "CHASE" in u -> "Chase"
                "BANK OF AMERICA" in u -> "Bank of America"
                "WELLS FARGO" in u -> "Wells Fargo"
                "CAPITAL ONE" in u -> "Capital One"
                "DBS" in u -> "DBS Bank"
                "BARCLAYS" in u -> "Barclays"
                else -> trimmed.lowercase().split(Regex("""\s+"""))
                    .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            }
        }

        fun jewelToneForBank(bank: String): Long = when (bank) {
            "HDFC Bank", "SBI", "Chase", "Standard Chartered" -> MIDNIGHT_NAVY_HEX
            "IndusInd Bank", "Axis Bank", "Citibank" -> OXBLOOD_HEX
            "Kotak Mahindra", "ICICI Bank", "OneCard", "Bank of Baroda" -> BURNISHED_BRONZE_HEX
            "IDFC First Bank", "Federal Bank", "AU Small Finance" -> BOTTLE_GREEN_HEX
            "Yes Bank", "Slice", "HSBC", "DBS Bank" -> SLATE_TEAL_HEX
            else -> OBSIDIAN_GRAPHITE_HEX
        }
    }
}
