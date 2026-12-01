package com.bxb.core.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature

class CoreCardsUnitTest {

    @Test
    fun `detects all major payment networks offline`() {
        assertEquals(CardNetwork.VISA, CardNumberUtils.detectNetwork("411111"))
        assertEquals(CardNetwork.MASTERCARD, CardNumberUtils.detectNetwork("555555"))
        assertEquals(CardNetwork.MASTERCARD, CardNumberUtils.detectNetwork("222100"))
        assertEquals(CardNetwork.RUPAY, CardNumberUtils.detectNetwork("652100"))
        assertEquals(CardNetwork.RUPAY, CardNumberUtils.detectNetwork("817200"))
        assertEquals(CardNetwork.RUPAY, CardNumberUtils.detectNetwork("508500"))
        assertEquals(CardNetwork.AMEX, CardNumberUtils.detectNetwork("378282"))
        assertEquals(CardNetwork.DINERS, CardNumberUtils.detectNetwork("300500"))
        assertEquals(CardNetwork.DINERS, CardNumberUtils.detectNetwork("360000"))
        assertEquals(CardNetwork.DISCOVER, CardNumberUtils.detectNetwork("601100"))
        assertEquals(CardNetwork.UNIONPAY, CardNumberUtils.detectNetwork("622126"))
        assertEquals(CardNetwork.JCB, CardNumberUtils.detectNetwork("352800"))
        assertEquals(CardNetwork.MAESTRO, CardNumberUtils.detectNetwork("501800"))
    }

    @Test
    fun `formats Amex 15-digit, Diners 14-digit, and 16-digit PANs cleanly`() {
        assertEquals("4111 1111 1111 1111", CardNumberUtils.formatCardNumber("4111111111111111"))
        assertEquals("3782 822463 10005", CardNumberUtils.formatCardNumber("378282246310005"))
        assertEquals("3600 000000 0009", CardNumberUtils.formatCardNumber("36000000000009", CardNetwork.DINERS))
        assertTrue(CardNumberUtils.isValidLuhn("4111111111111111"))
        assertFalse(CardNumberUtils.isValidLuhn("0000000000000000"))
    }

    @Test
    fun `validates Indian IDs, Verhoeff checksum, IFSC, EPIC, and BIP39 seed format`() {
        // Compute a valid 12-digit synthetic test sequence passing Verhoeff
        val prefix11 = "20000000000"
        val validCheckDigit = (0..9).first { d -> DocumentValidators.isValidVerhoeff(prefix11 + d) }
        val syntheticAadhaar = prefix11 + validCheckDigit

        assertTrue(DocumentValidators.validateAadhaar(syntheticAadhaar).isValid)
        // Corrupt last digit -> must fail Verhoeff
        val wrongDigit = (validCheckDigit + 1) % 10
        assertFalse(DocumentValidators.validateAadhaar(prefix11 + wrongDigit).isValid)

        assertTrue(DocumentValidators.validatePan("ABCDE1234F").isValid)
        assertFalse(DocumentValidators.validatePan("12345ABCDE").isValid)

        assertTrue(DocumentValidators.validateIfsc("TEST0001234").isValid)
        assertFalse(DocumentValidators.validateIfsc("TEST1001234").isValid)

        assertTrue(DocumentValidators.validateEpic("ABC1234567").isValid)
        assertFalse(DocumentValidators.validateEpic("12345").isValid)

        assertTrue(DocumentValidators.validateUpiId("user.name@okbank").isValid)
        assertTrue(
            DocumentValidators.validateSeedPhrase(
                "wordone wordtwo wordthree wordfour wordfive wordsix wordseven wordeight wordnine wordten wordeleven wordtwelve"
            ).isValid
        )
        assertFalse(DocumentValidators.validateSeedPhrase("only three words").isValid)
    }

