package com.bxb.core.crypto

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher

sealed class Gate1VerifyResult {
    data object Success : Gate1VerifyResult()
    data class Failed(val attemptsUsed: Int, val lockoutSeconds: Long, val wiped: Boolean) : Gate1VerifyResult()
    data class LockedOut(val remainingSeconds: Long) : Gate1VerifyResult()
}

sealed class Gate2UnlockResult {
    data class UnlockedReal(val vaultMasterKey: ByteArray) : Gate2UnlockResult()
    data class UnlockedGhost(val ghostVaultKey: ByteArray) : Gate2UnlockResult()
    data class NeedPasswordSecondFactor(val hwFactorSecret: ByteArray) : Gate2UnlockResult()
    data class NeedBiometricFirstFactor(val reason: String) : Gate2UnlockResult()
    data class Failed(val attemptsUsed: Int, val lockoutSeconds: Long, val wiped: Boolean) : Gate2UnlockResult()
    data class LockedOut(val remainingSeconds: Long) : Gate2UnlockResult()
    data object BiometricInvalidated : Gate2UnlockResult()
}

/**
 * BxB Sigil Key-Hierarchy Repository:
 * - Random 256-bit VMK (Vault Master Key) seals SQLCipher + attachment keys.
 * - Maximum Mode (default when biometrics available): VMK wrapped by HKDF(KEK_pw || HwFactorSecret).
 * - Standard Mode (optional): VMK wrapped independently by KEK_pw OR KEK_hw.
 * - Optional Recovery Code slot wraps VMK under Argon2id(RecoveryCode) so enrolling a new fingerprint
 *   never causes irreversible data loss when invalidate-on-enrollment is active.
 */
