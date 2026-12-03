package com.bxb.core.crypto

import android.os.SystemClock
import java.security.SecureRandom
import java.util.Base64

sealed class CardsPinUnlockOutcome {
    data class Unlocked(val cardsSectionKey: ByteArray) : CardsPinUnlockOutcome()
    data class InvalidPin(val attemptsUsed: Int, val lockoutSeconds: Long) : CardsPinUnlockOutcome()
    data class LockedOut(val remainingSeconds: Long) : CardsPinUnlockOutcome()
    data object HardwareSecretUnavailable : CardsPinUnlockOutcome()
    data object LegacyPinUpgradeRequired : CardsPinUnlockOutcome()
    data object NotConfigured : CardsPinUnlockOutcome()
}

/**
 * Manages the dedicated 6-digit Cards-Only Section PIN Gate (A10 + A17):
 * - Enforces 6 digits distinct from the vault login PIN.
 * - Salted Argon2id verification + persisted monotonic-clock brute-force lockout.
 * - Derives `K_cards = HKDF-SHA256(VMK || Argon2id(CardsPIN, salt) || S_hw)` where `S_hw`
 *   is bound to Android Keystore hardware, wrapping a random 256-bit `CardsSectionMasterKey`.
 *
 * Security note (A10): Cards PIN deters casual access on an already-unlocked device and is
 * secondary to the vault's primary unlock controls.
 */
