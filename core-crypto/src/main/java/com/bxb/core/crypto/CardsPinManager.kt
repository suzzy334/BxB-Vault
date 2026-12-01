package com.bxb.core.crypto

import android.os.SystemClock
import java.security.SecureRandom
import java.util.Base64

sealed class CardsPinUnlockOutcome {
    data class Unlocked(val cardsSectionKey: ByteArray) : CardsPinUnlockOutcome()
    data class InvalidPin(val attemptsUsed: Int, val lockoutSeconds: Long) : CardsPinUnlockOutcome()
    data class LockedOut(val remainingSeconds: Long) : CardsPinUnlockOutcome()
    data object NotConfigured : CardsPinUnlockOutcome()
}

/**
 * Manages the dedicated 4-digit Cards-Only Section PIN Gate:
 * - Salted Argon2id verification + persisted monotonic-clock brute-force lockout.
 * - Derives K_cards = HKDF-SHA256(VMK, Argon2id(CardsPIN, salt)) which wraps a random
 *   256-bit CardsSectionMasterKey. Even when the main vault is open, Cards Tier-2 secrets
 *   remain sealed until Cards PIN is entered.
 */
class CardsPinManager(
    private val metadataStore: SecurityMetadataStore,
    private val argon2Engine: Argon2Engine = AndroidArgon2Engine,
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = { 0 }
) {
    private val secureRandom = SecureRandom()

    companion object {
        private const val SALT_BYTES = 16
        private const val HASH_LEN = 32
        private val CARDS_SLOT_AAD = "bxb.cards.section.slot.v1".toByteArray(Charsets.UTF_8)

        private val PIN_ARGON2_PARAMS = Argon2Params(
            memoryKib = Argon2Params.MIN_MEMORY_KIB, // 32 MiB responsive for 4-digit section gate
            iterations = Argon2Params.MIN_ITERATIONS,
            parallelism = 1
        )

        private val LOCKOUT_SECONDS = longArrayOf(
            0L,   // 1st fail
            0L,   // 2nd fail
            30L,  // 3rd fail
            60L,  // 4th fail
            300L, // 5th fail
            900L, // 6th fail
            3600L // 7th+ fail
        )

        internal fun cardsLockoutDurationMs(failedCount: Int): Long {
            if (failedCount <= 0) return 0L
            val idx = (failedCount - 1).coerceAtMost(LOCKOUT_SECONDS.size - 1)
            return LOCKOUT_SECONDS[idx] * 1000L
        }
    }

    /**
     * Configures or rotates the 4-digit Cards PIN, preserving an existing CardsSectionKey
     * if provided so sealed Cards records remain readable seamlessly.
     * Returns the active CardsSectionKey (caller must wipe after storing in unlocked session).
     */
    suspend fun setupPin(
        pin: CharArray,
        vmk: ByteArray,
        existingCardsSectionKey: ByteArray? = null
    ): ByteArray {
        require(pin.size == 4 && pin.all { it.isDigit() }) {
            "Cards PIN must be exactly 4 digits."
        }
        val pinBytes = Argon2KeyDeriver.charsToUtf8Bytes(pin)
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val sectionKey = existingCardsSectionKey?.copyOf() ?: AesGcmCipher.generateRandomKey256()
        var pinSecret: ByteArray? = null
        var kCards: ByteArray? = null
        try {
            val encodedHash = argon2Engine.hashEncoded(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)
            pinSecret = argon2Engine.deriveRawKey(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)
            kCards = HkdfSha256.deriveCardsSectionKey(vmk, pinSecret)
            val sealedSlot = AesGcmCipher.encrypt(kCards, sectionKey, CARDS_SLOT_AAD)

            metadataStore.updateMetadata { meta ->
                meta.copy(
                    cardsPinHash = encodedHash,
                    cardsPinSaltB64 = Base64.getEncoder().encodeToString(salt),
                    cardsKeySlotIvB64 = Base64.getEncoder().encodeToString(sealedSlot.iv),
                    cardsKeySlotCipherB64 = Base64.getEncoder().encodeToString(sealedSlot.ciphertext),
                    cardsPinFailedAttempts = 0,
                    cardsPinLockoutAnchorMs = 0L,
                    cardsPinLockoutDurationMs = 0L,
                    cardsPinLockoutBootCount = bootCountProvider()
                )
            }
            return sectionKey
        } finally {
            SensitiveBuffer.wipe(pinBytes)
            SensitiveBuffer.wipe(salt)
            SensitiveBuffer.wipe(pinSecret)
            SensitiveBuffer.wipe(kCards)
        }
    }

    suspend fun verifyPin(pin: CharArray, vmk: ByteArray): CardsPinUnlockOutcome {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return CardsPinUnlockOutcome.LockedOut(remSec)

        val meta = metadataStore.loadMetadata()
        val storedHash = meta.cardsPinHash ?: return CardsPinUnlockOutcome.NotConfigured
        val saltB64 = meta.cardsPinSaltB64 ?: return CardsPinUnlockOutcome.NotConfigured
        val ivB64 = meta.cardsKeySlotIvB64 ?: return CardsPinUnlockOutcome.NotConfigured
        val cipherB64 = meta.cardsKeySlotCipherB64 ?: return CardsPinUnlockOutcome.NotConfigured

        val pinBytes = Argon2KeyDeriver.charsToUtf8Bytes(pin)
        var pinSecret: ByteArray? = null
        var kCards: ByteArray? = null
        return try {
            if (!argon2Engine.verifyEncoded(storedHash, pinBytes)) {
                val (attempts, lockoutSec) = recordFailureLocked(meta)
                return CardsPinUnlockOutcome.InvalidPin(attempts, lockoutSec)
            }

            val salt = Base64.getDecoder().decode(saltB64)
            val iv = Base64.getDecoder().decode(ivB64)
            val cipher = Base64.getDecoder().decode(cipherB64)

            pinSecret = argon2Engine.deriveRawKey(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)
            kCards = HkdfSha256.deriveCardsSectionKey(vmk, pinSecret)
            val cardsKey = AesGcmCipher.decrypt(kCards, iv, cipher, CARDS_SLOT_AAD)

            resetLockout()
            CardsPinUnlockOutcome.Unlocked(cardsKey)
        } finally {
            SensitiveBuffer.wipe(pinBytes)
            SensitiveBuffer.wipe(pinSecret)
            SensitiveBuffer.wipe(kCards)
        }
    }

    suspend fun currentLockoutRemainingSeconds(): Long {
        val meta = metadataStore.loadMetadata()
        val elapsed = elapsedRealtimeMs()
        val boot = bootCountProvider()
        val state = LockoutState(
            failedAttempts = meta.cardsPinFailedAttempts,
            anchorElapsedMs = meta.cardsPinLockoutAnchorMs,
            lockoutDurationMs = meta.cardsPinLockoutDurationMs,
            bootCount = meta.cardsPinLockoutBootCount
        )
        val normalized = LockoutStateMachine.normalizeOnResume(state, elapsed, boot)
        if (normalized != state) {
            metadataStore.updateMetadata {
                it.copy(
                    cardsPinFailedAttempts = normalized.failedAttempts,
                    cardsPinLockoutAnchorMs = normalized.anchorElapsedMs,
                    cardsPinLockoutDurationMs = normalized.lockoutDurationMs,
                    cardsPinLockoutBootCount = normalized.bootCount
                )
            }
        }
        val remMs = LockoutStateMachine.remainingLockoutMs(normalized, elapsed, boot)
        return if (remMs > 0L) ((remMs + 999L) / 1000L) else 0L
    }

    suspend fun hasPin(): Boolean =
        !metadataStore.loadMetadata().cardsPinHash.isNullOrBlank()

    suspend fun clearPin() {
        metadataStore.updateMetadata {
            it.copy(
                cardsPinHash = null,
                cardsPinSaltB64 = null,
                cardsKeySlotIvB64 = null,
                cardsKeySlotCipherB64 = null,
                cardsPinFailedAttempts = 0,
                cardsPinLockoutAnchorMs = 0L,
                cardsPinLockoutDurationMs = 0L,
                cardsPinLockoutBootCount = 0
            )
        }
    }

    private suspend fun recordFailureLocked(meta: VaultSecurityMetadata): Pair<Int, Long> {
        val nextAttempts = meta.cardsPinFailedAttempts + 1
        val lockMs = cardsLockoutDurationMs(nextAttempts)
        val elapsed = elapsedRealtimeMs()
        val boot = bootCountProvider()
        metadataStore.updateMetadata {
            it.copy(
                cardsPinFailedAttempts = nextAttempts,
                cardsPinLockoutAnchorMs = if (lockMs > 0L) elapsed else 0L,
                cardsPinLockoutDurationMs = lockMs,
                cardsPinLockoutBootCount = boot
            )
        }
        return nextAttempts to (lockMs / 1000L)
    }

    private suspend fun resetLockout() {
        metadataStore.updateMetadata {
            if (it.cardsPinFailedAttempts == 0 && it.cardsPinLockoutDurationMs == 0L) {
                it
            } else {
                it.copy(
                    cardsPinFailedAttempts = 0,
                    cardsPinLockoutAnchorMs = 0L,
                    cardsPinLockoutDurationMs = 0L,
                    cardsPinLockoutBootCount = bootCountProvider()
                )
            }
        }
    }
}
