package com.bxb.core.cards

data class ValidationOutcome(
    val isValid: Boolean,
    val warningMessage: String? = null
)

/**
 * Pure-Kotlin offline format & checksum validators for cards, Indian & global IDs,
 * banking codes, vehicle numbers, and crypto seed phrases.
 * Validators return warnings instead of silently blocking real-world exceptions.
 */
object DocumentValidators {

    // Verhoeff Dihedral Group D5 tables
    private val dTable = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
        intArrayOf(1, 2, 3, 4, 0, 6, 7, 8, 9, 5),
        intArrayOf(2, 3, 4, 0, 1, 7, 8, 9, 5, 6),
        intArrayOf(3, 4, 0, 1, 2, 8, 9, 5, 6, 7),
        intArrayOf(4, 0, 1, 2, 3, 9, 5, 6, 7, 8),
        intArrayOf(5, 9, 8, 7, 6, 0, 4, 3, 2, 1),
        intArrayOf(6, 5, 9, 8, 7, 1, 0, 4, 3, 2),
        intArrayOf(7, 6, 5, 9, 8, 2, 1, 0, 4, 3),
        intArrayOf(8, 7, 6, 5, 9, 3, 2, 1, 0, 4),
        intArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0)
    )

    private val pTable = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
        intArrayOf(1, 5, 7, 6, 2, 8, 3, 0, 9, 4),
        intArrayOf(5, 8, 0, 3, 7, 9, 6, 1, 4, 2),
        intArrayOf(8, 9, 1, 6, 0, 4, 3, 5, 2, 7),
        intArrayOf(9, 4, 5, 3, 1, 2, 6, 8, 7, 0),
        intArrayOf(4, 2, 8, 6, 5, 7, 3, 9, 0, 1),
        intArrayOf(2, 7, 9, 3, 8, 0, 6, 4, 1, 5),
        intArrayOf(7, 0, 4, 6, 9, 1, 3, 2, 5, 8)
    )

    private val panRegex = Regex("""^[A-Z]{5}[0-9]{4}[A-Z]$""")
    private val ifscRegex = Regex("""^[A-Z]{4}0[A-Z0-9]{6}$""")
    private val epicRegex = Regex("""^[A-Z]{3}[0-9]{7}$""")
    private val dlLenientRegex = Regex("""^[A-Z]{2}[- ]?\d{2}[- ]?(?:19|20)?\d{2}[- ]?\d{5,9}$""")
    private val upiRegex = Regex("""^[a-zA-Z0-9.\-_]{2,}@[a-zA-Z]{2,}$""")

    fun isValidVerhoeff(num: String): Boolean {
        val digits = num.filter { it.isDigit() }
        if (digits.isEmpty()) return false
        var c = 0
        for (i in digits.indices) {
            val digit = digits[digits.length - 1 - i] - '0'
            c = dTable[c][pTable[i % 8][digit]]
        }
        return c == 0
    }

    fun validateAadhaar(input: String): ValidationOutcome {
        val digits = input.filter { it.isDigit() }
        if (digits.isBlank()) return ValidationOutcome(true)
        if (digits.length != 12) {
            return ValidationOutcome(false, "Aadhaar should be 12 digits.")
        }
        if (digits.first() in setOf('0', '1')) {
            return ValidationOutcome(false, "Valid Aadhaar numbers do not start with 0 or 1.")
        }
        if (!isValidVerhoeff(digits)) {
            return ValidationOutcome(false, "Verhoeff checksum mismatch — verify digits carefully.")
        }
        return ValidationOutcome(true)
    }

    fun validatePan(input: String): ValidationOutcome {
        val norm = input.trim().uppercase()
        if (norm.isBlank()) return ValidationOutcome(true)
        return if (panRegex.matches(norm)) {
            ValidationOutcome(true)
        } else {
            ValidationOutcome(false, "Expected PAN format AAAAA9999A.")
        }
    }

    fun validateIfsc(input: String): ValidationOutcome {
        val norm = input.trim().uppercase()
        if (norm.isBlank()) return ValidationOutcome(true)
        return if (ifscRegex.matches(norm)) {
            ValidationOutcome(true)
        } else {
            ValidationOutcome(false, "Expected 11-char IFSC (4 letters + 0 + 6 alphanumeric).")
        }
    }

    fun validateEpic(input: String): ValidationOutcome {
        val norm = input.trim().uppercase().replace(" ", "")
        if (norm.isBlank()) return ValidationOutcome(true)
        return if (epicRegex.matches(norm)) {
            ValidationOutcome(true)
        } else {
            ValidationOutcome(false, "Standard EPIC is 3 letters + 7 digits (saving still allowed).")
        }
    }

    fun validateDrivingLicence(input: String): ValidationOutcome {
        val norm = input.trim().uppercase()
        if (norm.isBlank()) return ValidationOutcome(true)
        return if (dlLenientRegex.matches(norm) || norm.length >= 8) {
            ValidationOutcome(true)
        } else {
            ValidationOutcome(false, "Short Driving Licence number — verify against physical card.")
        }
    }

    fun validateUpiId(input: String): ValidationOutcome {
        val norm = input.trim()
        if (norm.isBlank()) return ValidationOutcome(true)
        return if (upiRegex.matches(norm)) {
            ValidationOutcome(true)
        } else {
            ValidationOutcome(false, "UPI handle usually looks like name@bank.")
        }
    }

    fun validateSeedPhrase(input: String): ValidationOutcome {
        val words = input.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ValidationOutcome(true)
        val allowedCounts = setOf(12, 15, 18, 21, 24)
        if (words.size !in allowedCounts) {
            return ValidationOutcome(false, "Standard BIP39 seed has 12, 15, 18, 21, or 24 words (found ${words.size}).")
        }
        val nonAlpha = words.any { w -> !w.all { it.isLetter() } }
        if (nonAlpha) {
            return ValidationOutcome(false, "Seed words should only contain letters.")
        }
        return ValidationOutcome(true)
    }

    fun validateByRuleKey(validatorKey: String?, value: String): ValidationOutcome {
        if (value.isBlank() || validatorKey.isNullOrBlank()) return ValidationOutcome(true)
        return when (validatorKey.lowercase()) {
            "luhn" -> if (CardNumberUtils.isValidLuhn(value)) ValidationOutcome(true)
            else ValidationOutcome(false, "Card checksum mismatch — verify digits.")
            "expiry" -> if (CardNumberUtils.isValidExpiry(value)) ValidationOutcome(true)
            else ValidationOutcome(false, "Expected valid MM/YY expiry.")
            "aadhaar", "verhoeff" -> validateAadhaar(value)
            "pan" -> validatePan(value)
            "ifsc" -> validateIfsc(value)
            "epic" -> validateEpic(value)
            "dl" -> validateDrivingLicence(value)
            "upi" -> validateUpiId(value)
            "bip39" -> validateSeedPhrase(value)
            else -> ValidationOutcome(true)
        }
    }
}