class CardsPinManager(
    private val metadataStore: SecurityMetadataStore,
    private val hwSecretProvider: HardwareSecretProvider,
    private val argon2Engine: Argon2Engine = AndroidArgon2Engine,
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = { 0 }
) {
    private val secureRandom = SecureRandom()

    companion object {
        const val CARDS_PIN_LENGTH = 6
        private const val SALT_BYTES = 16
        private const val HASH_LEN = 32
        private val CARDS_SLOT_AAD_V1 = "bxb.cards.section.slot.v1".toByteArray(Charsets.UTF_8)
        private val CARDS_SLOT_AAD_V2 = "bxb.cards.section.slot.v2".toByteArray(Charsets.UTF_8)

        private val PIN_ARGON2_PARAMS = Argon2Params(
            memoryKib = Argon2Params.DEFAULT_MEMORY_KIB, // 64 MiB aligned with A17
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
     * Configures or rotates the 6-digit Cards PIN, enforcing that it differs from the login PIN
     * and binding `K_cards` to both `Argon2id(PIN)` and Keystore hardware secret `S_hw`.
     */
    suspend fun setupPin(
        pin: CharArray,
        vmk: ByteArray,
        existingCardsSectionKey: ByteArray? = null
    ): ByteArray {
        require(pin.size == CARDS_PIN_LENGTH && pin.all { it.isDigit() }) {
            "Cards PIN must be exactly $CARDS_PIN_LENGTH digits."
        }
        val currentMeta = metadataStore.loadMetadata()
        val pinBytes = Argon2KeyDeriver.charsToUtf8Bytes(pin)
        if (!currentMeta.pinVerifierHash.isNullOrBlank()) {
            val matchesLogin = argon2Engine.verifyEncoded(currentMeta.pinVerifierHash, pinBytes)
            if (matchesLogin) {
                SensitiveBuffer.wipe(pinBytes)
                throw IllegalArgumentException("Cards PIN must differ from your login PIN.")
            }
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val sectionKey = existingCardsSectionKey?.copyOf() ?: AesGcmCipher.generateRandomKey256()
        var pinSecret: ByteArray? = null
        var hwSecret: ByteArray? = null
        var kCards: ByteArray? = null
        try {
            val encodedHash = argon2Engine.hashEncoded(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)
            pinSecret = argon2Engine.deriveRawKey(pinBytes, salt, PIN_ARGON2_PARAMS, HASH_LEN)
            hwSecret = hwSecretProvider.getOrCreateSecret()
            kCards = HkdfSha256.deriveCardsSectionKey(vmk, pinSecret, hwSecret)
            val sealedSlot = AesGcmCipher.encrypt(kCards, sectionKey, CARDS_SLOT_AAD_V2)

            metadataStore.updateMetadata { meta ->
                meta.copy(
                    cardsPinHash = encodedHash,
                    cardsPinSaltB64 = Base64.getEncoder().encodeToString(salt),
                    cardsKeySlotIvB64 = Base64.getEncoder().encodeToString(sealedSlot.iv),
                    cardsKeySlotCipherB64 = Base64.getEncoder().encodeToString(sealedSlot.ciphertext),
                    cardsKeyFormatVersion = 2,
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
            SensitiveBuffer.wipe(hwSecret)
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

        if (meta.cardsKeyFormatVersion < 2) {
            return CardsPinUnlockOutcome.LegacyPinUpgradeRequired
        }

        val pinBytes = Argon2KeyDeriver.charsToUtf8Bytes(pin)
        var pinSecret: ByteArray? = null
        var hwSecret: ByteArray? = null
        var kCards: ByteArray? = null
        return try {
            if (pin.size != CARDS_PIN_LENGTH || !pin.all { it.isDigit() } ||
                !argon2Engine.verifyEncoded(storedHash, pinBytes)
            ) {
                val (attempts, lockoutSec) = recordFailureLocked(meta)
                return CardsPinUnlockOutcome.InvalidPin(attempts, lockoutSec)
            }

            hwSecret = hwSecretProvider.unwrapExistingSecret()
                ?: return CardsPinUnlockOutcome.HardwareSecretUnavailable

            val salt = Base64.getDecoder().decode(saltB64)
            val iv = Base64.getDecoder().decode(ivB64)
            val cipher = Base64.getDecoder().decode(cipherB64)

            val kdfParams = resolveParamsFromEncodedOrDefault(storedHash)
            pinSecret = argon2Engine.deriveRawKey(pinBytes, salt, kdfParams, HASH_LEN)
            kCards = HkdfSha256.deriveCardsSectionKey(vmk, pinSecret, hwSecret)
            val cardsKey = AesGcmCipher.decrypt(kCards, iv, cipher, CARDS_SLOT_AAD_V2)

            resetLockout()
            CardsPinUnlockOutcome.Unlocked(cardsKey)
        } finally {
            SensitiveBuffer.wipe(pinBytes)
            SensitiveBuffer.wipe(pinSecret)
            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(kCards)
        }
    }

    /**
     * Unwraps a pre-V1 4-digit Cards PIN slot cleanly and upgrades it in-place to 6 digits + S_hw.
     */
    suspend fun upgradeLegacy4DigitPin(
        oldPin4: CharArray,
        newPin6: CharArray,
        vmk: ByteArray
    ): CardsPinUnlockOutcome {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return CardsPinUnlockOutcome.LockedOut(remSec)

        val meta = metadataStore.loadMetadata()
        val storedHash = meta.cardsPinHash ?: return CardsPinUnlockOutcome.NotConfigured
        val saltB64 = meta.cardsPinSaltB64 ?: return CardsPinUnlockOutcome.NotConfigured
        val ivB64 = meta.cardsKeySlotIvB64 ?: return CardsPinUnlockOutcome.NotConfigured
        val cipherB64 = meta.cardsKeySlotCipherB64 ?: return CardsPinUnlockOutcome.NotConfigured

        val oldBytes = Argon2KeyDeriver.charsToUtf8Bytes(oldPin4)
        var oldSecret: ByteArray? = null
        var legacyKCards: ByteArray? = null
        var unwrappedKey: ByteArray? = null
        return try {
            if (!argon2Engine.verifyEncoded(storedHash, oldBytes)) {
                val (attempts, lockoutSec) = recordFailureLocked(meta)
                return CardsPinUnlockOutcome.InvalidPin(attempts, lockoutSec)
            }
            val legacyParams = Argon2Params(Argon2Params.MIN_MEMORY_KIB, Argon2Params.MIN_ITERATIONS, 1)
            oldSecret = argon2Engine.deriveRawKey(oldBytes, Base64.getDecoder().decode(saltB64), legacyParams, HASH_LEN)
            legacyKCards = HkdfSha256.deriveLegacyCardsSectionKey(vmk, oldSecret)
            unwrappedKey = AesGcmCipher.decrypt(
                legacyKCards,
                Base64.getDecoder().decode(ivB64),
                Base64.getDecoder().decode(cipherB64),
                CARDS_SLOT_AAD_V1
            )
            val upgraded = setupPin(newPin6, vmk, unwrappedKey)
            CardsPinUnlockOutcome.Unlocked(upgraded)
        } finally {
            SensitiveBuffer.wipe(oldBytes)
            SensitiveBuffer.wipe(oldSecret)
            SensitiveBuffer.wipe(legacyKCards)
            SensitiveBuffer.wipe(unwrappedKey)
        }
    }

    suspend fun needsLegacyUpgrade(): Boolean {
        val meta = metadataStore.loadMetadata()
        return !meta.cardsPinHash.isNullOrBlank() && meta.cardsKeyFormatVersion < 2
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
                cardsKeyFormatVersion = 2,
                cardsPinFailedAttempts = 0,
                cardsPinLockoutAnchorMs = 0L,
                cardsPinLockoutDurationMs = 0L,
                cardsPinLockoutBootCount = 0
            )
        }
    }

    private fun resolveParamsFromEncodedOrDefault(encodedHash: String): Argon2Params {
        val match = Regex("m=(\\d+),t=(\\d+),p=(\\d+)").find(encodedHash)
        return if (match != null) {
            val mem = match.groupValues[1].toIntOrNull()?.coerceIn(Argon2Params.MIN_MEMORY_KIB, Argon2Params.MAX_MEMORY_KIB)
            val iters = match.groupValues[2].toIntOrNull()?.coerceIn(Argon2Params.MIN_ITERATIONS, Argon2Params.MAX_ITERATIONS)
            val par = match.groupValues[3].toIntOrNull()?.coerceIn(1, 4)
            if (mem != null && iters != null && par != null) Argon2Params(mem, iters, par) else PIN_ARGON2_PARAMS
        } else {
            PIN_ARGON2_PARAMS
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
