package com.bxb.core.cards

import kotlinx.serialization.Serializable
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.PublicKey
import java.security.Signature
import java.util.zip.CRC32
import kotlin.math.abs

@Serializable
data class BinEntry(
    val bin: String,
    val rangeEnd: String = bin,
    val bankName: String,
    val network: String,
    val cardType: String,
    val tier: String = "",
    val country: String = "",
    val helpline: String = ""
)

data class BinLookupResult(
    val bankName: String,
    val network: CardNetwork,
    val suggestedCategory: CardCategory?,
    val tier: String = "",
    val country: String = "",
    val helpline: String = "",
    val matchedPrefixLength: Int = 0,
    val isUserOverride: Boolean = false
)

data class BankDirectoryItem(
    val name: String,
    val country: String,
    val monogram: String,
    val accentArgb: Long
)

/**
 * Compact sorted binary BIN/IIN range index engine (BXBN v1).
 * Runtime lookup executes in O(log n) binary search on sorted 8-digit then 6-digit range tables
 * in under 5 ms with zero network access.
 *
 * File binary layout:
 *  Header (24 bytes):
 *   [0..3]   Magic "BXBN"
 *   [4]      Version = 0x01
 *   [5]      Flags (0x01 = Sample/Test only, 0x02 = Commercial Licensed)
 *   [6..7]   Reserved
 *   [8..11]  datasetVersion (int BE)
 *   [12..15] entryCount (int BE)
 *   [16..19] stringPoolOffset (int BE)
 *   [20..23] CRC32 checksum over bytes [24..end]
 *  Entries (entryCount * 24 bytes, sorted by prefixLen DESC then rangeStart ASC):
 *   [0..7]   rangeStart (Long BE normalized to 8 digits: 6-digit BIN padded with 00..99)
 *   [8..15]  rangeEnd (Long BE)
 *   [16..19] stringPoolIndex (offset in bytes relative to stringPoolOffset)
 *   [20]     prefixLen (8 or 6)
 *   [21]     networkOrdinal
 *   [22]     categoryOrdinal (0=CREDIT, 1=DEBIT, 2=PREPAID, 255=UNKNOWN)
 *   [23]     reserved
 *  String pool: UTF-8 records encoded per entry as "bankName\tcountry\ttier\thelpline\n"
 */
