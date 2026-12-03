package com.bxb.core.crypto

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher

sealed class PinUnlockResult {
    data class UnlockedReal(val vaultMasterKey: ByteArray) : PinUnlockResult()
    data class UnlockedGhost(val ghostVaultKey: ByteArray) : PinUnlockResult()
    data object NeedBiometricSecondFactor : PinUnlockResult()
    data object BiometricInvalidatedRecoveryRequired : PinUnlockResult()
    data object HardwareSecretUnavailable : PinUnlockResult()
    data class Failed(val attemptsUsed: Int, val lockoutSeconds: Long, val wiped: Boolean) : PinUnlockResult()
    data class LockedOut(val remainingSeconds: Long) : PinUnlockResult()
}

sealed class BiometricUnlockResult {
    data class UnlockedReal(val vaultMasterKey: ByteArray) : BiometricUnlockResult()
    data class NeedPinSecondFactor(val bioFactorSecret: ByteArray) : BiometricUnlockResult()
    data object BiometricInvalidated : BiometricUnlockResult()
    data class LockedOut(val remainingSeconds: Long) : BiometricUnlockResult()
}

sealed class RecoveryUnlockResult {
    data class UnlockedReal(val vaultMasterKey: ByteArray) : RecoveryUnlockResult()
    data class Failed(val attemptsUsed: Int, val lockoutSeconds: Long, val wiped: Boolean) : RecoveryUnlockResult()
    data class LockedOut(val remainingSeconds: Long) : RecoveryUnlockResult()
}

/**
 * BxB Security & Key-Slot Repository (A17):
 * - Random 256-bit VMK seals SQLCipher + encrypted attachments.
 * - Slot P (PIN): `K_pin = HKDF-SHA256(Argon2id(6-digit PIN, calibrated 600–900 ms, 64 MiB+) || S_hw)`.
 *   In Strict mode (`MAXIMUM`), binds `S_hw` AND the hardware biometric factor secret.
 * - Slot B (Biometric): VMK (Fast) or `bioFactorSecret` (Strict) sealed with Keystore `BIOMETRIC_STRONG`
 *   (`setInvalidatedByBiometricEnrollment(true)`).
 * - Slot R (Recovery): 20-char offline Emergency Recovery Code unwraps VMK independently so hardware
 *   biometric invalidation never causes irreversible lockout.
 */
