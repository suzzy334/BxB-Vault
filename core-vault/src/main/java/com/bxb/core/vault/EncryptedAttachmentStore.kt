package com.bxb.core.vault

import android.content.Context
import android.media.MediaDataSource
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.bxb.core.crypto.AesGcmCipher
import com.bxb.core.crypto.BxBStreamCipher
import com.bxb.core.crypto.HkdfSha256
import com.bxb.core.crypto.SensitiveBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

/**
 * Stores arbitrary files (PDFs, Word, PPT, eBooks, full-resolution lossless photos, videos, audio)
 * under context.noBackupFilesDir/vault_blobs/<uuid>.bxba encrypted via BxBStreamCipher (BXBS1 chunked AES-256-GCM)
 * with unique random 256-bit FileKeys wrapped by HKDF(VMK, "bxb.attachment.wrap.v1|<uuid>").
 */
class EncryptedAttachmentStore(private val context: Context) {

    private val blobDir: File
        get() = File(context.noBackupFilesDir, "vault_blobs").apply {
            if (!exists()) mkdirs()
        }

    fun blobFile(uuid: String): File = File(blobDir, "$uuid.bxba")

    /**
     * Imports any file from SAF Uri without leaving unencrypted copies on disk.
     * Supports lossless original bytes for photos, videos, PDFs, Word, PPT, books, and any MIME type.
     */
    suspend fun sealFromUri(
        vmk: ByteArray,
        attachmentDao: AttachmentDao,
        itemId: Long,
        uri: Uri,
        explicitKind: AttachmentKind? = null,
        preserveExactOriginalBytes: Boolean = true
    ): VaultAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val displayName = resolveDisplayName(uri) ?: "attachment_${System.currentTimeMillis()}"
        val kind = explicitKind ?: inferKind(mime, displayName)

        if (!preserveExactOriginalBytes && mime.startsWith("image/")) {
            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Cannot read image URI.")
            val sanitized = stripImageExifInRam(rawBytes, mime)
            SensitiveBuffer.wipe(rawBytes)
            return@withContext sealFromBytes(
                vmk = vmk,
                attachmentDao = attachmentDao,
                itemId = itemId,
                plainBytes = sanitized,
                kind = kind,
                displayName = displayName,
                mimeType = mime,
                losslessPreserved = false
            )
        }

