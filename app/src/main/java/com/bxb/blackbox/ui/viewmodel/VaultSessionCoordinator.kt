package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import com.bxb.blackbox.BxBContainer
import com.bxb.core.crypto.Argon2Params
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.AutoLockTimeout
import com.bxb.core.crypto.BiometricHardwareStatus
import com.bxb.core.crypto.DeviceTamperReport
import com.bxb.core.crypto.MetadataLoadResult
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.crypto.StillThemeMode
import com.bxb.core.crypto.VaultSecurityMetadata
import com.bxb.core.vault.VaultReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LockStage {
    LOADING,
    ONBOARDING,
    LEGACY_MIGRATION,
    PIN_LOGIN,
    UNLOCKED
}

data class SessionUiState(
    val lockStage: LockStage = LockStage.LOADING,
    val isGhostSession: Boolean = false,
    val metadataCorrupted: Boolean = false,
    val stillThemeMode: StillThemeMode = StillThemeMode.LIGHT,
    val authSecurityMode: AuthSecurityMode = AuthSecurityMode.STANDARD,
    val biometricStatus: BiometricHardwareStatus = BiometricHardwareStatus.Unavailable,
    val biometricEnabled: Boolean = false,
    val biometricInvalidated: Boolean = false,
    val cardsPinConfigured: Boolean = false,
    val isCardsUnlocked: Boolean = false,
    val ghostEnabled: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATE,
    val lockOnScreenOff: Boolean = true,
    val optionalShimmerEnabled: Boolean = false,
    val intruderPhotoEnabled: Boolean = false,
    val selfDestructEnabled: Boolean = false,
    val sensorShieldEnabled: Boolean = true,
    val remindersEnabled: Boolean = false,
    val hasStrongBox: Boolean = false,
    val argon2Params: Argon2Params = Argon2Params(),
    val lastBackupEpochMs: Long = 0L,
    val lastBackupReminderDismissedMs: Long = 0L,
    val tamperReport: DeviceTamperReport = DeviceTamperReport(false, false, false, false, false),
    val clipboardBurnSeconds: Int = 0,
    val privacyVeilVisible: Boolean = false,
    val statusBanner: String? = null
)

/**
 * Shared coordinator managing vault unlock lifecycle (A17 PIN + Biometric only),
 * dedicated 6-digit Cards-only lock state, MDM policies, 15s clipboard burn timer,
 * and instant RAM zeroization on lock/stop.
 */
