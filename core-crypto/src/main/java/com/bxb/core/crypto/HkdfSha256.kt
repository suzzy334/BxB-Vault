package com.bxb.core.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * RFC 5869 HKDF-SHA256 for domain-separated Tier 2 field subkeys, attachment file keys,
 * hardware-bound PIN key slots (A17), and Cards section keys (A10/A17).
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

    private fun combineAndDerive(
        info: String,
        salt: ByteArray,
        vararg parts: ByteArray
    ): ByteArray {
        val totalLen = parts.sumOf { it.size }
        val combined = ByteArray(totalLen)
        var offset = 0
        for (part in parts) {
            System.arraycopy(part, 0, combined, offset, part.size)
            offset += part.size
        }
        return try {
            deriveKey(
                ikm = combined,
                salt = salt,
                info = info,
                lengthBytes = HASH_LEN
            )
        } finally {
            SensitiveBuffer.wipe(combined)
        }
    }

    /** Legacy v2 dual-factor composite helper kept for legacy vault migration. */
    fun combineDualFactors(
        kekPw: ByteArray,
        hwSecret: ByteArray,
        salt: ByteArray
    ): ByteArray = combineAndDerive("bxb.maximum.composite.kek.v1", salt, kekPw, hwSecret)

    /** A17 Slot P (Fast mode): K_pin = HKDF-SHA256(Argon2id(PIN, salt) || S_hw). */
    fun derivePinSlotKey(
        pinSecret: ByteArray,
        hwSecret: ByteArray,
        salt: ByteArray
    ): ByteArray = combineAndDerive("bxb.slot.pin.v3", salt, pinSecret, hwSecret)

    /** A17 Slot P (Strict mode): binds Argon2id(PIN), Keystore S_hw, and BIOMETRIC_STRONG secret. */
    fun deriveStrictPinSlotKey(
        pinSecret: ByteArray,
        hwSecret: ByteArray,
        bioFactorSecret: ByteArray,
        salt: ByteArray
    ): ByteArray = combineAndDerive("bxb.slot.pin.strict.v3", salt, pinSecret, hwSecret, bioFactorSecret)

    fun deriveTier2FieldKey(vmk: ByteArray, fieldContext: String): ByteArray {
        return deriveKey(
            ikm = vmk,
            info = "bxb.tier2.field.v1|$fieldContext",
            lengthBytes = HASH_LEN
        )
    }

    fun deriveAttachmentWrapKey(vmk: ByteArray, attachmentUuid: String): ByteArray {
        return deriveKey(
            ikm = vmk,
            info = "bxb.attachment.wrap.v1|$attachmentUuid",
            lengthBytes = HASH_LEN
        )
    }

    /**
     * A10 + A17 Cards-section key: combines VMK, Argon2id(6-digit Cards PIN), and hardware S_hw.
     */
    fun deriveCardsSectionKey(
        vmk: ByteArray,
        cardsPinSecret: ByteArray,
        hwSecret: ByteArray
    ): ByteArray = combineAndDerive("bxb.cards.section.pin.v2", ByteArray(0), vmk, cardsPinSecret, hwSecret)

    /** Legacy v1 Cards-section key helper strictly for 4->6-digit legacy upgrade. */
    fun deriveLegacyCardsSectionKey(
        vmk: ByteArray,
        cardsPinSecret: ByteArray
    ): ByteArray = combineAndDerive("bxb.cards.section.pin.v1", ByteArray(0), vmk, cardsPinSecret)
}