        // Stream directly to encrypted BXBS1 file (safe for multi-hundred-MB videos & lossless photos/books)
        resolver.openInputStream(uri)?.use { stream ->
            sealFromStream(
                vmk = vmk,
                attachmentDao = attachmentDao,
                itemId = itemId,
                inputStream = stream,
                kind = kind,
                displayName = displayName,
                mimeType = mime,
                losslessPreserved = true
            )
        } ?: error("Unable to open selected document.")
    }

    suspend fun sealFromBytes(
        vmk: ByteArray,
        attachmentDao: AttachmentDao,
        itemId: Long,
        plainBytes: ByteArray,
        kind: AttachmentKind,
        displayName: String,
        mimeType: String,
        losslessPreserved: Boolean = true
    ): VaultAttachment = withContext(Dispatchers.IO) {
        sealFromStream(
            vmk = vmk,
            attachmentDao = attachmentDao,
            itemId = itemId,
            inputStream = ByteArrayInputStream(plainBytes),
            kind = kind,
            displayName = displayName,
            mimeType = mimeType,
            losslessPreserved = losslessPreserved
        )
    }

    suspend fun sealFromStream(
        vmk: ByteArray,
        attachmentDao: AttachmentDao,
        itemId: Long,
        inputStream: InputStream,
        kind: AttachmentKind,
        displayName: String,
        mimeType: String,
        losslessPreserved: Boolean = true
    ): VaultAttachment = withContext(Dispatchers.IO) {
        val uuid = UUID.randomUUID().toString()
        val id16 = BxBStreamCipher.attachmentIdTo16Bytes(uuid)
        val fileKey = AesGcmCipher.generateRandomKey256()
        val wrapKey = HkdfSha256.deriveAttachmentWrapKey(vmk, uuid)

        return@withContext try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hashingStream = java.security.DigestInputStream(inputStream, digest)
            val destFile = blobFile(uuid)
            val totalPlain = BxBStreamCipher.encryptStreamToFile(
                fileKey = fileKey,
                attachmentId16 = id16,
                input = hashingStream,
                destFile = destFile
            )
            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val wrapped = AesGcmCipher.encrypt(wrapKey, fileKey, uuid.toByteArray(Charsets.UTF_8))

            val now = System.currentTimeMillis()
            val entity = ItemAttachmentEntity(
                itemId = itemId,
                uuid = uuid,
                kind = kind.name,
                displayName = displayName,
                mimeType = mimeType,
                byteSize = totalPlain,
                losslessPreserved = losslessPreserved,
                sha256Hex = shaHex,
                wrappedFileKeyIvB64 = Base64.getEncoder().encodeToString(wrapped.iv),
                wrappedFileKeyCipherB64 = Base64.getEncoder().encodeToString(wrapped.ciphertext),
                createdAt = now
            )
            val rowId = attachmentDao.insertAttachment(entity)
            entity.copy(id = rowId).toDomain()
        } finally {
            SensitiveBuffer.wipe(fileKey)
            SensitiveBuffer.wipe(wrapKey)
        }
    }

    suspend fun decryptBytes(
        vmk: ByteArray,
        entity: ItemAttachmentEntity,
        maxBytes: Int = 64 * 1024 * 1024
    ): ByteArray = withContext(Dispatchers.IO) {
        val fileKey = unwrapFileKey(vmk, entity)
        return@withContext try {
            BxBStreamCipher.decryptFileToBytes(
                fileKey = fileKey,
                expectedAttachmentId16 = BxBStreamCipher.attachmentIdTo16Bytes(entity.uuid),
                encFile = blobFile(entity.uuid),
                maxBytes = maxBytes
            )
        } finally {
            SensitiveBuffer.wipe(fileKey)
        }
    }

    /**
     * Opens an in-memory random-access MediaDataSource for playing encrypted videos directly
     * without writing plaintext video files to cache or external storage.
     */
    fun openDecryptingVideoDataSource(
        vmk: ByteArray,
        entity: ItemAttachmentEntity
    ): DecryptingMediaDataSource {
        val fileKey = unwrapFileKey(vmk, entity)
        return DecryptingMediaDataSource(
            encFile = blobFile(entity.uuid),
            attachmentId16 = BxBStreamCipher.attachmentIdTo16Bytes(entity.uuid),
            fileKey = fileKey
        )
    }

    suspend fun deletePhysicalBlob(uuid: String) = withContext(Dispatchers.IO) {
        val f = blobFile(uuid)
        if (f.exists()) f.delete()
    }

    fun unwrapFileKey(vmk: ByteArray, entity: ItemAttachmentEntity): ByteArray {
        val wrapKey = HkdfSha256.deriveAttachmentWrapKey(vmk, entity.uuid)
        return try {
            val iv = Base64.getDecoder().decode(entity.wrappedFileKeyIvB64)
            val cipher = Base64.getDecoder().decode(entity.wrappedFileKeyCipherB64)
            AesGcmCipher.decrypt(wrapKey, iv, cipher, entity.uuid.toByteArray(Charsets.UTF_8))
        } finally {
            SensitiveBuffer.wipe(wrapKey)
        }
    }

    private fun stripImageExifInRam(rawBytes: ByteArray, mime: String): ByteArray {
        return runCatching {
            // ExifInterface requires seekable or File/Temp, OR we strip APP1 JPEG segments cleanly in RAM!
            if (mime.equals("image/jpeg", ignoreCase = true) || mime.equals("image/jpg", ignoreCase = true)) {
                stripJpegAppSegmentsInRam(rawBytes)
            } else {
                rawBytes
            }
        }.getOrDefault(rawBytes)
    }

    private fun stripJpegAppSegmentsInRam(jpeg: ByteArray): ByteArray {
        if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return jpeg
        val out = ByteArrayOutputStream(jpeg.size)
        out.write(0xFF)
        out.write(0xD8)
        var pos = 2
        while (pos + 1 < jpeg.size) {
            if (jpeg[pos] != 0xFF.toByte()) break
            val marker = jpeg[pos + 1].toInt() and 0xFF
            if (marker == 0xDA) { // Start of Scan: copy rest verbatim (lossless image data untouched!)
                out.write(jpeg, pos, jpeg.size - pos)
                break
            }
            if (marker == 0xD9 || marker == 0x00 || marker in 0xD0..0xD7) {
                out.write(jpeg, pos, 2)
                pos += 2
                continue
            }
            if (pos + 3 >= jpeg.size) break
            val segLen = ((jpeg[pos + 2].toInt() and 0xFF) shl 8) or (jpeg[pos + 3].toInt() and 0xFF)
            if (segLen < 2 || pos + 2 + segLen > jpeg.size) break
            // Strip APP1 (EXIF/XMP = 0xE1) and APP13 (IPTC = 0xED) & COM (0xFE) without recompressing pixels!
            if (marker != 0xE1 && marker != 0xED && marker != 0xFE) {
                out.write(jpeg, pos, 2 + segLen)
            }
            pos += 2 + segLen
        }
        return out.toByteArray()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        fun inferKind(mime: String, filename: String): AttachmentKind {
            val lowerMime = mime.lowercase()
            val lowerName = filename.lowercase()
            return when {
                lowerMime.startsWith("video/") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") || lowerName.endsWith(".mov") -> AttachmentKind.VIDEO
                lowerMime.startsWith("audio/") || lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") -> AttachmentKind.AUDIO
                lowerMime == "application/pdf" || lowerName.endsWith(".pdf") -> AttachmentKind.PDF
                lowerName.endsWith(".epub") || lowerName.endsWith(".mobi") -> AttachmentKind.EBOOK
                lowerName.endsWith(".doc") || lowerName.endsWith(".docx") ||
                    lowerName.endsWith(".ppt") || lowerName.endsWith(".pptx") ||
                    lowerName.endsWith(".xls") || lowerName.endsWith(".xlsx") -> AttachmentKind.OFFICE_DOC
                lowerMime.startsWith("image/") || lowerName.endsWith(".png") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp") -> AttachmentKind.PHOTO
                else -> AttachmentKind.OTHER
            }
        }
    }
}

