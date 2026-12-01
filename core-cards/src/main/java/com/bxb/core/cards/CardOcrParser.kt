package com.bxb.core.cards

data class ScannedCardDraft(
    val cardNumber: String,
    val expiryMmYy: String = "",
    val holderName: String = ""
)

data class ScannedIdDraft(
    val detectedTypeHint: String,
    val primaryIdNumber: String,
    val rawLines: List<String>
)

/**
 * Pure Kotlin offline OCR line parser for payment cards and common government IDs.
 */
object CardOcrParser {

    private val cardLineRegex = Regex("""(?:\d[\s\-]?){12,19}""")
    private val expiryRegex = Regex("""\b(0[1-9]|1[0-2])\s*/\s*(\d{2})\b""")
    private val nameLineRegex = Regex("""^[A-Z][A-Z\s\.]{3,28}$""")
    private val panRegex = Regex("""\b([A-Z]{5}[0-9]{4}[A-Z])\b""")
    private val aadhaarRegex = Regex("""\b(\d{4}[\s\-]?\d{4}[\s\-]?\d{4})\b""")
    private val epicRegex = Regex("""\b([A-Z]{3}[0-9]{7})\b""")

    private val ignoredWords = setOf(
        "VALID", "THRU", "FROM", "EXPIRES", "END", "DEBIT", "CREDIT",
        "PLATINUM", "SIGNATURE", "TITANIUM", "VISA", "MASTERCARD",
        "RUPAY", "AMEX", "BANK", "INDIA", "INTERNATIONAL", "GLOBAL",
        "CARD", "PREPAID", "CORPORATE", "BUSINESS", "ELECTRONIC"
    )

    fun parseFromLines(lines: List<String>): ScannedCardDraft? {
        var detectedPan: String? = null
        var detectedExpiry = ""
        var detectedName = ""

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (detectedPan == null) {
                val matches = cardLineRegex.findAll(line)
                for (match in matches) {
                    val digits = CardNumberUtils.digitsOnly(match.value)
                    if (digits.length in 13..19 && CardNumberUtils.isValidLuhn(digits)) {
                        detectedPan = digits
                        break
                    }
                }
            }

            if (detectedExpiry.isEmpty()) {
                val expMatch = expiryRegex.find(line)
                if (expMatch != null) {
                    detectedExpiry = "${expMatch.groupValues[1]}/${expMatch.groupValues[2]}"
                }
            }

            if (detectedName.isEmpty()) {
                val upper = line.uppercase()
                if (nameLineRegex.matches(upper) &&
                    upper.contains(' ') &&
                    upper.split(' ').none { it in ignoredWords }
                ) {
                    detectedName = upper.replace(Regex("""\s+"""), " ")
                }
            }
        }

        val pan = detectedPan ?: return null
        return ScannedCardDraft(
            cardNumber = pan,
            expiryMmYy = detectedExpiry,
            holderName = detectedName
        )
    }

    fun parseIdFromLines(lines: List<String>): ScannedIdDraft? {
        val joined = lines.joinToString("\n")
        panRegex.find(joined.uppercase())?.let { match ->
            return ScannedIdDraft("pan_card", match.groupValues[1], lines)
        }
        aadhaarRegex.findAll(joined).forEach { match ->
            val digits = match.groupValues[1].filter { it.isDigit() }
            if (DocumentValidators.validateAadhaar(digits).isValid) {
                return ScannedIdDraft("aadhaar_card", digits, lines)
            }
        }
        epicRegex.find(joined.uppercase())?.let { match ->
            return ScannedIdDraft("voter_id", match.groupValues[1], lines)
        }
        return null
    }
}
