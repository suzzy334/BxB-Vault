package com.bxb.core.crypto

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * Chunked AES-256-GCM random-access streaming file cipher (BXBS1) for
 * full-resolution photos, PDFs, Office files, eBooks, and multi-hundred-MB videos.
 *
 * File format (fixed plaintext chunk stride for O(1) seek):
 *  [0..4]   Magic = "BXBS1" (5 bytes)
 *  [5]      Flags = 0x01 (1 byte)
 *  [6..9]   ChunkPlainSize (4 bytes BE, default 65536)
 *  [10..17] BaseNonce (8 bytes random)
 *  [18..25] TotalPlainLength (8 bytes BE)
 *  [26..41] AttachmentIdBytes (16 bytes UTF-8 / UUID digest)
 *  [42..end] Sequence of chunks; each chunk = ciphertext(up to ChunkPlainSize) || 16B GCM tag.
 */
object BxBStreamCipher {

    private val MAGIC = byteArrayOf('B'.code.toByte(), 'X'.code.toByte(), 'B'.code.toByte(), 'S'.code.toByte(), '1'.code.toByte())
    private const val VERSION_BYTE: Byte = 0x01
    const val DEFAULT_CHUNK_PLAIN_BYTES = 65_536
    const val HEADER_SIZE_BYTES = 42
    private const val GCM_TAG_BYTES = 16
    private val secureRandom = SecureRandom()

    data class StreamHeader(
        val chunkPlainSize: Int,
        val baseNonce: ByteArray,
        val totalPlainLength: Long,
        val attachmentId16: ByteArray
    )

    fun attachmentIdTo16Bytes(attachmentUuid: String): ByteArray {
        val raw = attachmentUuid.toByteArray(Charsets.UTF_8)
        val out = ByteArray(16)
        System.arraycopy(raw, 0, out, 0, min(raw.size, 16))
        return out
    }