class VaultSecurityRepository(
    private val context: Context?,
    val keystoreManager: KeystoreManager,
    val preferencesStore: SecurityMetadataStore,
    private val argon2: Argon2KeyDeriver = Argon2KeyDeriver(),
    private val hwSecretProvider: HardwareSecretProvider = KeystoreHardwareSecretProvider(keystoreManager, preferencesStore),
    private val databaseNamesToWipe: List<String> = listOf("bxb_keep_real.db", "bxb_keep_ghost.db", "bxb_vault_v2.db"),
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val bootCountProvider: () -> Int = {
        runCatching {
            val ctx = context ?: return@runCatching 0
            Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
    }
) {
    private val secureRandom = SecureRandom()

    companion object {
        const val LOGIN_PIN_LENGTH = 6
        private val SLOT_PIN_FAST_AAD = "bxb.slot.pin.v3".toByteArray(Charsets.UTF_8)
        private val SLOT_PIN_STRICT_AAD = "bxb.slot.pin.strict.v3".toByteArray(Charsets.UTF_8)
        private val SLOT_REC_V3_AAD = "bxb.slot.rec.v3".toByteArray(Charsets.UTF_8)
        private val SLOT_REC_V2_AAD = "bxb.rec.v2".toByteArray(Charsets.UTF_8)
        private val GHOST_SLOT_V3_AAD = "bxb.ghost.v3".toByteArray(Charsets.UTF_8)

        fun isValidLoginPinFormat(pin: CharArray): Boolean =
            pin.size == LOGIN_PIN_LENGTH && pin.all { it.isDigit() }
    }

    suspend fun loadMetadataResult(): MetadataLoadResult = withContext(Dispatchers.IO) {
        preferencesStore.loadMetadataResult()
    }

    suspend fun loadMetadata(): VaultSecurityMetadata = withContext(Dispatchers.IO) {
        preferencesStore.loadMetadata()
    }

    fun currentElapsedMs(): Long = elapsedRealtimeMs()

    fun currentBootCount(): Int = bootCountProvider()

    fun generateRecoveryCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val raw = ByteArray(20).also { secureRandom.nextBytes(it) }
        return buildString {
            raw.forEachIndexed { idx, b ->
                if (idx > 0 && idx % 4 == 0) append('-')
                append(alphabet[(b.toInt() and 0xFF) % alphabet.length])
            }
        }
    }

    /**
     * Initializes a brand-new A17 vault with 6-digit PIN + optional Class 3 Biometric (Fast or Strict)
     * and offline 20-char Recovery Slot R. Caller must wipe the returned VMK after opening SQLCipher.
     */
    suspend fun setupVaultWithPin(
        pin: CharArray,
        securityMode: AuthSecurityMode,
        biometricEncryptCipher: Cipher?,
        recoveryCode: CharArray? = null,
        calibrateKdf: Boolean = true
    ): ByteArray = withContext(Dispatchers.Default) {
        require(isValidLoginPinFormat(pin)) { "Vault PIN must be exactly $LOGIN_PIN_LENGTH digits." }

        val params = if (calibrateKdf) argon2.calibrateOnDevice() else Argon2Params()
        val vmk = AesGcmCipher.generateRandomKey256()
        val effectiveMode = if (securityMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
            AuthSecurityMode.MAXIMUM
        } else {
            AuthSecurityMode.STANDARD
        }

        val hwSecret = hwSecretProvider.getOrCreateSecret()
        val afterHwMeta = preferencesStore.loadMetadata()
        val pinVerifier = argon2.hashSecretForStorage(pin, params)
        val pinSalt = argon2.generateSalt(16)
        val pinSecret = argon2.deriveKey256(pin, pinSalt, params)
        val compSalt = argon2.generateSalt(16)

        var bioIvB64: String? = null
        var bioCipherB64: String? = null
        var sealedPinSlot: SealedBox? = null
        var bioFactorSecret: ByteArray? = null
        var kPin: ByteArray? = null

        try {
            if (effectiveMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
                bioFactorSecret = AesGcmCipher.generateRandomKey256()
                val wrappedBio = biometricEncryptCipher.doFinal(bioFactorSecret)
                bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
                bioCipherB64 = Base64.getEncoder().encodeToString(wrappedBio)

                kPin = HkdfSha256.deriveStrictPinSlotKey(pinSecret, hwSecret, bioFactorSecret, compSalt)
                sealedPinSlot = AesGcmCipher.encrypt(kPin, vmk, SLOT_PIN_STRICT_AAD)
            } else {
                kPin = HkdfSha256.derivePinSlotKey(pinSecret, hwSecret, compSalt)
                sealedPinSlot = AesGcmCipher.encrypt(kPin, vmk, SLOT_PIN_FAST_AAD)
                if (biometricEncryptCipher != null) {
                    val wrappedVmk = biometricEncryptCipher.doFinal(vmk)
                    bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
                    bioCipherB64 = Base64.getEncoder().encodeToString(wrappedVmk)
                }
            }

            val (recSaltB64, recIvB64, recCipherB64) = sealRecoverySlot(vmk, recoveryCode, params)
            val enc = Base64.getEncoder()

            preferencesStore.saveMetadata(
                VaultSecurityMetadata(
                    schemaVersion = 3,
                    isOnboarded = true,
                    authSecurityMode = effectiveMode,
                    argon2Params = params,
                    hwSecretIvB64 = afterHwMeta.hwSecretIvB64,
                    hwSecretCipherB64 = afterHwMeta.hwSecretCipherB64,
                    pinVerifierHash = pinVerifier,
                    pinSaltB64 = enc.encodeToString(pinSalt),
                    pinSlotIvB64 = enc.encodeToString(sealedPinSlot.iv),
                    pinSlotCipherB64 = enc.encodeToString(sealedPinSlot.ciphertext),
                    pinCompositeSaltB64 = enc.encodeToString(compSalt),
                    biometricEnabled = biometricEncryptCipher != null,
                    biometricSlotIvB64 = bioIvB64,
                    biometricSlotCipherB64 = bioCipherB64,
                    biometricInvalidated = false,
                    recoverySaltB64 = recSaltB64,
                    recoverySlotIvB64 = recIvB64,
                    recoverySlotCipherB64 = recCipherB64,
                    lockoutBootCount = currentBootCount()
                )
            )
            return@withContext vmk
        } finally {
            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(pinSalt)
            SensitiveBuffer.wipe(pinSecret)
            SensitiveBuffer.wipe(compSalt)
            SensitiveBuffer.wipe(bioFactorSecret)
            SensitiveBuffer.wipe(kPin)
        }
    }

    suspend fun currentLockoutRemainingSeconds(): Long = withContext(Dispatchers.IO) {
        val meta = preferencesStore.loadMetadata()
        val elapsed = currentElapsedMs()
        val boot = currentBootCount()
        val state = LockoutState(
            failedAttempts = meta.failedAttempts,
            anchorElapsedMs = meta.lockoutAnchorElapsedMs,
            lockoutDurationMs = meta.lockoutDurationMs,
            bootCount = meta.lockoutBootCount
        )
        val normalized = LockoutStateMachine.normalizeOnResume(state, elapsed, boot)
        if (normalized != state) {
            preferencesStore.updateMetadata {
                it.copy(
                    failedAttempts = normalized.failedAttempts,
                    lockoutAnchorElapsedMs = normalized.anchorElapsedMs,
                    lockoutDurationMs = normalized.lockoutDurationMs,
                    lockoutBootCount = normalized.bootCount
                )
            }
        }
        val remMs = LockoutStateMachine.remainingLockoutMs(normalized, elapsed, boot)
        if (remMs > 0L) ((remMs + 999L) / 1000L) else 0L
    }

    /**
     * Unlocks via Slot P (6-digit PIN + hardware secret `S_hw`), or unlocks the 6-digit Ghost vault.
     * In Strict mode (`MAXIMUM`), returns [PinUnlockResult.NeedBiometricSecondFactor] if `bioFactorSecret`
     * has not yet been unwrapped via Slot B.
     */
    suspend fun unlockWithPin(
        pin: CharArray,
        bioFactorSecret: ByteArray? = null
    ): PinUnlockResult = withContext(Dispatchers.Default) {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return@withContext PinUnlockResult.LockedOut(remSec)

        val meta = preferencesStore.loadMetadata()
        val params = meta.argon2Params

        // Check optional 6-digit Ghost Decoy Vault first
        if (meta.ghostEnabled && !meta.ghostPinHash.isNullOrBlank() &&
            isValidLoginPinFormat(pin) && argon2.verifyStoredHash(meta.ghostPinHash, pin)
        ) {
            val ghostKey = unwrapGhostVaultKey(meta, pin, params)
            if (ghostKey != null) {
                resetLockoutOnSuccess()
                return@withContext PinUnlockResult.UnlockedGhost(ghostKey)
            }
        }

        val storedVerifier = meta.pinVerifierHash
        if (!isValidLoginPinFormat(pin) || storedVerifier.isNullOrBlank() ||
            !argon2.verifyStoredHash(storedVerifier, pin)
        ) {
            val outcome = handleFailure(meta)
            return@withContext PinUnlockResult.Failed(
                outcome.updatedState.failedAttempts,
                outcome.lockoutSeconds,
                outcome.shouldSelfDestructWipe
            )
        }

        if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM && bioFactorSecret == null) {
            if (meta.biometricInvalidated || !meta.biometricEnabled || meta.biometricSlotIvB64.isNullOrBlank()) {
                return@withContext PinUnlockResult.BiometricInvalidatedRecoveryRequired
            }
            return@withContext PinUnlockResult.NeedBiometricSecondFactor
        }

        val hwSecret = hwSecretProvider.unwrapExistingSecret()
            ?: return@withContext PinUnlockResult.HardwareSecretUnavailable

        val pinSaltB64 = meta.pinSaltB64 ?: return@withContext PinUnlockResult.HardwareSecretUnavailable
        val pinIvB64 = meta.pinSlotIvB64 ?: return@withContext PinUnlockResult.HardwareSecretUnavailable
        val pinCipherB64 = meta.pinSlotCipherB64 ?: return@withContext PinUnlockResult.HardwareSecretUnavailable
        val compSaltB64 = meta.pinCompositeSaltB64 ?: return@withContext PinUnlockResult.HardwareSecretUnavailable

        val dec = Base64.getDecoder()
        val pinSalt = dec.decode(pinSaltB64)
        val iv = dec.decode(pinIvB64)
        val cipher = dec.decode(pinCipherB64)
        val compSalt = dec.decode(compSaltB64)
        val pinSecret = argon2.deriveKey256(pin, pinSalt, params)
        var kPin: ByteArray? = null

        return@withContext try {
            val vmk = if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                val bioSecret = bioFactorSecret ?: return@withContext PinUnlockResult.NeedBiometricSecondFactor
                kPin = HkdfSha256.deriveStrictPinSlotKey(pinSecret, hwSecret, bioSecret, compSalt)
                AesGcmCipher.decrypt(kPin, iv, cipher, SLOT_PIN_STRICT_AAD)
            } else {
                kPin = HkdfSha256.derivePinSlotKey(pinSecret, hwSecret, compSalt)
                AesGcmCipher.decrypt(kPin, iv, cipher, SLOT_PIN_FAST_AAD)
            }
            resetLockoutOnSuccess()
            PinUnlockResult.UnlockedReal(vmk)
        } catch (_: Exception) {
            val outcome = handleFailure(meta)
            PinUnlockResult.Failed(
                outcome.updatedState.failedAttempts,
                outcome.lockoutSeconds,
                outcome.shouldSelfDestructWipe
            )
        } finally {
            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(pinSalt)
            SensitiveBuffer.wipe(pinSecret)
            SensitiveBuffer.wipe(compSalt)
            SensitiveBuffer.wipe(kPin)
        }
    }

    /**
     * Unwraps Slot B using the OS-authenticated Class 3 Biometric CryptoObject:
     * - Fast mode (`STANDARD`): unwraps VMK directly and unlocks.
     * - Strict mode (`MAXIMUM`): unwraps `bioFactorSecret` and requires 6-digit PIN as second factor.
     */
    suspend fun unwrapBiometricSlot(unlockedCipher: Cipher): BiometricUnlockResult = withContext(Dispatchers.Default) {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return@withContext BiometricUnlockResult.LockedOut(remSec)

        val meta = preferencesStore.loadMetadata()
        val cipherB64 = meta.biometricSlotCipherB64
            ?: return@withContext BiometricUnlockResult.BiometricInvalidated
        if (meta.biometricInvalidated) {
            return@withContext BiometricUnlockResult.BiometricInvalidated
        }

        return@withContext try {
            val raw = Base64.getDecoder().decode(cipherB64)
            val unwrapped = unlockedCipher.doFinal(raw)
            if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                BiometricUnlockResult.NeedPinSecondFactor(unwrapped)
            } else {
                resetLockoutOnSuccess()
                BiometricUnlockResult.UnlockedReal(unwrapped)
            }
        } catch (_: Exception) {
            markBiometricInvalidated()
            BiometricUnlockResult.BiometricInvalidated
        }
    }

    suspend fun markBiometricInvalidated() = withContext(Dispatchers.IO) {
        keystoreManager.deleteBiometricKey()
        preferencesStore.updateMetadata {
            it.copy(
                biometricEnabled = false,
                biometricSlotIvB64 = null,
                biometricSlotCipherB64 = null,
                biometricInvalidated = true
            )
        }
    }

    /**
     * Re-seals Slot B (VMK) cleanly in Fast mode (`STANDARD`) after biometric invalidation
     * or initial post-unlock enrollment without needing the user's PIN re-entered.
     */
    suspend fun reenableFastBiometricSlot(
        vmk: ByteArray,
        biometricEncryptCipher: Cipher
    ) = withContext(Dispatchers.Default) {
        val wrappedVmk = biometricEncryptCipher.doFinal(vmk)
        val enc = Base64.getEncoder()
        preferencesStore.updateMetadata {
            it.copy(
                authSecurityMode = AuthSecurityMode.STANDARD,
                biometricEnabled = true,
                biometricSlotIvB64 = enc.encodeToString(biometricEncryptCipher.iv),
                biometricSlotCipherB64 = enc.encodeToString(wrappedVmk),
                biometricInvalidated = false
            )
        }
    }

    /**
     * Re-enrolls or swaps Lock Security Mode (Fast vs Strict) once VMK is held,
     * keeping Slot P bound cleanly to `S_hw` (+ `bioFactorSecret` in Strict mode).
     */
    suspend fun updatePinAndBiometricSlots(
        vmk: ByteArray,
        newOrCurrentPin: CharArray,
        securityMode: AuthSecurityMode,
        biometricEncryptCipher: Cipher?
    ) = withContext(Dispatchers.Default) {
        require(isValidLoginPinFormat(newOrCurrentPin)) {
            "Vault PIN must be exactly $LOGIN_PIN_LENGTH digits."
        }
        val existingMeta = preferencesStore.loadMetadata()
        val params = existingMeta.argon2Params
        val hwSecret = hwSecretProvider.getOrCreateSecret()
        val afterHwMeta = preferencesStore.loadMetadata()

        val effectiveMode = if (securityMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
            AuthSecurityMode.MAXIMUM
        } else {
            AuthSecurityMode.STANDARD
        }

        val pinVerifier = argon2.hashSecretForStorage(newOrCurrentPin, params)
        val pinSalt = argon2.generateSalt(16)
        val pinSecret = argon2.deriveKey256(newOrCurrentPin, pinSalt, params)
        val compSalt = argon2.generateSalt(16)

        var bioIvB64: String? = null
        var bioCipherB64: String? = null
        var sealedPinSlot: SealedBox? = null
        var bioFactorSecret: ByteArray? = null
        var kPin: ByteArray? = null

        try {
            if (effectiveMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
                bioFactorSecret = AesGcmCipher.generateRandomKey256()
                val wrappedBio = biometricEncryptCipher.doFinal(bioFactorSecret)
                bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
                bioCipherB64 = Base64.getEncoder().encodeToString(wrappedBio)

                kPin = HkdfSha256.deriveStrictPinSlotKey(pinSecret, hwSecret, bioFactorSecret, compSalt)
                sealedPinSlot = AesGcmCipher.encrypt(kPin, vmk, SLOT_PIN_STRICT_AAD)
            } else {
                kPin = HkdfSha256.derivePinSlotKey(pinSecret, hwSecret, compSalt)
                sealedPinSlot = AesGcmCipher.encrypt(kPin, vmk, SLOT_PIN_FAST_AAD)
                if (biometricEncryptCipher != null) {
                    val wrappedVmk = biometricEncryptCipher.doFinal(vmk)
                    bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
                    bioCipherB64 = Base64.getEncoder().encodeToString(wrappedVmk)
                }
            }

            val enc = Base64.getEncoder()
            preferencesStore.updateMetadata {
                it.copy(
                    schemaVersion = 3,
                    authSecurityMode = effectiveMode,
                    hwSecretIvB64 = afterHwMeta.hwSecretIvB64,
                    hwSecretCipherB64 = afterHwMeta.hwSecretCipherB64,
                    pinVerifierHash = pinVerifier,
                    pinSaltB64 = enc.encodeToString(pinSalt),
                    pinSlotIvB64 = enc.encodeToString(sealedPinSlot.iv),
                    pinSlotCipherB64 = enc.encodeToString(sealedPinSlot.ciphertext),
                    pinCompositeSaltB64 = enc.encodeToString(compSalt),
                    gate1PinHash = null,
                    gate2SaltB64 = null,
                    gate2SlotIvB64 = null,
                    gate2SlotCipherB64 = null,
                    compositeSaltB64 = null,
                    biometricEnabled = biometricEncryptCipher != null,
                    biometricSlotIvB64 = bioIvB64,
                    biometricSlotCipherB64 = bioCipherB64,
                    biometricInvalidated = false
                )
            }
        } finally {
            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(pinSalt)
            SensitiveBuffer.wipe(pinSecret)
            SensitiveBuffer.wipe(compSalt)
            SensitiveBuffer.wipe(bioFactorSecret)
            SensitiveBuffer.wipe(kPin)
        }
    }

    /**
     * Slot R: Unwraps VMK via the offline 20-char Emergency Recovery Code (supports both v3 and v2 AAD).
     */
    suspend fun recoverVmkWithRecoveryCode(recoveryCode: CharArray): RecoveryUnlockResult =
        withContext(Dispatchers.Default) {
            val remSec = currentLockoutRemainingSeconds()
            if (remSec > 0L) return@withContext RecoveryUnlockResult.LockedOut(remSec)

            val meta = preferencesStore.loadMetadata()
            val saltB64 = meta.recoverySaltB64
            val ivB64 = meta.recoverySlotIvB64
            val cipherB64 = meta.recoverySlotCipherB64
            if (saltB64 == null || ivB64 == null || cipherB64 == null) {
                return@withContext RecoveryUnlockResult.Failed(1, 0L, false)
            }

            val recSalt = Base64.getDecoder().decode(saltB64)
            val recIv = Base64.getDecoder().decode(ivB64)
            val recCipher = Base64.getDecoder().decode(cipherB64)
            val recKek = argon2.deriveKey256(recoveryCode, recSalt, meta.argon2Params)

            return@withContext try {
                val vmk = runCatching {
                    AesGcmCipher.decrypt(recKek, recIv, recCipher, SLOT_REC_V3_AAD)
                }.getOrElse {
                    AesGcmCipher.decrypt(recKek, recIv, recCipher, SLOT_REC_V2_AAD)
                }
                resetLockoutOnSuccess()
                RecoveryUnlockResult.UnlockedReal(vmk)
            } catch (_: Exception) {
                val outcome = handleFailure(meta)
                RecoveryUnlockResult.Failed(
                    outcome.updatedState.failedAttempts,
                    outcome.lockoutSeconds,
                    outcome.shouldSelfDestructWipe
                )
            } finally {
                SensitiveBuffer.wipe(recKek)
            }
        }

    /**
     * Legacy v1/v2 one-time migration helper (called only when upgrading a pre-A17 password vault).
     */
    suspend fun unwrapLegacyPasswordVmk(
        legacyPassword: CharArray,
        legacyBioCipher: Cipher? = null
    ): ByteArray? = withContext(Dispatchers.Default) {
        val meta = preferencesStore.loadMetadata()
        val saltB64 = meta.gate2SaltB64 ?: return@withContext null
        val ivB64 = meta.gate2SlotIvB64 ?: return@withContext null
        val cipherB64 = meta.gate2SlotCipherB64 ?: return@withContext null
        val dec = Base64.getDecoder()
        val kekPw = argon2.deriveKey256(legacyPassword, dec.decode(saltB64), meta.argon2Params)
        var legacyHwSecret: ByteArray? = null
        var compKek: ByteArray? = null
        return@withContext try {
            val iv = dec.decode(ivB64)
            val ct = dec.decode(cipherB64)
            if (meta.schemaVersion <= 1) {
                AesGcmCipher.decrypt(kekPw, iv, ct)
            } else if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                val cipher = legacyBioCipher ?: return@withContext null
                val rawBio = dec.decode(meta.biometricSlotCipherB64 ?: return@withContext null)
                legacyHwSecret = cipher.doFinal(rawBio)
                val compSalt = dec.decode(meta.compositeSaltB64 ?: return@withContext null)
                compKek = HkdfSha256.combineDualFactors(kekPw, legacyHwSecret, compSalt)
                AesGcmCipher.decrypt(compKek, iv, ct, "bxb.max.v2".toByteArray())
            } else {
                runCatching {
                    AesGcmCipher.decrypt(kekPw, iv, ct, "bxb.std.v2".toByteArray())
                }.getOrElse {
                    AesGcmCipher.decrypt(kekPw, iv, ct)
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            SensitiveBuffer.wipe(kekPw)
            SensitiveBuffer.wipe(legacyHwSecret)
            SensitiveBuffer.wipe(compKek)
        }
    }

    suspend fun verifyLoginPinMatches(candidatePin: CharArray): Boolean = withContext(Dispatchers.Default) {
        val hash = preferencesStore.loadMetadata().pinVerifierHash ?: return@withContext false
        isValidLoginPinFormat(candidatePin) && argon2.verifyStoredHash(hash, candidatePin)
    }

    suspend fun configureGhostVault(decoyPin: CharArray) = withContext(Dispatchers.Default) {
        require(isValidLoginPinFormat(decoyPin)) { "Decoy PIN must be exactly $LOGIN_PIN_LENGTH digits." }
        val meta = preferencesStore.loadMetadata()
        if (!meta.pinVerifierHash.isNullOrBlank()) {
            require(!argon2.verifyStoredHash(meta.pinVerifierHash, decoyPin)) {
                "Decoy PIN must differ from your primary vault PIN."
            }
        }
        val params = meta.argon2Params
        val ghostHash = argon2.hashSecretForStorage(decoyPin, params)
        val ghostDbKey = AesGcmCipher.generateRandomKey256()
        val ghostSalt = argon2.generateSalt(16)
        val ghostPinSecret = argon2.deriveKey256(decoyPin, ghostSalt, params)
        val hwSecret = hwSecretProvider.getOrCreateSecret()
        val afterHwMeta = preferencesStore.loadMetadata()
        val ghostKek = HkdfSha256.derivePinSlotKey(ghostPinSecret, hwSecret, ghostSalt)
        val sealed = AesGcmCipher.encrypt(ghostKek, ghostDbKey, GHOST_SLOT_V3_AAD)

        SensitiveBuffer.wipe(ghostPinSecret)
        SensitiveBuffer.wipe(hwSecret)
        SensitiveBuffer.wipe(ghostKek)
        SensitiveBuffer.wipe(ghostDbKey)

        preferencesStore.updateMetadata {
            it.copy(
                hwSecretIvB64 = afterHwMeta.hwSecretIvB64,
                hwSecretCipherB64 = afterHwMeta.hwSecretCipherB64,
                ghostEnabled = true,
                ghostPinHash = ghostHash,
                ghostDbSaltB64 = Base64.getEncoder().encodeToString(ghostSalt),
                ghostDbSlotIvB64 = Base64.getEncoder().encodeToString(sealed.iv),
                ghostDbSlotCipherB64 = Base64.getEncoder().encodeToString(sealed.ciphertext),
                ghostUsesHwSecret = true
            )
        }
    }

    suspend fun disableGhostVault() = withContext(Dispatchers.IO) {
        databaseNamesToWipe.filter { it.contains("ghost") }.forEach { context?.deleteDatabase(it) }
        preferencesStore.updateMetadata {
            it.copy(
                ghostEnabled = false,
                ghostPinHash = null,
                ghostDbSaltB64 = null,
                ghostDbSlotIvB64 = null,
                ghostDbSlotCipherB64 = null,
                ghostUsesHwSecret = false
            )
        }
    }

    suspend fun wipeVaultCompletely() = withContext(Dispatchers.IO) {
        runCatching { keystoreManager.deleteBiometricKey() }
        hwSecretProvider.clearSecret()
        databaseNamesToWipe.forEach { context?.deleteDatabase(it) }
        context?.noBackupFilesDir?.let { base ->
            val blobDir = java.io.File(base, "vault_blobs")
            if (blobDir.exists()) blobDir.deleteRecursively()
        }
        preferencesStore.wipeAll()
    }

    fun encryptTier2Field(vmk: ByteArray, fieldContext: String, plaintext: ByteArray): SealedBox {
        val subKey = HkdfSha256.deriveTier2FieldKey(vmk, fieldContext)
        return try {
            AesGcmCipher.encrypt(subKey, plaintext, fieldContext.toByteArray(Charsets.UTF_8))
        } finally {
            SensitiveBuffer.wipe(subKey)
        }
    }

    fun decryptTier2Field(vmk: ByteArray, fieldContext: String, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val subKey = HkdfSha256.deriveTier2FieldKey(vmk, fieldContext)
        return try {
            AesGcmCipher.decrypt(subKey, iv, ciphertext, fieldContext.toByteArray(Charsets.UTF_8))
        } finally {
            SensitiveBuffer.wipe(subKey)
        }
    }

    private fun sealRecoverySlot(
        vmk: ByteArray,
        recoveryCode: CharArray?,
        params: Argon2Params
    ): Triple<String?, String?, String?> {
        if (recoveryCode == null || recoveryCode.isEmpty()) return Triple(null, null, null)
        val recSalt = argon2.generateSalt(16)
        val recKek = argon2.deriveKey256(recoveryCode, recSalt, params)
        return try {
            val recSealed = AesGcmCipher.encrypt(recKek, vmk, SLOT_REC_V3_AAD)
            val enc = Base64.getEncoder()
            Triple(
                enc.encodeToString(recSalt),
                enc.encodeToString(recSealed.iv),
                enc.encodeToString(recSealed.ciphertext)
            )
        } finally {
            SensitiveBuffer.wipe(recSalt)
            SensitiveBuffer.wipe(recKek)
        }
    }

    private suspend fun unwrapGhostVaultKey(
        meta: VaultSecurityMetadata,
        pin: CharArray,
        params: Argon2Params
    ): ByteArray? {
        val saltB64 = meta.ghostDbSaltB64 ?: return null
        val ivB64 = meta.ghostDbSlotIvB64 ?: return null
        val cipherB64 = meta.ghostDbSlotCipherB64 ?: return null
        val dec = Base64.getDecoder()
        val ghostSalt = dec.decode(saltB64)
        val ghostIv = dec.decode(ivB64)
        val ghostCipher = dec.decode(cipherB64)
        var hwSecret: ByteArray? = null
        var ghostPinSecret: ByteArray? = null
        var ghostKek: ByteArray? = null
        return try {
            if (meta.ghostUsesHwSecret) {
                hwSecret = hwSecretProvider.unwrapExistingSecret() ?: return null
                ghostPinSecret = argon2.deriveKey256(pin, ghostSalt, params)
                ghostKek = HkdfSha256.derivePinSlotKey(ghostPinSecret, hwSecret, ghostSalt)
                AesGcmCipher.decrypt(ghostKek, ghostIv, ghostCipher, GHOST_SLOT_V3_AAD)
            } else {
                ghostKek = argon2.deriveKey256(pin, ghostSalt, params)
                AesGcmCipher.decrypt(ghostKek, ghostIv, ghostCipher)
            }
        } catch (_: Exception) {
            null
        } finally {
            SensitiveBuffer.wipe(ghostSalt)
            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(ghostPinSecret)
            SensitiveBuffer.wipe(ghostKek)
        }
    }

    private suspend fun resetLockoutOnSuccess() {
        val meta = preferencesStore.loadMetadata()
        if (meta.failedAttempts != 0 || meta.lockoutDurationMs != 0L) {
            val reset = LockoutStateMachine.resetOnSuccess(currentBootCount())
            preferencesStore.updateMetadata {
                it.copy(
                    failedAttempts = reset.failedAttempts,
                    lockoutAnchorElapsedMs = reset.anchorElapsedMs,
                    lockoutDurationMs = reset.lockoutDurationMs,
                    lockoutBootCount = reset.bootCount
                )
            }
        }
    }

    private suspend fun handleFailure(meta: VaultSecurityMetadata): LockoutFailureResult {
        val res = LockoutStateMachine.recordFailure(
            current = LockoutState(
                failedAttempts = meta.failedAttempts,
                anchorElapsedMs = meta.lockoutAnchorElapsedMs,
                lockoutDurationMs = meta.lockoutDurationMs,
                bootCount = meta.lockoutBootCount
            ),
            currentElapsedMs = currentElapsedMs(),
            currentBootCount = currentBootCount(),
            selfDestructEnabled = meta.selfDestructEnabled
        )
        if (res.shouldSelfDestructWipe) {
            wipeVaultCompletely()
            return res
        }
        preferencesStore.updateMetadata {
            it.copy(
                failedAttempts = res.updatedState.failedAttempts,
                lockoutAnchorElapsedMs = res.updatedState.anchorElapsedMs,
                lockoutDurationMs = res.updatedState.lockoutDurationMs,
                lockoutBootCount = res.updatedState.bootCount
            )
        }
        return res
    }
}
