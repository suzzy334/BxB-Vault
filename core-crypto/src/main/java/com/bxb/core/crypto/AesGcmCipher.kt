package com.bxb.core.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class SealedBox(
    val iv: ByteArray,
    val ciphertext: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SealedBox) return false
        return iv.contentEquals(other.iv) && ciphertext.contentEquals(other.ciphertext)
    }

    override fun hashCode(): Int = 31 * iv.contentHashCode() + ciphertext.contentHashCode()
}

/**
 * Authenticated AES-256-GCM encryption primitive used across key wrapping,
 * Tier 2 HKDF field encryption, and Vault Format v1.
 */
object AesGcmCipher {

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val KEY_LEN_BYTES = 32
    const val IV_LEN_BYTES = 12
    const val TAG_BITS = 128

    private val random = SecureRandom()

    fun generateRandomKey256(): ByteArray =
        ByteArray(KEY_LEN_BYTES).also { random.nextBytes(it) }

    fun generateIv(): ByteArray =
        ByteArray(IV_LEN_BYTES).also { random.nextBytes(it) }

    fun encrypt(
        key256: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): SealedBox {
        require(key256.size == KEY_LEN_BYTES) { "AES-256 key must be 32 bytes." }
        val iv = generateIv()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key256, "AES"), GCMParameterSpec(TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return SealedBox(iv = iv, ciphertext = cipher.doFinal(plaintext))
    }

    fun decrypt(
        key256: ByteArray,
        iv: ByteArray,
        ciphertext: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray {
        require(key256.size == KEY_LEN_BYTES) { "AES-256 key must be 32 bytes." }
        require(iv.size == IV_LEN_BYTES) { "AES-GCM IV must be 12 bytes." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key256, "AES"), GCMParameterSpec(TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertext)
    }
}
