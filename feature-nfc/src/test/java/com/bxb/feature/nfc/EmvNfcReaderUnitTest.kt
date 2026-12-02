package com.bxb.feature.nfc

import com.bxb.core.cards.CardNetwork
import com.bxb.core.cards.EmvTlvParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmvNfcReaderUnitTest {

    @Test
    fun `constructs standard ISO 7816-4 SELECT AID and READ RECORD APDUs and validates SW 9000`() {
        val visaAid = byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x03, 0x10, 0x10)
        val select = EmvNfcReader.selectAidCommand(visaAid)
        assertArrayEquals(
            byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, 0x07, 0xA0.toByte(), 0x00, 0x00, 0x00, 0x03, 0x10, 0x10, 0x00),
            select
        )

        val readRec = EmvNfcReader.readRecordCommand(sfi = 2, record = 3)
        // P2 = (2 << 3) | 4 = 20 = 0x14
        assertArrayEquals(byteArrayOf(0x00, 0xB2.toByte(), 0x03, 0x14, 0x00), readRec)

        assertTrue(EmvNfcReader.hasSuccessStatusWord(byteArrayOf(0x70, 0x00, 0x90.toByte(), 0x00)))
        assertFalse(EmvNfcReader.hasSuccessStatusWord(byteArrayOf(0x6A.toByte(), 0x82.toByte())))
        assertFalse(EmvNfcReader.hasSuccessStatusWord(byteArrayOf(0x90.toByte())))

        val sampleTrack2 = byteArrayOf(
            0x70, 0x12, 0x57, 0x10,
            0x55, 0x55, 0x55, 0x55, 0x55, 0x55, 0x44, 0x44,
            0xD3.toByte(), 0x01, 0x22, 0x01, 0x00, 0x00, 0x00, 0x0F,
            0x90.toByte(), 0x00
        )
        val parsed = EmvTlvParser.parseCardDataFromResponses(listOf(sampleTrack2))
        assertEquals(CardNetwork.MASTERCARD, parsed?.network)
        assertEquals("5555555555554444", parsed?.cardNumber)
        assertEquals("12/30", parsed?.expiryMmYy)
    }
}
