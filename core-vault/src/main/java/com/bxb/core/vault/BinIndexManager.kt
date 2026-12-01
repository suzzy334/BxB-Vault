package com.bxb.core.vault

import android.content.Context
import com.bxb.core.cards.BinInfo
import com.bxb.core.cards.BinLookupEngine
import com.bxb.core.cards.BxbnBinaryIndex
import com.bxb.core.cards.CardCategory
import com.bxb.core.cards.OfflineBinDetector
import com.bxb.core.cards.SignedBinDatasetVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec

/**
 * Loads both the CSV-backed [OfflineBinDetector] (`assets/bin_lookup.csv`) and the O(log n)
 * BXBN binary BIN index fallback (`custom_signed.bxbn` or `sample_bin_index.bxbn`).
 */
class BinIndexManager(private val context: Context) {

    private val customBinFile: File
        get() = File(File(context.noBackupFilesDir, "bin").apply { mkdirs() }, "custom_signed.bxbn")

    private val baseIndex: BxbnBinaryIndex by lazy {
        val custom = customBinFile
        if (custom.exists()) {
            runCatching { custom.inputStream().use { BxbnBinaryIndex.decode(it) } }.getOrNull()
        } else {
            null
        } ?: context.assets.open("sample_bin_index.bxbn").use { BxbnBinaryIndex.decode(it) }
    }

    @Volatile
    private var activeIndexOverride: BxbnBinaryIndex? = null

    fun createEngine(overridesProvider: () -> Map<String, Pair<String, CardCategory?>>): BinLookupEngine {
        val index = activeIndexOverride ?: baseIndex
        return BinLookupEngine(index, overridesProvider)
    }

    suspend fun createOfflineBinDetector(
        savedOverrides: Map<String, BinInfo> = emptyMap(),
        binaryOverridesProvider: () -> Map<String, Pair<String, CardCategory?>> = { emptyMap() }
    ): OfflineBinDetector = withContext(Dispatchers.IO) {
        val fallbackEngine = createEngine(binaryOverridesProvider)
        OfflineBinDetector(fallbackBinaryEngine = fallbackEngine).apply {
            runCatching {
                context.assets.open("bin_lookup.csv").use { stream ->
                    loadFromCsvStream(stream, savedOverrides)
                }
            }.onFailure {
                updateLocalOverrides(savedOverrides)
            }
        }
    }

    suspend fun importSignedDataset(
        datasetBytes: ByteArray,
        signatureBytes: ByteArray,
        trustedPublicKeyDer: ByteArray
    ): BxbnBinaryIndex = withContext(Dispatchers.IO) {
        val pubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(trustedPublicKeyDer))
        require(SignedBinDatasetVerifier.verifyDetachedSignature(datasetBytes, signatureBytes, pubKey)) {
            "BIN dataset signature verification failed. Unsigned or corrupted pack rejected."
        }
        val decoded = BxbnBinaryIndex.decode(datasetBytes)
        customBinFile.writeBytes(datasetBytes)
        activeIndexOverride = decoded
        decoded
    }

    fun currentDatasetInfo(): Pair<Int, Boolean> {
        val idx = activeIndexOverride ?: baseIndex
        return idx.datasetVersion to idx.isSampleDataset
    }
}