class BxbnBinaryIndex private constructor(
    val datasetVersion: Int,
    val isSampleDataset: Boolean,
    private val entries8: List<RangeRecord>,
    private val entries6: List<RangeRecord>
) {
    private data class RangeRecord(
        val start: Long,
        val end: Long,
        val network: CardNetwork,
        val category: CardCategory?,
        val bankName: String,
        val country: String,
        val tier: String,
        val helpline: String
    )

    fun lookup(rawCardNumber: String): BinLookupResult {
        val digits = CardNumberUtils.digitsOnly(rawCardNumber)
        val detectedNetwork = CardNumberUtils.detectNetwork(digits)

        if (digits.length >= 8) {
            val num8 = digits.take(8).toLongOrNull()
            if (num8 != null) {
                binarySearchRange(entries8, num8)?.let { rec ->
                    return BinLookupResult(
                        bankName = rec.bankName,
                        network = if (rec.network != CardNetwork.UNKNOWN) rec.network else detectedNetwork,
                        suggestedCategory = rec.category,
                        tier = rec.tier,
                        country = rec.country,
                        helpline = rec.helpline,
                        matchedPrefixLength = 8
                    )
                }
            }
        }

        if (digits.length >= 6) {
            val num8Padded = (digits.take(6) + "00").toLongOrNull()
            if (num8Padded != null) {
                binarySearchRange(entries6, num8Padded)?.let { rec ->
                    return BinLookupResult(
                        bankName = rec.bankName,
                        network = if (rec.network != CardNetwork.UNKNOWN) rec.network else detectedNetwork,
                        suggestedCategory = rec.category,
                        tier = rec.tier,
                        country = rec.country,
                        helpline = rec.helpline,
                        matchedPrefixLength = 6
                    )
                }
            }
        }

        return BinLookupResult(
            bankName = "",
            network = detectedNetwork,
            suggestedCategory = null
        )
    }

    private fun binarySearchRange(list: List<RangeRecord>, target: Long): RangeRecord? {
        var lo = 0
        var hi = list.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val rec = list[mid]
            when {
                target < rec.start -> hi = mid - 1
                target > rec.end -> lo = mid + 1
                else -> return rec
            }
        }
        return null
    }

    companion object {
        private val MAGIC = byteArrayOf('B'.code.toByte(), 'X'.code.toByte(), 'B'.code.toByte(), 'N'.code.toByte())
        const val HEADER_LEN = 24
        const val ENTRY_BYTES = 24
        const val FLAG_SAMPLE_ONLY: Byte = 0x01

        fun encode(
            entries: List<BinEntry>,
            datasetVersion: Int,
            isSampleOnly: Boolean = true
        ): ByteArray {
            val records8 = mutableListOf<RangeRecord>()
            val records6 = mutableListOf<RangeRecord>()

            entries.forEach { entry ->
                val startDigits = CardNumberUtils.digitsOnly(entry.bin)
                val endDigits = CardNumberUtils.digitsOnly(entry.rangeEnd.ifBlank { entry.bin })
                if (startDigits.length < 6) return@forEach

                val prefixLen = if (startDigits.length >= 8) 8 else 6
                val startNorm = startDigits.take(prefixLen).padEnd(8, '0').toLong()
                val endNorm = endDigits.take(prefixLen).padEnd(8, '9').toLong()
                val net = runCatching { CardNetwork.valueOf(entry.network.uppercase()) }.getOrDefault(CardNetwork.UNKNOWN)
                val cat = when (entry.cardType.uppercase()) {
                    "CREDIT" -> CardCategory.CREDIT
                    "DEBIT" -> CardCategory.DEBIT
                    "PREPAID", "FOREX" -> CardCategory.PREPAID
                    else -> null
                }
                val rec = RangeRecord(
                    start = minOf(startNorm, endNorm),
                    end = maxOf(startNorm, endNorm),
                    network = net,
                    category = cat,
                    bankName = entry.bankName.replace('\t', ' ').replace('\n', ' '),
                    country = entry.country.replace('\t', ' ').replace('\n', ' '),
                    tier = entry.tier.replace('\t', ' ').replace('\n', ' '),
                    helpline = entry.helpline.replace('\t', ' ').replace('\n', ' ')
                )
                if (prefixLen == 8) records8 += rec else records6 += rec
            }

            records8.sortBy { it.start }
            records6.sortBy { it.start }
            val allSorted = (records8.map { 8 to it } + records6.map { 6 to it })

            val stringPoolStream = java.io.ByteArrayOutputStream()
            val offsets = ArrayList<Int>(allSorted.size)
            for ((_, rec) in allSorted) {
                offsets += stringPoolStream.size()
                val line = "${rec.bankName}\t${rec.country}\t${rec.tier}\t${rec.helpline}\n"
                stringPoolStream.write(line.toByteArray(Charsets.UTF_8))
            }
            val stringPoolBytes = stringPoolStream.toByteArray()
            val entryCount = allSorted.size
            val stringPoolOffset = HEADER_LEN + entryCount * ENTRY_BYTES
            val totalLen = stringPoolOffset + stringPoolBytes.size

            val bodyBuf = ByteBuffer.allocate(totalLen - HEADER_LEN)
            allSorted.forEachIndexed { idx, (prefLen, rec) ->
                bodyBuf.putLong(rec.start)
                bodyBuf.putLong(rec.end)
                bodyBuf.putInt(offsets[idx])
                bodyBuf.put(prefLen.toByte())
                bodyBuf.put(rec.network.ordinal.toByte())
                val catOrd = rec.category?.ordinal?.toByte() ?: 0xFF.toByte()
                bodyBuf.put(catOrd)
                bodyBuf.put(0.toByte())
            }
            bodyBuf.put(stringPoolBytes)
            val bodyArray = bodyBuf.array()

            val crc = CRC32().apply { update(bodyArray) }.value.toInt()
            val out = ByteBuffer.allocate(totalLen).apply {
                put(MAGIC)
                put(0x01.toByte())
                put(if (isSampleOnly) FLAG_SAMPLE_ONLY else 0x02.toByte())
                putShort(0)
                putInt(datasetVersion)
                putInt(entryCount)
                putInt(stringPoolOffset)
                putInt(crc)
                put(bodyArray)
            }
            return out.array()
        }

        fun decode(stream: InputStream): BxbnBinaryIndex = decode(stream.readBytes())

        fun decode(bytes: ByteArray): BxbnBinaryIndex {
            require(bytes.size >= HEADER_LEN) { "Truncated BXBN file." }
            for (i in MAGIC.indices) {
                require(bytes[i] == MAGIC[i]) { "Invalid BXBN magic header." }
            }
            val buf = ByteBuffer.wrap(bytes)
            buf.position(4)
            val version = buf.get().toInt() and 0xFF
            require(version == 1) { "Unsupported BXBN version: $version" }
            val flags = buf.get()
            buf.short // reserved
            val datasetVersion = buf.getInt()
            val entryCount = buf.getInt()
            val stringPoolOffset = buf.getInt()
            val expectedCrc = buf.getInt()

            require(entryCount >= 0 && stringPoolOffset == HEADER_LEN + entryCount * ENTRY_BYTES) {
                "Corrupted BXBN offsets."
            }
            val actualCrc = CRC32().apply { update(bytes, HEADER_LEN, bytes.size - HEADER_LEN) }.value.toInt()
            require(actualCrc == expectedCrc) { "BXBN checksum verification failed." }

            val rec8 = ArrayList<RangeRecord>()
            val rec6 = ArrayList<RangeRecord>()

            repeat(entryCount) {
                val start = buf.getLong()
                val end = buf.getLong()
                val strOffset = buf.getInt()
                val prefLen = buf.get().toInt() and 0xFF
                val netOrd = buf.get().toInt() and 0xFF
                val catOrd = buf.get().toInt() and 0xFF
                buf.get() // reserved

                val absPos = stringPoolOffset + strOffset
                var lineEnd = absPos
                while (lineEnd < bytes.size && bytes[lineEnd] != '\n'.code.toByte()) {
                    lineEnd++
                }
                val parts = String(bytes, absPos, lineEnd - absPos, Charsets.UTF_8).split('\t')
                val record = RangeRecord(
                    start = start,
                    end = end,
                    network = CardNetwork.entries.getOrElse(netOrd) { CardNetwork.UNKNOWN },
                    category = if (catOrd in CardCategory.entries.indices) CardCategory.entries[catOrd] else null,
                    bankName = parts.getOrElse(0) { "" },
                    country = parts.getOrElse(1) { "" },
                    tier = parts.getOrElse(2) { "" },
                    helpline = parts.getOrElse(3) { "" }
                )
                if (prefLen == 8) rec8 += record else rec6 += record
            }

            return BxbnBinaryIndex(
                datasetVersion = datasetVersion,
                isSampleDataset = (flags.toInt() and FLAG_SAMPLE_ONLY.toInt()) != 0,
                entries8 = rec8,
                entries6 = rec6
            )
        }
    }
}

