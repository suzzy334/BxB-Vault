package com.bxb.core.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * RFC 5869 HKDF-SHA256 for domain-separated Tier 2 field subkeys, attachment file keys,
 * and composite Maximum-mode key derivation.
 */
object HkdfSha256 {

    private const val HMAC_ALGO = "HmacSHA256"
    private const val HASH_LEN = 32

    fun extract(salt: ByteArray, ikm: ByteArray): ByteArray {
        val effectiveSalt = if (salt.isEmpty()) ByteArray(HASH_LEN) else salt
        val mac = Mac.getInstance(HMAC_ALGO)
        mac.init(SecretKeySpec(effectiveSalt, HMAC_ALGO))
        return mac.doFinal(ikm)
    }

    fun expand(prk: ByteArray, info: ByteArray, lengthBytes: Int = 32): ByteArray {
        require(lengthBytes in 1..(255 * HASH_LEN)) { "Invalid HKDF output length: $lengthBytes" }
        val mac = Mac.getInstance(HMAC_ALGO)
        mac.init(SecretKeySpec(prk, HMAC_ALGO))

        val result = ByteArray(lengthBytes)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1

        while (offset < lengthBytes) {
            mac.reset()
            if (t.isNotEmpty()) mac.update(t)
            if (info.isNotEmpty()) mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()

            val copyLen = min(t.size, lengthBytes - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
            counter++
        }
        SensitiveBuffer.wipe(t)
        return result
    }

    fun deriveKey(
        ikm: ByteArray,
        salt: ByteArray = ByteArray(0),
        info: String,
        lengthBytes: Int = 32
    ): ByteArray {
        val prk = extract(salt, ikm)
        return try {
            expand(prk, info.toByteArray(Charsets.UTF_8), lengthBytes)
        } finally {
            SensitiveBuffer.wipe(prk)
        }
    }

    /**
     * Combines password-derived KEK_pw and hardware-bound KEK_hw factor secret into
     * a single 256-bit Composite KEK required in Maximum Security Mode.
     */
    fun combineDualFactors(
        kekPw: ByteArray,
        hwSecret: ByteArray,
        salt: ByteArray
    ): ByteArray {
        val combined = ByteArray(kekPw.size + hwSecret.size)
        return try {
            System.arraycopy(kekPw, 0, combined, 0, kekPw.size)
            System.arraycopy(hwSecret, 0, combined, kekPw.size, hwSecret.size)
            deriveKey(
                ikm = combined,
                salt = salt,
                info = "bxb.maximum.composite.kek.v1",
                lengthBytes = 32
            )
        } finally {
            SensitiveBuffer.wipe(combined)
        }
    }

    fun deriveTier2FieldKey(vmk: ByteArray, fieldContext: String): ByteArray {
        return deriveKey(
            ikm = vmk,
            info = "bxb.tier2.field.v1|$fieldContext",
            lengthBytes = 32
        )
    }

    fun deriveAttachmentWrapKey(vmk: ByteArray, attachmentUuid: String): ByteArray {
        return deriveKey(
            ikm = vmk,
            info = "bxb.attachment.wrap.v1|$attachmentUuid",
            lengthBytes = 32
        )
    }

    /**
     * Derives a Cards-section subkey by combining the VMK with the Argon2id hash
     * of the user's 4-digit Cards PIN via HKDF-SHA256.
     */
    fun deriveCardsSectionKey(vmk: ByteArray, cardsPinHash: ByteArray): ByteArray {
        val combined = ByteArray(vmk.size + cardsPinHash.size)
        try {
            System.arraycopy(vmk, 0, combined, 0, vmk.size)
            System.arraycopy(cardsPinHash, 0, combined, vmk.size, cardsPinHash.size)
            return deriveKey(
                ikm = combined,
                info = "bxb.cards.section.pin.v1",
                lengthBytes = 32
            )
        } finally {
            SensitiveBuffer.wipe(combined)
        }
    }
}