    @Test
    fun `BxbnBinaryIndex performs O(log n) 8-to-6 lookup, handles range edges, and verifies signatures`() {
        val entries = listOf(
            BinEntry(bin = "400000", rangeEnd = "400009", bankName = "Test Bank Alpha", network = "VISA", cardType = "CREDIT", country = "IN"),
            BinEntry(bin = "40000510", rangeEnd = "40000520", bankName = "Specific Co-Brand", network = "VISA", cardType = "CREDIT", tier = "Platinum"),
            BinEntry(bin = "600000", rangeEnd = "600000", bankName = "Test RuPay Issuer", network = "RUPAY", cardType = "DEBIT"),
            BinEntry(bin = "370000", rangeEnd = "370000", bankName = "Test Amex Issuer", network = "AMEX", cardType = "CREDIT")
        )
        val binary = BxbnBinaryIndex.encode(entries, datasetVersion = 202611, isSampleOnly = true)
        val index = BxbnBinaryIndex.decode(binary)

        var overrideMap = mapOf("600000" to ("My Custom RuPay Bank" to CardCategory.PREPAID))
        val engine = BinLookupEngine(index) { overrideMap }

        // 8-digit range edge checks
        assertEquals("Specific Co-Brand", engine.lookup("4000 0510 0000 0000").bankName)
        assertEquals(8, engine.lookup("4000 0520 9999 9999").matchedPrefixLength)

        // Fallback to 6-digit range outside 8-digit range
        val fallback = engine.lookup("4000 0521 0000 0000")
        assertEquals("Test Bank Alpha", fallback.bankName)
        assertEquals(6, fallback.matchedPrefixLength)

        // User local override wins over asset index
        val overridden = engine.lookup("6000 0011 2233 4455")
        assertEquals("My Custom RuPay Bank", overridden.bankName)
        assertEquals(CardCategory.PREPAID, overridden.suggestedCategory)
        assertTrue(overridden.isUserOverride)

        // Bit flip in binary triggers CRC check failure
        val corrupted = binary.copyOf()
        corrupted[binary.lastIndex] = (corrupted[binary.lastIndex].toInt() xor 0x01).toByte()
        var crcFailed = false
        try {
            BxbnBinaryIndex.decode(corrupted)
        } catch (_: Exception) {
            crcFailed = true
        }
        assertTrue("Corrupted BXBN CRC must fail", crcFailed)

        // Signed dataset ECDSA verification
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(kp.private)
            update(binary)
        }.sign()
        assertTrue(SignedBinDatasetVerifier.verifyDetachedSignature(binary, sig, kp.public))
        assertFalse(SignedBinDatasetVerifier.verifyDetachedSignature(corrupted, sig, kp.public))
    }

    @Test
    fun `CardOcrParser and EmvTlvParser parse test inputs cleanly`() {
        val cardDraft = CardOcrParser.parseFromLines(
            listOf("SAMPLE BANK", "4111 1111 1111 1111", "VALID THRU 09/28", "ALEX MERCER")
        )
        assertNotNull(cardDraft)
        assertEquals("4111111111111111", cardDraft?.cardNumber)
        assertEquals("09/28", cardDraft?.expiryMmYy)
        assertEquals("ALEX MERCER", cardDraft?.holderName)

        assertNull(CardOcrParser.parseFromLines(listOf("4111 1111 1111 1112")))

        val idDraft = CardOcrParser.parseIdFromLines(listOf("INCOME TAX", "ABCDE1234F"))
        assertEquals("pan_card", idDraft?.detectedTypeHint)
        assertEquals("ABCDE1234F", idDraft?.primaryIdNumber)

        val track2 = byteArrayOf(
            0x70, 0x12, 0x57, 0x10,
            0x41, 0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x11,
            0xD2.toByte(), 0x81.toByte(), 0x12, 0x01, 0x00, 0x00, 0x00, 0x0F,
            0x90.toByte(), 0x00
        )
        val emv = EmvTlvParser.parseCardDataFromResponses(listOf(track2))
        assertEquals("4111111111111111", emv?.cardNumber)
        assertEquals("11/28", emv?.expiryMmYy)
        assertEquals(CardNetwork.VISA, emv?.network)
    }

    @Test
    fun `PassphraseGenerator produces offline diceware phrases`() {
        val phrase = PassphraseGenerator.generate(5)
        assertEquals(5, phrase.split("-").size)
        assertTrue(PassphraseGenerator.evaluateStrengthScore("correct-horse-battery-99!") >= 75)
    }

    @Test
    fun `OfflineBinDetector validates lengths, Luhn, waterfall CSV lookup, bank colors, and overrides`() {
        val sampleCsv = """
            bin,bank_name,network,card_type
            437551,HDFC BANK LTD,VISA,CREDIT
            414709,INDUSIND BANK,VISA,CREDIT
            41470900,CHASE SAPPHIRE,VISA,CREDIT
            652150,STATE BANK OF INDIA,RUPAY,DEBIT
            378282,AMERICAN EXPRESS,AMEX,CREDIT
        """.trimIndent()

        val detector = OfflineBinDetector()
        detector.loadFromCsvStream(sampleCsv.byteInputStream())

        // Incomplete input shows bank match immediately after 6 digits without marking valid yet
        val partial = detector.analyzeCard("43755199")
        assertEquals(CardValidationStatus.INCOMPLETE, partial.status)
        assertEquals("HDFC Bank", partial.bankName)
        assertEquals(OfflineBinDetector.MIDNIGHT_NAVY_HEX, partial.cardFaceHex)

        // Valid 16-digit Visa with Luhn checksum + known CSV BIN (437551 000000000 + Luhn check digit)
        val validHdfc = appendLuhnCheck("437551000000000")
        val knownRes = detector.analyzeCard(validHdfc)
        assertEquals(CardValidationStatus.VALID_KNOWN_BANK, knownRes.status)
        assertEquals(CardNetwork.VISA, knownRes.network)
        assertEquals("HDFC Bank", knownRes.bankName)
        assertEquals(OfflineBinDetector.MIDNIGHT_NAVY_HEX, knownRes.cardFaceHex)

        // 1-digit typo -> INVALID_NUMBER
        val badDigit = validHdfc.dropLast(1) + ((validHdfc.last().digitToInt() + 1) % 10)
        assertEquals(CardValidationStatus.INVALID_NUMBER, detector.analyzeCard(badDigit).status)

        // 8-digit waterfall beats 6-digit prefix
        val valid8 = appendLuhnCheck("414709000000000")
        assertEquals("Chase", detector.analyzeCard(valid8).bankName)
        val valid6 = appendLuhnCheck("414709990000000")
        val resIndus = detector.analyzeCard(valid6)
        assertEquals("IndusInd Bank", resIndus.bankName)
        assertEquals(OfflineBinDetector.OXBLOOD_HEX, resIndus.cardFaceHex)

        // Amex 15-digit valid
        assertEquals(CardValidationStatus.VALID_KNOWN_BANK, detector.analyzeCard("378282246310005").status)

        // Unseen BIN passing Luhn -> VALID_UNKNOWN_BANK, then register override -> VALID_KNOWN_BANK
        val unknownPan = appendLuhnCheck("499999000000000")
        assertEquals(CardValidationStatus.VALID_UNKNOWN_BANK, detector.analyzeCard(unknownPan).status)
        detector.registerLocalOverride(unknownPan, "Kotak Mahindra", "CREDIT")
        val afterOverride = detector.analyzeCard(unknownPan)
        assertEquals(CardValidationStatus.VALID_KNOWN_BANK, afterOverride.status)
        assertTrue(afterOverride.isLocalOverride)
        assertEquals("Kotak Mahindra", afterOverride.bankName)
        assertEquals(OfflineBinDetector.BURNISHED_BRONZE_HEX, afterOverride.cardFaceHex)
    }

    private fun appendLuhnCheck(prefixWithoutCheck: String): String {
        for (d in '0'..'9') {
            val candidate = prefixWithoutCheck + d
            if (CardNumberUtils.isValidLuhn(candidate)) return candidate
        }
        error("Unable to compute check digit")
    }
}