/**
 * Zero-plaintext-cache MediaDataSource that decrypts BXBS1 chunks directly into MediaPlayer/ExoPlayer RAM.
 * Call close() on exit or lock to wipe the in-memory FileKey immediately.
 */
class DecryptingMediaDataSource(
    private val encFile: File,
    private val attachmentId16: ByteArray,
    private val fileKey: ByteArray
) : MediaDataSource() {

    private val header = BxBStreamCipher.readHeader(encFile)
    @Volatile
    private var closed = false

    override fun getSize(): Long = header.totalPlainLength

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed) return -1
        if (position < 0L || position >= header.totalPlainLength) return -1
        return BxBStreamCipher.readRangeFromFile(
            fileKey = fileKey,
            expectedAttachmentId16 = attachmentId16,
            encFile = encFile,
            plainPosition = position,
            outBuffer = buffer,
            outOffset = offset,
            requestedSize = size
        )
    }

    override fun close() {
        closed = true
        SensitiveBuffer.wipe(fileKey)
    }
}

fun ItemAttachmentEntity.toDomain(): VaultAttachment = VaultAttachment(
    id = id,
    itemId = itemId,
    uuid = uuid,
    kind = runCatching { AttachmentKind.valueOf(kind) }.getOrDefault(AttachmentKind.OTHER),
    displayName = displayName,
    mimeType = mimeType,
    byteSize = byteSize,
    losslessPreserved = losslessPreserved,
    sha256Hex = sha256Hex,
    createdAt = createdAt
)