class VaultSecurityRepository(
    private val context: Context,
    val keystoreManager: KeystoreManager,
    val preferencesStore: TinkPreferencesStore,
    private val argon2: Argon2KeyDeriver = Argon2KeyDeriver(),
    private val databaseNamesToWipe: List<String> = listOf("bxb_keep_real.db", "bxb_keep_ghost.db", "bxb_vault_v2.db")
) {
    private val secureRandom = SecureRandom()

    suspend fun loadMetadataResult(): MetadataLoadResult = withContext(Dispatchers.IO) {
        preferencesStore.loadMetadataResult()
    }

    suspend fun loadMetadata(): VaultSecurityMetadata = withContext(Dispatchers.IO) {
        preferencesStore.loadMetadata()
    }

    fun currentElapsedMs(): Long = SystemClock.elapsedRealtime()

    fun currentBootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    }.getOrDefault(0)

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

    suspend fun setupVault(
        gate1Pin: CharArray,
        gate2Password: CharArray,
        securityMode: AuthSecurityMode,
        biometricEncryptCipher: Cipher?,
        recoveryCode: CharArray? = null,
        calibrateKdf: Boolean = true
    ): ByteArray = withContext(Dispatchers.Default) {
        val params = if (calibrateKdf) argon2.calibrateOnDevice() else Argon2Params()
        val vmk = AesGcmCipher.generateRandomKey256()
        val gate1Hash = argon2.hashSecretForStorage(gate1Pin, params)

        val effectiveMode = if (securityMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
            AuthSecurityMode.MAXIMUM
        } else {
            AuthSecurityMode.STANDARD
        }

        val gate2Salt = argon2.generateSalt(16)
        val kekPw = argon2.deriveKey256(gate2Password, gate2Salt, params)

        var compositeSaltB64: String? = null
        var bioIvB64: String? = null
        var bioCipherB64: String? = null
        val gate2Sealed: SealedBox

        if (effectiveMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
            val hwSecret = AesGcmCipher.generateRandomKey256()
            val wrappedHw = biometricEncryptCipher.doFinal(hwSecret)
            bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
            bioCipherB64 = Base64.getEncoder().encodeToString(wrappedHw)

            val compositeSalt = argon2.generateSalt(16)
            val compositeKek = HkdfSha256.combineDualFactors(kekPw, hwSecret, compositeSalt)
            gate2Sealed = AesGcmCipher.encrypt(compositeKek, vmk, "bxb.max.v2".toByteArray())
            compositeSaltB64 = Base64.getEncoder().encodeToString(compositeSalt)

            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(compositeKek)
        } else {
            gate2Sealed = AesGcmCipher.encrypt(kekPw, vmk, "bxb.std.v2".toByteArray())
            if (biometricEncryptCipher != null) {
                val encryptedVmk = biometricEncryptCipher.doFinal(vmk)
                bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
                bioCipherB64 = Base64.getEncoder().encodeToString(encryptedVmk)
            }
        }
        SensitiveBuffer.wipe(kekPw)

        var recSaltB64: String? = null
        var recIvB64: String? = null
        var recCipherB64: String? = null
        if (recoveryCode != null && recoveryCode.isNotEmpty()) {
            val recSalt = argon2.generateSalt(16)
            val recKek = argon2.deriveKey256(recoveryCode, recSalt, params)
            val recSealed = AesGcmCipher.encrypt(recKek, vmk, "bxb.rec.v2".toByteArray())
            SensitiveBuffer.wipe(recKek)
            recSaltB64 = Base64.getEncoder().encodeToString(recSalt)
            recIvB64 = Base64.getEncoder().encodeToString(recSealed.iv)
            recCipherB64 = Base64.getEncoder().encodeToString(recSealed.ciphertext)
        }

        preferencesStore.saveMetadata(
            VaultSecurityMetadata(
                schemaVersion = 2,
                isOnboarded = true,
                authSecurityMode = effectiveMode,
                argon2Params = params,
                gate1PinHash = gate1Hash,
                gate2SaltB64 = Base64.getEncoder().encodeToString(gate2Salt),
                gate2SlotIvB64 = Base64.getEncoder().encodeToString(gate2Sealed.iv),
                gate2SlotCipherB64 = Base64.getEncoder().encodeToString(gate2Sealed.ciphertext),
                compositeSaltB64 = compositeSaltB64,
                biometricEnabled = biometricEncryptCipher != null,
                biometricSlotIvB64 = bioIvB64,
                biometricSlotCipherB64 = bioCipherB64,
                recoverySaltB64 = recSaltB64,
                recoverySlotIvB64 = recIvB64,
                recoverySlotCipherB64 = recCipherB64,
                lockoutBootCount = currentBootCount()
            )
        )
        vmk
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

    suspend fun verifyGate1Pin(pin: CharArray): Gate1VerifyResult = withContext(Dispatchers.Default) {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return@withContext Gate1VerifyResult.LockedOut(remSec)

        val meta = preferencesStore.loadMetadata()
        val storedHash = meta.gate1PinHash ?: return@withContext Gate1VerifyResult.Failed(1, 0L, false)
        val ok = argon2.verifyStoredHash(storedHash, pin)
        if (ok) {
            resetLockoutOnSuccess()
            return@withContext Gate1VerifyResult.Success
        }
        val outcome = handleFailure(meta)
        Gate1VerifyResult.Failed(outcome.updatedState.failedAttempts, outcome.lockoutSeconds, outcome.shouldSelfDestructWipe)
    }

    /**
     * Step A of Gate 2 when using biometrics:
     * - In STANDARD mode: unwraps VMK directly and unlocks.
     * - In MAXIMUM mode: unwraps [hwFactorSecret] and requires Vault Password in step B.
     */
    suspend fun unwrapBiometricFactor(unlockedCipher: Cipher): Gate2UnlockResult = withContext(Dispatchers.Default) {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return@withContext Gate2UnlockResult.LockedOut(remSec)

        val meta = preferencesStore.loadMetadata()
        val cipherB64 = meta.biometricSlotCipherB64 ?: return@withContext Gate2UnlockResult.BiometricInvalidated
        return@withContext try {
            val raw = Base64.getDecoder().decode(cipherB64)
            val unwrapped = unlockedCipher.doFinal(raw)
            if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM && meta.schemaVersion >= 2) {
                Gate2UnlockResult.NeedPasswordSecondFactor(unwrapped)
            } else {
                resetLockoutOnSuccess()
                Gate2UnlockResult.UnlockedReal(unwrapped)
            }
        } catch (_: Exception) {
            Gate2UnlockResult.BiometricInvalidated
        }
    }

    suspend fun unlockGate2WithPassword(
        password: CharArray,
        hwFactorSecret: ByteArray? = null
    ): Gate2UnlockResult = withContext(Dispatchers.Default) {
        val remSec = currentLockoutRemainingSeconds()
        if (remSec > 0L) return@withContext Gate2UnlockResult.LockedOut(remSec)

        val meta = preferencesStore.loadMetadata()
        val params = meta.argon2Params

        // Check optional Ghost Vault decoy first
        if (meta.ghostEnabled && !meta.ghostPinHash.isNullOrBlank() &&
            argon2.verifyStoredHash(meta.ghostPinHash, password)
        ) {
            val ghostSalt = Base64.getDecoder().decode(meta.ghostDbSaltB64)
            val ghostIv = Base64.getDecoder().decode(meta.ghostDbSlotIvB64)
            val ghostCipher = Base64.getDecoder().decode(meta.ghostDbSlotCipherB64)
            val ghostKek = argon2.deriveKey256(password, ghostSalt, params)
            return@withContext try {
                val ghostKey = AesGcmCipher.decrypt(ghostKek, ghostIv, ghostCipher)
                resetLockoutOnSuccess()
                Gate2UnlockResult.UnlockedGhost(ghostKey)
            } finally {
                SensitiveBuffer.wipe(ghostKek)
            }
        }

        val saltB64 = meta.gate2SaltB64 ?: return@withContext Gate2UnlockResult.Failed(1, 0L, false)
        val ivB64 = meta.gate2SlotIvB64 ?: return@withContext Gate2UnlockResult.Failed(1, 0L, false)
        val cipherB64 = meta.gate2SlotCipherB64 ?: return@withContext Gate2UnlockResult.Failed(1, 0L, false)

        val salt = Base64.getDecoder().decode(saltB64)
        val iv = Base64.getDecoder().decode(ivB64)
        val ciphertext = Base64.getDecoder().decode(cipherB64)
        val kekPw = argon2.deriveKey256(password, salt, params)

        return@withContext try {
            val vmk = if (meta.schemaVersion <= 1) {
                // Legacy BxB v1 single-factor envelope (no AAD)
                AesGcmCipher.decrypt(kekPw, iv, ciphertext)
            } else if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                if (hwFactorSecret == null) {
                    return@withContext Gate2UnlockResult.NeedBiometricFirstFactor(
                        "Maximum Security Mode requires registered biometric first, then vault password."
                    )
                }
                val compSalt = Base64.getDecoder().decode(
                    meta.compositeSaltB64 ?: error("Missing composite salt")
                )
                val compKek = HkdfSha256.combineDualFactors(kekPw, hwFactorSecret, compSalt)
                try {
                    AesGcmCipher.decrypt(compKek, iv, ciphertext, "bxb.max.v2".toByteArray())
                } finally {
                    SensitiveBuffer.wipe(compKek)
                }
            } else {
                // Standard v2 (try std AAD first, fallback to legacy empty AAD if migrated)
                runCatching {
                    AesGcmCipher.decrypt(kekPw, iv, ciphertext, "bxb.std.v2".toByteArray())
                }.getOrElse {
                    AesGcmCipher.decrypt(kekPw, iv, ciphertext)
                }
            }

            if (meta.schemaVersion <= 1) {
                // Upgrade schema marker cleanly in place
                preferencesStore.updateMetadata { it.copy(schemaVersion = 2) }
            }
            resetLockoutOnSuccess()
            Gate2UnlockResult.UnlockedReal(vmk)
        } catch (_: Exception) {
            val outcome = handleFailure(meta)
            Gate2UnlockResult.Failed(outcome.updatedState.failedAttempts, outcome.lockoutSeconds, outcome.shouldSelfDestructWipe)
        } finally {
            SensitiveBuffer.wipe(kekPw)
        }
    }

    suspend fun recoverVmkWithRecoveryCode(recoveryCode: CharArray): Gate2UnlockResult =
        withContext(Dispatchers.Default) {
            val remSec = currentLockoutRemainingSeconds()
            if (remSec > 0L) return@withContext Gate2UnlockResult.LockedOut(remSec)

            val meta = preferencesStore.loadMetadata()
            val saltB64 = meta.recoverySaltB64
            val ivB64 = meta.recoverySlotIvB64
            val cipherB64 = meta.recoverySlotCipherB64
            if (saltB64 == null || ivB64 == null || cipherB64 == null) {
                return@withContext Gate2UnlockResult.Failed(1, 0L, false)
            }

            val recSalt = Base64.getDecoder().decode(saltB64)
            val recIv = Base64.getDecoder().decode(ivB64)
            val recCipher = Base64.getDecoder().decode(cipherB64)
            val recKek = argon2.deriveKey256(recoveryCode, recSalt, meta.argon2Params)

            return@withContext try {
                val vmk = AesGcmCipher.decrypt(recKek, recIv, recCipher, "bxb.rec.v2".toByteArray())
                resetLockoutOnSuccess()
                Gate2UnlockResult.UnlockedReal(vmk)
            } catch (_: Exception) {
                val outcome = handleFailure(meta)
                Gate2UnlockResult.Failed(outcome.updatedState.failedAttempts, outcome.lockoutSeconds, outcome.shouldSelfDestructWipe)
            } finally {
                SensitiveBuffer.wipe(recKek)
            }
        }

    suspend fun updateSecurityFactors(
        vmk: ByteArray,
        vaultPassword: CharArray,
        securityMode: AuthSecurityMode,
        biometricEncryptCipher: Cipher?
    ) = withContext(Dispatchers.Default) {
        val meta = preferencesStore.loadMetadata()
        val params = meta.argon2Params
        val salt = argon2.generateSalt(16)
        val kekPw = argon2.deriveKey256(vaultPassword, salt, params)

        val effectiveMode = if (securityMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
            AuthSecurityMode.MAXIMUM
        } else {
            AuthSecurityMode.STANDARD
        }

        var compSaltB64: String? = null
        var bioIvB64: String? = null
        var bioCipherB64: String? = null
        val gate2Sealed: SealedBox

        if (effectiveMode == AuthSecurityMode.MAXIMUM && biometricEncryptCipher != null) {
            val hwSecret = AesGcmCipher.generateRandomKey256()
            val wrappedHw = biometricEncryptCipher.doFinal(hwSecret)
            bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
            bioCipherB64 = Base64.getEncoder().encodeToString(wrappedHw)

            val compSalt = argon2.generateSalt(16)
            val compKek = HkdfSha256.combineDualFactors(kekPw, hwSecret, compSalt)
            gate2Sealed = AesGcmCipher.encrypt(compKek, vmk, "bxb.max.v2".toByteArray())
            compSaltB64 = Base64.getEncoder().encodeToString(compSalt)

            SensitiveBuffer.wipe(hwSecret)
            SensitiveBuffer.wipe(compKek)
        } else {
            gate2Sealed = AesGcmCipher.encrypt(kekPw, vmk, "bxb.std.v2".toByteArray())
            if (biometricEncryptCipher != null) {
                val encVmk = biometricEncryptCipher.doFinal(vmk)
                bioIvB64 = Base64.getEncoder().encodeToString(biometricEncryptCipher.iv)
                bioCipherB64 = Base64.getEncoder().encodeToString(encVmk)
            }
        }
        SensitiveBuffer.wipe(kekPw)

        preferencesStore.updateMetadata {
            it.copy(
                schemaVersion = 2,
                authSecurityMode = effectiveMode,
                gate2SaltB64 = Base64.getEncoder().encodeToString(salt),
                gate2SlotIvB64 = Base64.getEncoder().encodeToString(gate2Sealed.iv),
                gate2SlotCipherB64 = Base64.getEncoder().encodeToString(gate2Sealed.ciphertext),
                compositeSaltB64 = compSaltB64,
                biometricEnabled = biometricEncryptCipher != null,
                biometricSlotIvB64 = bioIvB64,
                biometricSlotCipherB64 = bioCipherB64
            )
        }
    }

    suspend fun invalidateBiometricSlot() = withContext(Dispatchers.IO) {
        keystoreManager.deleteBiometricKey()
        preferencesStore.updateMetadata {
            it.copy(
                biometricEnabled = false,
                biometricSlotIvB64 = null,
                biometricSlotCipherB64 = null
            )
        }
    }

    suspend fun configureGhostVault(decoyPassword: CharArray) = withContext(Dispatchers.Default) {
        val meta = preferencesStore.loadMetadata()
        val params = meta.argon2Params
        val ghostHash = argon2.hashSecretForStorage(decoyPassword, params)
        val ghostDbKey = AesGcmCipher.generateRandomKey256()
        val ghostSalt = argon2.generateSalt(16)
        val ghostKek = argon2.deriveKey256(decoyPassword, ghostSalt, params)
        val sealed = AesGcmCipher.encrypt(ghostKek, ghostDbKey)
        SensitiveBuffer.wipe(ghostKek)
        SensitiveBuffer.wipe(ghostDbKey)

        preferencesStore.updateMetadata {
            it.copy(
                ghostEnabled = true,
                ghostPinHash = ghostHash,
                ghostDbSaltB64 = Base64.getEncoder().encodeToString(ghostSalt),
                ghostDbSlotIvB64 = Base64.getEncoder().encodeToString(sealed.iv),
                ghostDbSlotCipherB64 = Base64.getEncoder().encodeToString(sealed.ciphertext)
            )
        }
    }

    suspend fun disableGhostVault() = withContext(Dispatchers.IO) {
        databaseNamesToWipe.filter { it.contains("ghost") }.forEach { context.deleteDatabase(it) }
        preferencesStore.updateMetadata {
            it.copy(
                ghostEnabled = false,
                ghostPinHash = null,
                ghostDbSaltB64 = null,
                ghostDbSlotIvB64 = null,
                ghostDbSlotCipherB64 = null
            )
        }
    }

    suspend fun wipeVaultCompletely() = withContext(Dispatchers.IO) {
        keystoreManager.deleteBiometricKey()
        databaseNamesToWipe.forEach { context.deleteDatabase(it) }
        val blobDir = java.io.File(context.noBackupFilesDir, "vault_blobs")
        if (blobDir.exists()) blobDir.deleteRecursively()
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
