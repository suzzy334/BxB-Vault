package com.bxb.core.crypto

/**
 * Documented public API facade for licensees embedding BxB Core crypto primitives.
 */
object BxbCryptoPublicApi {
    const val VERSION = "1.0.0"

    fun deriveSubKey(vmk: ByteArray, contextLabel: String): ByteArray =
        HkdfSha256.deriveKey(vmk, info = contextLabel, lengthBytes = 32)

    fun encryptBlob(key256: ByteArray, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): SealedBox =
        AesGcmCipher.encrypt(key256, plaintext, aad)

    fun decryptBlob(key256: ByteArray, iv: ByteArray, ciphertext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray =
        AesGcmCipher.decrypt(key256, iv, ciphertext, aad)
}