class VaultSessionCoordinator(
    private val app: Application,
    private val container: BxBContainer
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    private var lastBackgroundEpochMs: Long = 0L
    private var clipboardCountdownJob: Job? = null
    private var bannerClearJob: Job? = null

    init {
        scope.launch {
            container.vaultRepository.isCardsSectionUnlocked.collect { cardsOpen ->
                _state.update { it.copy(isCardsUnlocked = cardsOpen) }
            }
        }
        refreshFromStorage()
    }

    fun refreshFromStorage() {
        scope.launch {
            val (bioStatus, strongBox, report, res) = withContext(Dispatchers.IO) {
                container.distributionBridge.refreshMdmPolicy()
                val bio = container.biometricAuthHelper.checkStrongBiometricStatus()
                val sb = container.keystoreManager.hasStrongBoxSupport()
                val tamper = container.securityScanner.scan()
                val metaResult = container.securityRepository.loadMetadataResult()
                Quad(bio, sb, tamper, metaResult)
            }
            when (res) {
                is MetadataLoadResult.Empty -> {
                    _state.update {
                        it.copy(
                            lockStage = LockStage.ONBOARDING,
                            metadataCorrupted = false,
                            biometricStatus = bioStatus,
                            hasStrongBox = strongBox,
                            tamperReport = report,
                            stillThemeMode = StillThemeMode.LIGHT
                        )
                    }
                }
                is MetadataLoadResult.Corrupted -> {
                    _state.update {
                        it.copy(
                            lockStage = LockStage.ONBOARDING,
                            metadataCorrupted = true,
                            biometricStatus = bioStatus,
                            hasStrongBox = strongBox,
                            tamperReport = report,
                            statusBanner = "Keystore metadata unavailable; reset or import a backup."
                        )
                    }
                }
                is MetadataLoadResult.Loaded -> {
                    applyMetadata(res.metadata, bioStatus, strongBox, report)
                }
            }
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun applyMetadata(
        meta: VaultSecurityMetadata,
        bioStatus: BiometricHardwareStatus = _state.value.biometricStatus,
        strongBox: Boolean = _state.value.hasStrongBox,
        report: DeviceTamperReport = _state.value.tamperReport
    ) {
        val currentStage = _state.value.lockStage
        val isLegacyUnmigrated = meta.isOnboarded && meta.schemaVersion < 3 && meta.pinVerifierHash.isNullOrBlank()
        val targetStage = when {
            !meta.isOnboarded -> LockStage.ONBOARDING
            isLegacyUnmigrated -> LockStage.LEGACY_MIGRATION
            currentStage == LockStage.UNLOCKED -> LockStage.UNLOCKED
            else -> LockStage.PIN_LOGIN
        }
        _state.update {
            it.copy(
                lockStage = targetStage,
                metadataCorrupted = false,
                stillThemeMode = StillThemeMode.LIGHT,
                authSecurityMode = meta.authSecurityMode,
                biometricStatus = bioStatus,
                biometricEnabled = meta.biometricEnabled,
                biometricInvalidated = meta.biometricInvalidated,
                cardsPinConfigured = !meta.cardsPinHash.isNullOrBlank(),
                ghostEnabled = meta.ghostEnabled,
                autoLockTimeout = meta.autoLockTimeout,
                lockOnScreenOff = meta.lockOnScreenOff,
                optionalShimmerEnabled = meta.optionalShimmerEnabled,
                intruderPhotoEnabled = meta.intruderPhotoEnabled,
                selfDestructEnabled = meta.selfDestructEnabled,
                sensorShieldEnabled = meta.sensorShieldEnabled,
                remindersEnabled = meta.remindersEnabled,
                hasStrongBox = strongBox,
                argon2Params = meta.argon2Params,
                lastBackupEpochMs = meta.lastBackupEpochMs,
                lastBackupReminderDismissedMs = meta.lastBackupReminderDismissedMs,
                tamperReport = report
            )
        }
    }

    suspend fun openRealVaultAndUnlock(vmk: ByteArray, isInitialSetup: Boolean = false) {
        try {
            container.vaultRepository.openRealVault(vmk)
            val meta = container.securityRepository.loadMetadata()
            applyMetadata(meta)
            val banner = when {
                isInitialSetup -> "BxB vault initialized on this device."
                meta.biometricInvalidated -> "Biometric key invalidated after OS enrollment change · re-enable in Vault Seal."
                else -> null
            }
            _state.update {
                it.copy(
                    lockStage = LockStage.UNLOCKED,
                    isGhostSession = false,
                    privacyVeilVisible = false,
                    statusBanner = banner
                )
            }
            syncReminderState()
        } finally {
            SensitiveBuffer.wipe(vmk)
        }
    }

    suspend fun openGhostVaultAndUnlock(ghostKey: ByteArray) {
        try {
            container.vaultRepository.openGhostVault(ghostKey)
            val meta = container.securityRepository.loadMetadata()
            applyMetadata(meta)
            _state.update {
                it.copy(
                    lockStage = LockStage.UNLOCKED,
                    isGhostSession = true,
                    privacyVeilVisible = false,
                    statusBanner = null
                )
            }
        } finally {
            SensitiveBuffer.wipe(ghostKey)
        }
    }

    fun showBanner(message: String, autoDismissMs: Long = 4000L) {
        _state.update { it.copy(statusBanner = message) }
        bannerClearJob?.cancel()
        bannerClearJob = scope.launch {
            delay(autoDismissMs)
            _state.update { current ->
                if (current.statusBanner == message) current.copy(statusBanner = null) else current
            }
        }
    }

    fun clearBanner() {
        bannerClearJob?.cancel()
        _state.update { it.copy(statusBanner = null) }
    }

    fun dismissBackupReminderBanner() {
        val now = System.currentTimeMillis()
        scope.launch {
            val updated = container.preferencesStore.updateMetadata {
                it.copy(lastBackupReminderDismissedMs = now)
            }
            applyMetadata(updated)
        }
    }

    fun copySensitiveSecret(label: String, secret: String, autoWipeSeconds: Long = 15L) {
        if (secret.isBlank()) return
        container.clipboardHelper.copySensitive(label, secret, autoWipeSeconds) {
            _state.update { it.copy(clipboardBurnSeconds = 0) }
        }
        clipboardCountdownJob?.cancel()
        clipboardCountdownJob = scope.launch {
            var remaining = autoWipeSeconds.toInt()
            while (isActive && remaining > 0) {
                _state.update { it.copy(clipboardBurnSeconds = remaining) }
                delay(1000L)
                remaining--
            }
            _state.update { it.copy(clipboardBurnSeconds = 0) }
        }
    }

    fun clearClipboardNow() {
        clipboardCountdownJob?.cancel()
        container.clipboardHelper.wipeNow()
        _state.update { it.copy(clipboardBurnSeconds = 0) }
    }

    fun lockCardsSectionOnly() {
        container.vaultRepository.lockCardsSection()
        _state.update { it.copy(isCardsUnlocked = false) }
    }

    fun onActivityPaused() {
        lastBackgroundEpochMs = System.currentTimeMillis()
        if (_state.value.lockStage == LockStage.UNLOCKED) {
            _state.update { it.copy(privacyVeilVisible = true) }
        }
    }

    fun onActivityStopped() {
        if (_state.value.lockStage != LockStage.UNLOCKED) return
        val timeoutMs = effectiveBackgroundTimeoutMs(
            userSetting = _state.value.autoLockTimeout,
            mdmMaxSeconds = container.distributionBridge.mdmPolicy.value.forcedAutoLockSeconds
        )
        if (timeoutMs == 0L) {
            lockVault(reason = null)
        } else {
            lockCardsSectionOnly()
        }
    }

    fun onActivityResumed() {
        container.distributionBridge.refreshMdmPolicy()
        if (_state.value.lockStage != LockStage.UNLOCKED) {
            _state.update { it.copy(privacyVeilVisible = false) }
            return
        }
        val elapsed = if (lastBackgroundEpochMs == 0L) 0L else System.currentTimeMillis() - lastBackgroundEpochMs
        val timeoutMs = effectiveBackgroundTimeoutMs(
            userSetting = _state.value.autoLockTimeout,
            mdmMaxSeconds = container.distributionBridge.mdmPolicy.value.forcedAutoLockSeconds
        )
        if (elapsed > timeoutMs) {
            lockVault(reason = "Auto-sealed after background timeout.")
        } else {
            _state.update { it.copy(privacyVeilVisible = false) }
        }
    }

    fun onScreenOff() {
        if (_state.value.lockStage == LockStage.UNLOCKED && _state.value.lockOnScreenOff) {
            lockVault(reason = null)
        }
    }

    fun dismissPrivacyVeil() {
        if (_state.value.lockStage == LockStage.UNLOCKED) {
            _state.update { it.copy(privacyVeilVisible = false) }
        }
    }

    fun lockVault(reason: String? = null) {
        clipboardCountdownJob?.cancel()
        container.clipboardHelper.wipeNow()
        scope.launch {
            val stage = withContext(Dispatchers.IO) {
                container.vaultRepository.closeAndWipeMemory()
                val meta = container.securityRepository.loadMetadata()
                val isLegacyUnmigrated = meta.isOnboarded && meta.schemaVersion < 3 && meta.pinVerifierHash.isNullOrBlank()
                when {
                    !meta.isOnboarded -> LockStage.ONBOARDING
                    isLegacyUnmigrated -> LockStage.LEGACY_MIGRATION
                    else -> LockStage.PIN_LOGIN
                }
            }
            _state.update {
                it.copy(
                    lockStage = stage,
                    isGhostSession = false,
                    isCardsUnlocked = false,
                    clipboardBurnSeconds = 0,
                    privacyVeilVisible = false,
                    statusBanner = reason
                )
            }
        }
    }

    fun syncReminderState() {
        val summaries = container.vaultRepository.itemSummaries.value
        val enabled = _state.value.remindersEnabled
        val hasExpiring = summaries.any { isMonthYearExpiringOrExpired(it.expiryMonthYear) }
        scope.launch(Dispatchers.IO) {
            VaultReminderWorker.updateReminderFlag(app, enabled, hasExpiring)
        }
    }

    companion object {
        fun effectiveBackgroundTimeoutMs(userSetting: AutoLockTimeout, mdmMaxSeconds: Int?): Long {
            if (mdmMaxSeconds == null) return userSetting.durationMs
            val clampedMs = (mdmMaxSeconds.toLong().coerceAtLeast(0L)) * 1000L
            return minOf(userSetting.durationMs, clampedMs)
        }

        fun isMonthYearExpiringOrExpired(expiry: String?): Boolean {
            if (expiry.isNullOrBlank()) return false
            val parts = expiry.split('/')
            if (parts.size != 2) return false
            val mm = parts[0].toIntOrNull() ?: return false
            val yyRaw = parts[1].toIntOrNull() ?: return false
            if (mm !in 1..12) return false
            val fullYear = if (yyRaw < 100) 2000 + yyRaw else yyRaw
            return runCatching {
                val target = java.time.YearMonth.of(fullYear, mm)
                val limit = java.time.YearMonth.now().plusMonths(1)
                !target.isAfter(limit)
            }.getOrDefault(false)
        }
    }
}
