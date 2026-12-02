package com.bxb.feature.nfc

import android.nfc.Tag
import android.nfc.tech.IsoDep
import com.bxb.core.cards.EmvCardReadResult
import com.bxb.core.cards.EmvTlvParser

/**
 * Contactless ISO-DEP EMV chip reader delegating APDU TLV parsing to :core-cards.
 */
object EmvNfcReader {

    private val SELECT_PPSE = byteArrayOf(
        0x00, 0xA4.toByte(), 0x04, 0x00, 0x0E,
        '2'.code.toByte(), 'P'.code.toByte(), 'A'.code.toByte(), 'Y'.code.toByte(),
        '.'.code.toByte(), 'S'.code.toByte(), 'Y'.code.toByte(), 'S'.code.toByte(),
        '.'.code.toByte(), 'D'.code.toByte(), 'D'.code.toByte(), 'F'.code.toByte(),
        '0'.code.toByte(), '1'.code.toByte(), 0x00
    )

    private val COMMON_FALLBACK_AIDS = listOf(
        byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x03, 0x10, 0x10), // Visa
        byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x04, 0x10, 0x10), // Mastercard
        byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x05, 0x24, 0x10, 0x10), // RuPay
        byteArrayOf(0xA0.toByte(), 0x00, 0x00, 0x00, 0x25, 0x01)        // Amex
    )

    private val GPO_DEFAULT = byteArrayOf(
        0x80.toByte(), 0xA8.toByte(), 0x00, 0x00, 0x02, 0x83.toByte(), 0x00, 0x00
    )

    fun readTag(tag: Tag): EmvCardReadResult? {
        val isoDep = IsoDep.get(tag) ?: return null
        return try {
            isoDep.timeout = 2500
            isoDep.connect()

            val collectedResponses = mutableListOf<ByteArray>()
            val ppseResp = transceiveOrNull(isoDep, SELECT_PPSE)
            val candidateAids = if (ppseResp != null) {
                EmvTlvParser.extractAidCandidates(ppseResp) + COMMON_FALLBACK_AIDS
            } else {
                COMMON_FALLBACK_AIDS
            }

            for (aid in candidateAids) {
                val selectAid = selectAidCommand(aid)
                val selectResp = transceiveOrNull(isoDep, selectAid) ?: continue
                collectedResponses += selectResp

                transceiveOrNull(isoDep, GPO_DEFAULT)?.let { collectedResponses += it }

                for (sfi in 1..4) {
                    for (record in 1..5) {
                        val readRec = readRecordCommand(sfi, record)
                        val recResp = transceiveOrNull(isoDep, readRec) ?: continue
                        collectedResponses += recResp
                        EmvTlvParser.parseCardDataFromResponses(collectedResponses)?.let { return it }
                    }
                }
            }
            EmvTlvParser.parseCardDataFromResponses(collectedResponses)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { isoDep.close() }
        }
    }

    fun selectAidCommand(aid: ByteArray): ByteArray =
        byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)

    fun readRecordCommand(sfi: Int, record: Int): ByteArray {
        val p2 = ((sfi shl 3) or 0x04).toByte()
        return byteArrayOf(0x00, 0xB2.toByte(), record.toByte(), p2, 0x00)
    }

    fun hasSuccessStatusWord(resp: ByteArray): Boolean {
        if (resp.size < 2) return false
        val sw1 = resp[resp.size - 2].toInt() and 0xFF
        val sw2 = resp[resp.size - 1].toInt() and 0xFF
        return sw1 == 0x90 && sw2 == 0x00
    }

    private fun transceiveOrNull(isoDep: IsoDep, command: ByteArray): ByteArray? {
        val resp = runCatching { isoDep.transceive(command) }.getOrNull() ?: return null
        return if (hasSuccessStatusWord(resp)) resp else null
    }
}
