package com.bxb.core.crypto

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64

/**
 * BxB Vault Format v1 (spec: docs/VAULT_FORMAT_V1.md):
 * Self-contained, versioned offline encrypted container.
 *
 * Binary header (46 bytes, all authenticated via AES-GCM AAD):
 *  [0..4]   Magic = "BxBV1"
 *  [5]      Version/Flags = 0x01
 *  [6..9]   Argon2id mCostKib (uint32 BE)
 *  [10..13] Argon2id tCost (uint32 BE)
 *  [14..17] Argon2id pCost (uint32 BE)
 *  [18..33] Salt (16 bytes random)
 *  [34..45] AES-GCM IV (12 bytes random)
 *  [46..N]  AES-256-GCM ciphertext + 16-byte auth tag
 */
object VaultFormatV1 {

    val MAGIC = byteArrayOf('B'.code.toByte(), 'x'.code.toByte(), 'B'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    const val VERSION_1: Byte = 0x01
    const val HEADER_LEN = 46
    const val TEXT_ARMOR_PREFIX = "BxBV1:"
    private const val MIN_TAG_LEN = 16
    private val secureRandom = SecureRandom()

    data class Header(
        val version: Byte,
        val argon2Params: Argon2Params,
        val salt: ByteArray,
        val iv: ByteArray
    )

    fun encryptToBytes(
        plaintext: ByteArray,
        passphrase: CharArray,
        params: Argon2Params = Argon2Params(),
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): ByteArray {
        require(passphrase.size >= 4) { "Transfer passphrase must be at least 4 characters." }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val iv = AesGcmCipher.generateIv()
        val key = kdf.deriveKey256(passphrase, salt, params)

        return try {
            val headerBytes = encodeHeader(VERSION_1, params, salt, iv)
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.ENCRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key, "AES"),
                javax.crypto.spec.GCMParameterSpec(128, iv)
            )
            cipher.updateAAD(headerBytes)
            val ciphertext = cipher.doFinal(plaintext)

            ByteArray(HEADER_LEN + ciphertext.size).apply {
                System.arraycopy(headerBytes, 0, this, 0, HEADER_LEN)
                System.arraycopy(ciphertext, 0, this, HEADER_LEN, ciphertext.size)
            }
        } finally {
            SensitiveBuffer.wipe(key)
        }
    }

    fun decryptFromBytes(
        containerBytes: ByteArray,
        passphrase: CharArray,
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): ByteArray {
        require(containerBytes.size > HEADER_LEN + MIN_TAG_LEN) {
            "Corrupted or truncated BxB Vault Format v1 container."
        }
        val headerBytes = containerBytes.copyOfRange(0, HEADER_LEN)
        val header = decodeHeader(headerBytes)
        val ciphertext = containerBytes.copyOfRange(HEADER_LEN, containerBytes.size)
        val key = kdf.deriveKey256(passphrase, header.salt, header.argon2Params)

        return try {
            AesGcmCipher.decrypt(
                key256 = key,
                iv = header.iv,
                ciphertext = ciphertext,
                aad = headerBytes
            )
        } finally {
            SensitiveBuffer.wipe(key)
        }
    }

    fun encryptToArmoredString(
        plaintext: ByteArray,
        passphrase: CharArray,
        params: Argon2Params = Argon2Params(),
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): String {
        val raw = encryptToBytes(plaintext, passphrase, params, kdf)
        return TEXT_ARMOR_PREFIX + Base64.getEncoder().encodeToString(raw)
    }

    fun armoredStringToContainerBytes(armored: String): ByteArray {
        require(armored.startsWith(TEXT_ARMOR_PREFIX)) {
            "Invalid BxB Vault Format v1 header."
        }
        val clean = armored.removePrefix(TEXT_ARMOR_PREFIX).trim().replace("\n", "").replace("\r", "")
        return Base64.getDecoder().decode(clean)
    }

    fun decryptFromArmoredString(
        armored: String,
        passphrase: CharArray,
        kdf: Argon2KeyDeriver = Argon2KeyDeriver()
    ): ByteArray {
        val bytes = armoredStringToContainerBytes(armored)
        return decryptFromBytes(bytes, passphrase, kdf)
    }

    fun encodeHeader(
        version: Byte,
        params: Argon2Params,
        salt: ByteArray,
        iv: ByteArray
    ): ByteArray {
        require(salt.size == 16)
        require(iv.size == 12)
        return ByteBuffer.allocate(HEADER_LEN).apply {
            put(MAGIC)
            put(version)
            putInt(params.memoryKib)
            putInt(params.iterations)
            putInt(params.parallelism)
            put(salt)
            put(iv)
        }.array()
    }

    fun decodeHeader(headerBytes: ByteArray): Header {
        require(headerBytes.size == HEADER_LEN) { "Invalid header length." }
        for (i in MAGIC.indices) {
            require(headerBytes[i] == MAGIC[i]) { "Invalid BxBV1 magic." }
        }
        val version = headerBytes[5]
        require(version == VERSION_1) { "Unsupported BxB Vault Format version: $version" }

        val buf = ByteBuffer.wrap(headerBytes, 6, HEADER_LEN - 6)
        val mem = buf.getInt()
        val iter = buf.getInt()
        val par = buf.getInt()
        val salt = ByteArray(16).also { buf.get(it) }
        val iv = ByteArray(12).also { buf.get(it) }
        return Header(version, Argon2Params(mem, iter, par), salt, iv)
    }
}