/**
 * Signed BIN dataset import verifier (rejects unsigned or tampered external .bxbn bundles).
 */
object SignedBinDatasetVerifier {
    fun verifyDetachedSignature(
        datasetBytes: ByteArray,
        signatureBytes: ByteArray,
        publicKey: PublicKey,
        algorithm: String = "SHA256withECDSA"
    ): Boolean {
        if (signatureBytes.isEmpty()) return false
        return runCatching {
            val sig = Signature.getInstance(algorithm)
            sig.initVerify(publicKey)
            sig.update(datasetBytes)
            sig.verify(signatureBytes)
        }.getOrDefault(false)
    }
}

/**
 * Offline issuer lookup combining:
 * 1. Local encrypted user override table (6-to-8-digit prefixes saved on-device)
 * 2. O(log n) sorted binary BIN range index (BXBN v1)
 * 3. Instant network detection + curated monogram directory (no external logos).
 */
class BinLookupEngine(
    private val index: BxbnBinaryIndex,
    private val userOverridesProvider: () -> Map<String, Pair<String, CardCategory?>> = { emptyMap() }
) {
    val datasetVersion: Int get() = index.datasetVersion
    val isSampleDataset: Boolean get() = index.isSampleDataset

    fun lookup(rawCardNumber: String): BinLookupResult {
        val digits = CardNumberUtils.digitsOnly(rawCardNumber)
        val network = CardNumberUtils.detectNetwork(digits)
        val overrides = userOverridesProvider()

        if (digits.length >= 8) {
            overrides[digits.take(8)]?.let { (bank, cat) ->
                return BinLookupResult(bank, network, cat, matchedPrefixLength = 8, isUserOverride = true)
            }
        }
        if (digits.length >= 6) {
            overrides[digits.take(6)]?.let { (bank, cat) ->
                return BinLookupResult(bank, network, cat, matchedPrefixLength = 6, isUserOverride = true)
            }
        }

        return index.lookup(digits)
    }

    companion object {
        fun fromEntries(
            entries: List<BinEntry>,
            datasetVersion: Int = 1,
            isSampleOnly: Boolean = true,
            overrides: () -> Map<String, Pair<String, CardCategory?>> = { emptyMap() }
        ): BinLookupEngine {
            val bytes = BxbnBinaryIndex.encode(entries, datasetVersion, isSampleOnly)
            return BinLookupEngine(BxbnBinaryIndex.decode(bytes), overrides)
        }

        fun generateIssuerMonogram(bankName: String): Pair<String, Long> {
            val clean = bankName.trim()
            if (clean.isEmpty()) return "BX" to 0xFFB86B35L
            val words = clean.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            val initials = when {
                words.size >= 2 -> "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
                words[0].length >= 2 -> words[0].take(2).uppercase()
                else -> words[0].uppercase()
            }
            val palette = longArrayOf(
                0xFF2C3E50L, 0xFF3B6E52L, 0xFF7D4E2DL,
                0xFF3A4F41L, 0xFF4A3F55L, 0xFF2A3439L
            )
            val color = palette[abs(clean.hashCode()) % palette.size]
            return initials to color
        }

        val curatedBankDirectory: List<BankDirectoryItem> by lazy {
            listOf(
                "HDFC Bank" to "India",
                "State Bank of India (SBI)" to "India",
                "ICICI Bank" to "India",
                "Axis Bank" to "India",
                "Kotak Mahindra Bank" to "India",
                "IndusInd Bank" to "India",
                "IDFC FIRST Bank" to "India",
                "YES Bank" to "India",
                "Federal Bank" to "India",
                "Bank of Baroda" to "India",
                "Punjab National Bank" to "India",
                "Canara Bank" to "India",
                "Union Bank of India" to "India",
                "RBL Bank" to "India",
                "AU Small Finance Bank" to "India",
                "American Express" to "Global",
                "Chase" to "US",
                "Citibank" to "Global",
                "Bank of America" to "US",
                "Capital One" to "US",
                "Wells Fargo" to "US",
                "HSBC" to "Global",
                "Standard Chartered" to "Global",
                "Barclays" to "UK",
                "Revolut" to "Global",
                "Monzo" to "UK",
                "DBS Bank" to "SG/IN"
            ).map { (name, country) ->
                val (mono, argb) = generateIssuerMonogram(name)
                BankDirectoryItem(name, country, mono, argb)
            }
        }
    }
}
