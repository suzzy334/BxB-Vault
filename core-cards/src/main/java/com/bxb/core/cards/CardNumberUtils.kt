package com.bxb.core.cards

import kotlinx.serialization.Serializable

@Serializable
enum class CardCategory(val title: String) {
    CREDIT("Credit Cards"),
    DEBIT("Debit Cards"),
    PREPAID("Prepaid / Forex"),
    GIFT("Gift Cards")
}

enum class CardNetwork(
    val displayName: String,
    val shortBadge: String,
    val expectedLengths: IntRange,
    val cvvLength: Int
) {
    VISA("Visa", "VISA", 13..19, 3),
    MASTERCARD("Mastercard", "MC", 16..16, 3),
    RUPAY("RuPay", "RUPAY", 16..16, 3),
    AMEX("American Express", "AMEX", 15..15, 4),
    DINERS("Diners Club", "DINERS", 14..19, 3),
    DISCOVER("Discover", "DISC", 16..19, 3),
    UNIONPAY("UnionPay", "UPI/CUP", 16..19, 3),
    JCB("JCB", "JCB", 16..19, 3),
    MAESTRO("Maestro", "MAESTRO", 12..19, 3),
    UNKNOWN("Card", "CARD", 13..19, 3)
}

/**
 * ISO/IEC 7812 network prefix detection, Luhn validation, and PAN formatting.
 */
object CardNumberUtils {

    fun digitsOnly(input: String): String = input.filter { it.isDigit() }

    fun detectNetwork(rawInput: String): CardNetwork {
        val digits = digitsOnly(rawInput)
        if (digits.isEmpty()) return CardNetwork.UNKNOWN

        if (digits.startsWith("4")) return CardNetwork.VISA
        if (digits.startsWith("34") || digits.startsWith("37")) return CardNetwork.AMEX
        if (digits.startsWith("62")) return CardNetwork.UNIONPAY

        if (digits.length >= 4) {
            val p4 = digits.take(4).toIntOrNull() ?: -1
            if (p4 in 3528..3589) return CardNetwork.JCB
            if (p4 in 2221..2720) return CardNetwork.MASTERCARD
            if (p4 in 6521..6532) return CardNetwork.RUPAY
            if (p4 == 6011) return CardNetwork.DISCOVER
            if (p4 == 5018 || p4 == 5020 || p4 == 5038 || p4 == 5893 || p4 == 6304 || p4 == 6759 || p4 == 6761 || p4 == 6762 || p4 == 6763) {
                return CardNetwork.MAESTRO
            }
        }

        if (digits.length >= 3) {
            val p3 = digits.take(3).toIntOrNull() ?: -1
            if (p3 in 300..305) return CardNetwork.DINERS
            if (p3 in 644..649) return CardNetwork.DISCOVER
            if (digits.startsWith("508")) return CardNetwork.RUPAY
        }

        if (digits.length >= 2) {
            val p2 = digits.take(2).toIntOrNull() ?: -1
            if (p2 in 51..55) return CardNetwork.MASTERCARD
            if (p2 == 36 || p2 == 38 || p2 == 39) return CardNetwork.DINERS
            if (p2 == 60 || p2 == 65 || p2 == 81 || p2 == 82) return CardNetwork.RUPAY
        }

        return CardNetwork.UNKNOWN
    }

    fun isValidLuhn(rawInput: String): Boolean {
        val digits = digitsOnly(rawInput)
        if (digits.length !in 12..19) return false
        if (digits.all { it == '0' }) return false

        var sum = 0
        var doubleNext = false
        for (i in digits.length - 1 downTo 0) {
            var digit = digits[i] - '0'
            if (doubleNext) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            sum += digit
            doubleNext = !doubleNext
        }
        return sum % 10 == 0
    }

    fun formatCardNumber(rawInput: String, network: CardNetwork = detectNetwork(rawInput)): String {
        val digits = digitsOnly(rawInput).take(network.expectedLengths.last)
        if (digits.isEmpty()) return ""
        return when (network) {
            CardNetwork.AMEX -> buildString {
                digits.forEachIndexed { i, ch ->
                    if (i == 4 || i == 10) append(' ')
                    append(ch)
                }
            }
            CardNetwork.DINERS -> if (digits.length <= 14) {
                buildString {
                    digits.forEachIndexed { i, ch ->
                        if (i == 4 || i == 10) append(' ')
                        append(ch)
                    }
                }
            } else {
                digits.chunked(4).joinToString(" ")
            }
            else -> digits.chunked(4).joinToString(" ")
        }
    }

    fun formatMaskedCardNumber(rawInput: String): String {
        val digits = digitsOnly(rawInput)
        if (digits.length <= 4) return digits
        val lastFour = digits.takeLast(4)
        return "•••• •••• •••• $lastFour"
    }

    fun formatGroupedLast4OrMask(rawInput: String): List<String> {
        val digits = digitsOnly(rawInput)
        if (digits.length <= 4) return listOf(digits)
        val chunks = mutableListOf<String>()
        val prefixLen = digits.length - 4
        var idx = 0
        while (idx < prefixLen) {
            val end = minOf(idx + 4, prefixLen)
            chunks += "•".repeat(end - idx)
            idx = end
        }
        chunks += digits.takeLast(4)
        return chunks
    }

    fun sanitizeExpiryInput(rawInput: String): String {
        val digits = digitsOnly(rawInput).take(4)
        return if (digits.length <= 2) {
            digits
        } else {
            "${digits.take(2)}/${digits.drop(2)}"
        }
    }

    fun isValidExpiry(mmYy: String): Boolean {
        val digits = digitsOnly(mmYy)
        if (digits.length != 4) return false
        val month = digits.take(2).toIntOrNull() ?: return false
        return month in 1..12
    }
}
