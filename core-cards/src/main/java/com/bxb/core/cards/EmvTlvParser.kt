package com.bxb.core.cards

data class EmvCardReadResult(
    val cardNumber: String,
    val expiryMmYy: String,
    val network: CardNetwork,
    val applicationLabel: String
)

/**
 * Pure Kotlin ISO 7816-4 / EMV BER-TLV parser (zero Android framework dependencies).
 */
object EmvTlvParser {

    fun parseCardDataFromResponses(apduResponses: List<ByteArray>): EmvCardReadResult? {
        var pan: String? = null
        var expiryMmYy: String? = null
        var appLabel = ""

        for (response in apduResponses) {
            val tlvs = extractFlatTlvs(response)
            if (pan.isNullOrBlank()) {
                tlvs["5A"]?.let { panBytes ->
                    val rawPan = bcdToString(panBytes).trimEnd('F', 'f')
                    if (rawPan.length in 13..19 && rawPan.all { it.isDigit() }) {
                        pan = rawPan
                    }
                }
            }
            if (pan.isNullOrBlank() || expiryMmYy.isNullOrBlank()) {
                tlvs["57"]?.let { track2Bytes ->
                    val track2 = bcdToString(track2Bytes).uppercase()
                    val sepIndex = track2.indexOf('D')
                    if (sepIndex > 0) {
                        val trackPan = track2.substring(0, sepIndex).filter { it.isDigit() }
                        if (pan.isNullOrBlank() && trackPan.length in 13..19) {
                            pan = trackPan
                        }
                        if (expiryMmYy.isNullOrBlank() && sepIndex + 4 < track2.length) {
                            val yy = track2.substring(sepIndex + 1, sepIndex + 3)
                            val mm = track2.substring(sepIndex + 3, sepIndex + 5)
                            if (mm.all { it.isDigit() } && yy.all { it.isDigit() }) {
                                expiryMmYy = "$mm/$yy"
                            }
                        }
                    }
                }
            }
            if (expiryMmYy.isNullOrBlank()) {
                tlvs["5F24"]?.let { expBytes ->
                    val yymmdd = bcdToString(expBytes)
                    if (yymmdd.length >= 4) {
                        val yy = yymmdd.substring(0, 2)
                        val mm = yymmdd.substring(2, 4)
                        if (mm.all { it.isDigit() } && yy.all { it.isDigit() }) {
                            expiryMmYy = "$mm/$yy"
                        }
                    }
                }
            }
            if (appLabel.isBlank()) {
                tlvs["50"]?.let { labelBytes ->
                    appLabel = labelBytes.toString(Charsets.US_ASCII).trim()
                }
            }
        }

        val resolvedPan = pan ?: return null
        return EmvCardReadResult(
            cardNumber = resolvedPan,
            expiryMmYy = expiryMmYy.orEmpty(),
            network = CardNumberUtils.detectNetwork(resolvedPan),
            applicationLabel = appLabel
        )
    }

    fun extractAidCandidates(ppseResponse: ByteArray): List<ByteArray> {
        val aids = mutableListOf<ByteArray>()
        var i = 0
        while (i < ppseResponse.size - 2) {
            if (ppseResponse[i] == 0x4F.toByte()) {
                val len = ppseResponse[i + 1].toInt() and 0xFF
                if (len in 5..16 && i + 2 + len <= ppseResponse.size) {
                    aids.add(ppseResponse.copyOfRange(i + 2, i + 2 + len))
                    i += 2 + len
                    continue
                }
            }
            i++
        }
        return aids
    }

    fun extractFlatTlvs(data: ByteArray): Map<String, ByteArray> {
        val result = mutableMapOf<String, ByteArray>()
        parseTlvRecursive(data, 0, data.size, result)
        return result
    }

    private fun parseTlvRecursive(
        data: ByteArray,
        start: Int,
        end: Int,
        out: MutableMap<String, ByteArray>
    ) {
        var idx = start
        while (idx < end - 1) {
            val firstTag = data[idx].toInt() and 0xFF
            if (firstTag == 0x00 || firstTag == 0xFF) {
                idx++
                continue
            }
            if (idx == end - 2 && firstTag == 0x90 && (data[idx + 1].toInt() and 0xFF) == 0x00) {
                break
            }
            val isConstructed = (firstTag and 0x20) != 0
            val tagHex = if ((firstTag and 0x1F) == 0x1F && idx + 1 < end) {
                val t = "%02X%02X".format(firstTag, data[idx + 1].toInt() and 0xFF)
                idx += 2
                t
            } else {
                val t = "%02X".format(firstTag)
                idx += 1
                t
            }
            if (idx >= end) break

            var len = data[idx].toInt() and 0xFF
            idx += 1
            if ((len and 0x80) != 0) {
                val numLenBytes = len and 0x7F
                if (numLenBytes == 0 || numLenBytes > 2 || idx + numLenBytes > end) break
                len = 0
                repeat(numLenBytes) {
                    len = (len shl 8) or (data[idx].toInt() and 0xFF)
                    idx += 1
                }
            }
            if (len < 0 || idx + len > end) break

            val value = data.copyOfRange(idx, idx + len)
            out[tagHex] = value
            if (isConstructed) {
                parseTlvRecursive(data, idx, idx + len, out)
            }
            idx += len
        }
    }

    fun bcdToString(bytes: ByteArray): String = buildString {
        for (b in bytes) {
            append("%02X".format(b.toInt() and 0xFF))
        }
    }
}