    /**
     * Streams plaintext [input] into an encrypted file at [destFile] atomically (via temp file),
     * using only O(CHUNK_SIZE) RAM regardless of video/file size.
     */
    fun encryptStreamToFile(
        fileKey: ByteArray,
        attachmentId16: ByteArray,
        input: InputStream,
        destFile: File,
        chunkPlainSize: Int = DEFAULT_CHUNK_PLAIN_BYTES
    ): Long {
        require(fileKey.size == 32) { "File key must be 32 bytes." }
        require(attachmentId16.size == 16) { "Attachment ID tag must be 16 bytes." }

        val parent = destFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()

        val tempFile = File(parent ?: File("."), "${destFile.name}.tmp")
        if (tempFile.exists()) tempFile.delete()

        val baseNonce = ByteArray(8).also { secureRandom.nextBytes(it) }
        val keySpec = SecretKeySpec(fileKey, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val buffer = ByteArray(chunkPlainSize)
        var totalPlain = 0L

        try {
            RandomAccessFile(tempFile, "rw").use { raf ->
                raf.write(encodeHeader(chunkPlainSize, baseNonce, 0L, attachmentId16))

                var chunkIndex = 0
                while (true) {
                    val read = readFullyChunk(input, buffer)
                    if (read < 0) {
                        if (chunkIndex == 0) {
                            // Write 1 empty final chunk for 0-byte files so MAC authenticates EOF.
                            val iv = buildChunkIv(baseNonce, 0)
                            val aad = buildChunkAad(attachmentId16, 0, true)
                            cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
                            cipher.updateAAD(aad)
                            raf.write(cipher.doFinal(ByteArray(0)))
                        }
                        break
                    }

                    // Peek 1 byte ahead? Wait: checking read < chunkPlainSize OR reading ahead safely:
                    val plainSlice = if (read == buffer.size) buffer else buffer.copyOf(read)
                    val iv = buildChunkIv(baseNonce, chunkIndex)
                    val aad = buildChunkAad(attachmentId16, chunkIndex, false)
                    cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
                    cipher.updateAAD(aad)
                    val cipherChunk = cipher.doFinal(plainSlice)
                    raf.write(cipherChunk)

                    totalPlain += read
                    chunkIndex++
                }

                // Write totalPlainLength at offset 18
                raf.seek(18L)
                raf.write(ByteBuffer.allocate(8).putLong(totalPlain).array())
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            return totalPlain
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            SensitiveBuffer.wipe(buffer)
        }
    }

    fun readHeader(encFile: File): StreamHeader {
        RandomAccessFile(encFile, "r").use { raf ->
            val hdr = ByteArray(HEADER_SIZE_BYTES)
            raf.readFully(hdr)
            return decodeHeader(hdr)
        }
    }

    /**
     * Random-access decrypt into [outBuffer], ideal for encrypted MP4 MediaDataSource playback.
     */
    fun readRangeFromFile(
        fileKey: ByteArray,
        expectedAttachmentId16: ByteArray,
        encFile: File,
        plainPosition: Long,
        outBuffer: ByteArray,
        outOffset: Int,
        requestedSize: Int
    ): Int {
        if (requestedSize <= 0) return 0
        RandomAccessFile(encFile, "r").use { raf ->
            val hdrBytes = ByteArray(HEADER_SIZE_BYTES)
            raf.readFully(hdrBytes)
            val hdr = decodeHeader(hdrBytes)
            require(hdr.attachmentId16.contentEquals(expectedAttachmentId16)) {
                "Attachment header mismatch."
            }
            if (plainPosition >= hdr.totalPlainLength) return -1

            val toReadTotal = min(requestedSize.toLong(), hdr.totalPlainLength - plainPosition).toInt()
            val stride = hdr.chunkPlainSize.toLong() + GCM_TAG_BYTES
            val keySpec = SecretKeySpec(fileKey, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")

            var copied = 0
            while (copied < toReadTotal) {
                val curPlainPos = plainPosition + copied
                val chunkIndex = (curPlainPos / hdr.chunkPlainSize).toInt()
                val inChunkOffset = (curPlainPos % hdr.chunkPlainSize).toInt()

                val chunkPlainLen = min(
                    hdr.chunkPlainSize.toLong(),
                    hdr.totalPlainLength - (chunkIndex.toLong() * hdr.chunkPlainSize)
                ).toInt()

                val encPos = HEADER_SIZE_BYTES.toLong() + (chunkIndex.toLong() * stride)
                val encChunkLen = chunkPlainLen + GCM_TAG_BYTES
                val encChunk = ByteArray(encChunkLen)
                raf.seek(encPos)
                raf.readFully(encChunk)

                val iv = buildChunkIv(hdr.baseNonce, chunkIndex)
                val isFinalEmpty = hdr.totalPlainLength == 0L
                val aad = buildChunkAad(hdr.attachmentId16, chunkIndex, isFinalEmpty)
                cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad)
                val plainChunk = cipher.doFinal(encChunk)

                val copyNow = min(toReadTotal - copied, plainChunk.size - inChunkOffset)
                System.arraycopy(plainChunk, inChunkOffset, outBuffer, outOffset + copied, copyNow)
                SensitiveBuffer.wipe(plainChunk)
                copied += copyNow
            }
            return copied
        }
    }

    fun decryptFileToStream(
        fileKey: ByteArray,
        expectedAttachmentId16: ByteArray,
        encFile: File,
        output: OutputStream
    ): Long {
        val hdr = readHeader(encFile)
        val total = hdr.totalPlainLength
        if (total == 0L) {
            // Still authenticate empty EOF chunk tag!
            val emptyProbe = ByteArray(1)
            readRangeFromFile(fileKey, expectedAttachmentId16, encFile, 0L, emptyProbe, 0, 1)
            return 0L
        }
        val buf = ByteArray(hdr.chunkPlainSize)
        var pos = 0L
        return try {
            while (pos < total) {
                val ask = min(buf.size.toLong(), total - pos).toInt()
                val got = readRangeFromFile(fileKey, expectedAttachmentId16, encFile, pos, buf, 0, ask)
                if (got <= 0) break
                output.write(buf, 0, got)
                pos += got
            }
            pos
        } finally {
            SensitiveBuffer.wipe(buf)
        }
    }

    fun decryptFileToBytes(
        fileKey: ByteArray,
        expectedAttachmentId16: ByteArray,
        encFile: File,
        maxBytes: Int = 64 * 1024 * 1024
    ): ByteArray {
        val hdr = readHeader(encFile)
        require(hdr.totalPlainLength <= maxBytes) {
            "File size (${hdr.totalPlainLength} B) exceeds safe in-memory limit ($maxBytes B)."
        }
        val out = ByteArray(hdr.totalPlainLength.toInt())
        if (out.isNotEmpty()) {
            readRangeFromFile(fileKey, expectedAttachmentId16, encFile, 0L, out, 0, out.size)
        }
        return out
    }

    private fun readFullyChunk(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = input.read(buf, total, buf.size - total)
            if (n == -1) break
            total += n
        }
        return if (total == 0) -1 else total
    }

    private fun encodeHeader(
        chunkPlainSize: Int,
        baseNonce: ByteArray,
        totalPlainLength: Long,
        attachmentId16: ByteArray
    ): ByteArray {
        return ByteBuffer.allocate(HEADER_SIZE_BYTES).apply {
            put(MAGIC)
            put(VERSION_BYTE)
            putInt(chunkPlainSize)
            put(baseNonce)
            putLong(totalPlainLength)
            put(attachmentId16)
        }.array()
    }

    private fun decodeHeader(bytes: ByteArray): StreamHeader {
        require(bytes.size == HEADER_SIZE_BYTES) { "Truncated stream header." }
        for (i in MAGIC.indices) {
            require(bytes[i] == MAGIC[i]) { "Invalid BXBS1 stream magic." }
        }
        require(bytes[5] == VERSION_BYTE) { "Unsupported stream version: ${bytes[5]}" }
        val buf = ByteBuffer.wrap(bytes, 6, HEADER_SIZE_BYTES - 6)
        val chunkPlainSize = buf.getInt()
        require(chunkPlainSize in 1024..(1024 * 1024)) { "Invalid chunk size: $chunkPlainSize" }
        val baseNonce = ByteArray(8).also { buf.get(it) }
        val totalPlainLength = buf.getLong()
        require(totalPlainLength >= 0L) { "Negative plain length." }
        val id16 = ByteArray(16).also { buf.get(it) }
        return StreamHeader(chunkPlainSize, baseNonce, totalPlainLength, id16)
    }

    private fun buildChunkIv(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        return ByteBuffer.allocate(12).apply {
            put(baseNonce)
            putInt(chunkIndex)
        }.array()
    }

    private fun buildChunkAad(attachmentId16: ByteArray, chunkIndex: Int, isEmptyEof: Boolean): ByteArray {
        return ByteBuffer.allocate(21).apply {
            put(attachmentId16)
            putInt(chunkIndex)
            put(if (isEmptyEof) 1.toByte() else 0.toByte())
        }.array()
    }
}
