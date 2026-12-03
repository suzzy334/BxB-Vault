package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricHardwareStatus
import com.bxb.core.crypto.BiometricUnlockResult
import com.bxb.core.crypto.PinUnlockResult
import com.bxb.core.crypto.RecoveryUnlockResult
import com.bxb.core.crypto.SensitiveBuffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.crypto.Cipher

data class AuthUiState(
    val isBusy: Boolean = false,
    val pinInput: String = "",
    val pinErrorTrigger: Int = 0,
    val pinSuccess: Boolean = false,
    val gateErrorMessage: String? = null,
    val lockoutRemainingSeconds: Long = 0L,
    val lockoutTotalSeconds: Long = 0L,
    val awaitingBiometricSecondFactor: Boolean = false,
    val awaitingPinAfterBiometric: Boolean = false,
    val bioInvalidatedPrompt: Boolean = false,
    val recoveryDialogVisible: Boolean = false,
    val onboardingGeneratedRecoveryCode: String? = null,
    val pendingOnboardingRecoveryAck: Boolean = false
)

/**
 * A17 Authentication ViewModel:
 * - Login is 6-digit PIN or Class 3 Biometric only (Fast = PIN OR Bio; Strict = PIN AND Bio).
 * - Zero Vault Password field in onboarding or login.
 * - Legacy one-time migration path preserved for pre-V1 test vaults.
 */
class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val session get() = container.sessionCoordinator

    private val _uiState = MutableStateFlow(
        AuthUiState(
            onboardingGeneratedRecoveryCode = container.securityRepository.generateRecoveryCode()
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var pendingBioFactorSecret: ByteArray? = null
    private var pendingStrictPinChars: CharArray? = null
    private var pendingSetupVmk: ByteArray? = null
    private var lockoutTimerJob: Job? = null

    init {
        viewModelScope.launch {
            val rem = container.securityRepository.currentLockoutRemainingSeconds()
            if (rem > 0L) startLockoutTicker(rem)
        }
    }

    fun appendLoginPinDigit(digit: Char, activity: FragmentActivity? = null) {
        val st = _uiState.value
        if (st.lockoutRemainingSeconds > 0L || st.isBusy || st.pinSuccess) return
        val next = st.pinInput + digit
        if (next.length <= 6) {
            _uiState.update { it.copy(pinInput = next, gateErrorMessage = null) }
            if (next.length == 6) {
                submitLoginPin(next, activity)
            }
        }
    }

    fun backspaceLoginPin() {
        if (_uiState.value.isBusy || _uiState.value.pinSuccess) return
        val cur = _uiState.value.pinInput
        if (cur.isNotEmpty()) {
            _uiState.update { it.copy(pinInput = cur.dropLast(1), gateErrorMessage = null) }
        }
    }

    fun clearLoginPin() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(pinInput = "", gateErrorMessage = null) }
    }

    private fun submitLoginPin(pinStr: String, activity: FragmentActivity?) {
        val chars = pinStr.toCharArray()
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            when (val res = container.securityRepository.unlockWithPin(chars, pendingBioFactorSecret)) {
                is PinUnlockResult.UnlockedReal -> {
                    SensitiveBuffer.wipe(chars)
                    clearSecondFactorSecrets()
                    signalSuccessAndEnterVault(res.vaultMasterKey)
                }
                is PinUnlockResult.UnlockedGhost -> {
                    SensitiveBuffer.wipe(chars)
                    clearSecondFactorSecrets()
                    _uiState.update { it.copy(isBusy = false, pinInput = "", pinSuccess = true) }
                    delay(140L)
                    _uiState.update { it.copy(pinSuccess = false) }
                    session.openGhostVaultAndUnlock(res.ghostVaultKey)
                }
                PinUnlockResult.NeedBiometricSecondFactor -> {
                    SensitiveBuffer.wipe(pendingStrictPinChars)
                    pendingStrictPinChars = chars
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pinInput = "",
                            awaitingBiometricSecondFactor = true,
                            gateErrorMessage = null
                        )
                    }
                    if (activity != null) {
                        triggerBiometricLogin(activity)
                    }
                }
                PinUnlockResult.BiometricInvalidatedRecoveryRequired -> {
                    SensitiveBuffer.wipe(chars)
                    clearSecondFactorSecrets()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pinInput = "",
                            pinErrorTrigger = it.pinErrorTrigger + 1,
                            bioInvalidatedPrompt = true,
                            gateErrorMessage = "Device biometrics changed. Use your Recovery Code to re-seal biometrics."
                        )
                    }
                }
                PinUnlockResult.HardwareSecretUnavailable -> {
                    SensitiveBuffer.wipe(chars)
                    clearSecondFactorSecrets()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pinInput = "",
                            pinErrorTrigger = it.pinErrorTrigger + 1,
                            gateErrorMessage = "Hardware keystore secret unavailable. Use Recovery Code."
                        )
                    }
                }
                is PinUnlockResult.Failed -> {
                    SensitiveBuffer.wipe(chars)
                    if (res.wiped) {
                        clearSecondFactorSecrets()
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                pinInput = "",
                                awaitingBiometricSecondFactor = false,
                                awaitingPinAfterBiometric = false,
                                pinErrorTrigger = it.pinErrorTrigger + 1,
                                gateErrorMessage = "Vault self-destruct limit reached. Encrypted data erased."
                            )
                        }
                        session.refreshFromStorage()
                    } else {
                        if (res.lockoutSeconds > 0L) startLockoutTicker(res.lockoutSeconds)
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                pinInput = "",
                                pinErrorTrigger = it.pinErrorTrigger + 1,
                                gateErrorMessage = if (res.lockoutSeconds > 0L) {
                                    "Cooldown · ${res.lockoutSeconds}s"
                                } else {
                                    "Incorrect PIN (attempt ${res.attemptsUsed})"
                                }
                            )
                        }
                    }
                }
                is PinUnlockResult.LockedOut -> {
                    SensitiveBuffer.wipe(chars)
                    startLockoutTicker(res.remainingSeconds)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pinInput = "",
                            pinErrorTrigger = it.pinErrorTrigger + 1,
                            gateErrorMessage = "Cooldown · ${res.remainingSeconds}s"
                        )
                    }
                }
            }
        }
    }

    fun triggerBiometricLogin(activity: FragmentActivity?) {
        if (activity == null) {
            _uiState.update { it.copy(gateErrorMessage = "Biometric prompt requires a FragmentActivity host.") }
            return
        }
        if (_uiState.value.lockoutRemainingSeconds > 0L || _uiState.value.isBusy) return
        viewModelScope.launch {
            val meta = container.securityRepository.loadMetadata()
            val ivB64 = meta.biometricSlotIvB64
            if (meta.biometricInvalidated) {
                _uiState.update {
                    it.copy(
                        bioInvalidatedPrompt = true,
                        gateErrorMessage = if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                            "Device biometrics changed. Use Recovery Code to unlock and re-enable biometrics."
                        } else {
                            "Device biometrics changed. Enter 6-digit PIN and re-enable biometric."
                        }
                    )
                }
                return@launch
            }
            if (!meta.biometricEnabled || ivB64.isNullOrBlank()) {
                _uiState.update { it.copy(gateErrorMessage = "Biometric login is not enabled.") }
                return@launch
            }

            val iv = java.util.Base64.getDecoder().decode(ivB64)
            container.biometricAuthHelper.tryPrepareDecryptCipher(container.keystoreManager, iv).fold(
                onSuccess = { decryptCipher ->
                    container.biometricAuthHelper.authenticateWithCrypto(
                        activity = activity,
                        title = "Unseal BxB Vault",
                        subtitle = if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                            "Strict Mode · Verify Class 3 biometric"
                        } else {
                            "Confirm fingerprint to unlock"
                        },
                        negativeButtonText = "Use PIN",
                        cipher = decryptCipher,
                        onSuccess = { unlockedCipher ->
                            viewModelScope.launch {
                                when (val res = container.securityRepository.unwrapBiometricSlot(unlockedCipher)) {
                                    is BiometricUnlockResult.UnlockedReal -> {
                                        clearSecondFactorSecrets()
                                        signalSuccessAndEnterVault(res.vaultMasterKey)
                                    }
                                    is BiometricUnlockResult.NeedPinSecondFactor -> {
                                        SensitiveBuffer.wipe(pendingBioFactorSecret)
                                        pendingBioFactorSecret = res.bioFactorSecret
                                        val strictPin = pendingStrictPinChars
                                        if (strictPin != null) {
                                            pendingStrictPinChars = null
                                            val pinOutcome = container.securityRepository.unlockWithPin(strictPin, pendingBioFactorSecret)
                                            SensitiveBuffer.wipe(strictPin)
                                            if (pinOutcome is PinUnlockResult.UnlockedReal) {
                                                clearSecondFactorSecrets()
                                                signalSuccessAndEnterVault(pinOutcome.vaultMasterKey)
                                                return@launch
                                            }
                                        }
                                        _uiState.update {
                                            it.copy(
                                                awaitingBiometricSecondFactor = false,
                                                awaitingPinAfterBiometric = true,
                                                gateErrorMessage = null
                                            )
                                        }
                                    }
                                    BiometricUnlockResult.BiometricInvalidated -> {
                                        handleBiometricInvalidatedState(meta.authSecurityMode)
                                    }
                                    is BiometricUnlockResult.LockedOut -> {
                                        startLockoutTicker(res.remainingSeconds)
                                    }
                                }
                            }
                        },
                        onError = { msg ->
                            if (msg != "Cancelled") {
                                _uiState.update { it.copy(gateErrorMessage = msg) }
                            }
                        }
                    )
                },
                onFailure = {
                    viewModelScope.launch {
                        container.securityRepository.markBiometricInvalidated()
                        handleBiometricInvalidatedState(meta.authSecurityMode)
                    }
                }
            )
        }
    }

    private fun handleBiometricInvalidatedState(mode: AuthSecurityMode) {
        clearSecondFactorSecrets()
        _uiState.update {
            it.copy(
                isBusy = false,
                awaitingBiometricSecondFactor = false,
                bioInvalidatedPrompt = true,
                gateErrorMessage = if (mode == AuthSecurityMode.MAXIMUM) {
                    "Biometric enrollment changed on device. Unlock with Recovery Code."
                } else {
                    "Biometric enrollment changed. Unlock with 6-digit PIN and re-enable biometrics."
                }
            )
        }
    }

    fun completeOnboardingSetup(
        activity: FragmentActivity?,
        pin: CharArray,
        requestedMode: AuthSecurityMode,
        enableBiometrics: Boolean
    ) {
        val bioReady = container.biometricAuthHelper.checkStrongBiometricStatus() == BiometricHardwareStatus.Ready
        if (enableBiometrics && bioReady && activity != null) {
            val cipherResult = container.biometricAuthHelper.tryPrepareEncryptCipher(container.keystoreManager)
            cipherResult.fold(
                onSuccess = { encryptCipher ->
                    container.biometricAuthHelper.authenticateWithCrypto(
                        activity = activity,
                        title = "Bind Class 3 Biometric",
                        subtitle = if (requestedMode == AuthSecurityMode.MAXIMUM) {
                            "Strict Mode · Requires PIN and biometric"
                        } else {
                            "Fast Mode · Unlock with biometric or 6-digit PIN"
                        },
                        negativeButtonText = "Use PIN Only",
                        cipher = encryptCipher,
                        onSuccess = { authedCipher ->
                            finalizeOnboarding(pin, requestedMode, authedCipher)
                        },
                        onError = { msg ->
                            if (msg == "Cancelled" && requestedMode == AuthSecurityMode.STANDARD) {
                                finalizeOnboarding(pin, AuthSecurityMode.STANDARD, null)
                            } else {
                                SensitiveBuffer.wipe(pin)
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        gateErrorMessage = if (msg == "Cancelled") "Biometric skipped." else msg
                                    )
                                }
                            }
                        }
                    )
                },
                onFailure = {
                    finalizeOnboarding(pin, AuthSecurityMode.STANDARD, null)
                }
            )
        } else {
            finalizeOnboarding(pin, AuthSecurityMode.STANDARD, null)
        }
    }

    private fun finalizeOnboarding(
        pin: CharArray,
        mode: AuthSecurityMode,
        biometricCipher: Cipher?
    ) {
        val recCode = (_uiState.value.onboardingGeneratedRecoveryCode
            ?: container.securityRepository.generateRecoveryCode()).toCharArray()
        val recStr = String(recCode)
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            try {
                val vmk = container.securityRepository.setupVaultWithPin(
                    pin = pin,
                    securityMode = mode,
                    biometricEncryptCipher = biometricCipher,
                    recoveryCode = recCode,
                    calibrateKdf = true
                )
                SensitiveBuffer.wipe(pendingSetupVmk)
                pendingSetupVmk = vmk
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        onboardingGeneratedRecoveryCode = recStr,
                        pendingOnboardingRecoveryAck = true
                    )
                }
            } finally {
                SensitiveBuffer.wipe(pin)
                SensitiveBuffer.wipe(recCode)
            }
        }
    }

    fun confirmRecoveryCodeSavedAndEnterVault() {
        val vmk = pendingSetupVmk ?: return
        pendingSetupVmk = null
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingOnboardingRecoveryAck = false,
                    onboardingGeneratedRecoveryCode = null
                )
            }
            session.openRealVaultAndUnlock(vmk, isInitialSetup = true)
        }
    }

    fun migrateLegacyVaultWithPassword(
        activity: FragmentActivity?,
        legacyPassword: CharArray,
        newPin: CharArray,
        requestedMode: AuthSecurityMode,
        enableBiometrics: Boolean
    ) {
        if (activity == null) {
            SensitiveBuffer.wipe(legacyPassword)
            SensitiveBuffer.wipe(newPin)
            return
        }
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            val meta = container.securityRepository.loadMetadata()
            if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM && !meta.biometricSlotIvB64.isNullOrBlank()) {
                val iv = java.util.Base64.getDecoder().decode(meta.biometricSlotIvB64)
                container.biometricAuthHelper.tryPrepareDecryptCipher(container.keystoreManager, iv).fold(
                    onSuccess = { decryptCipher ->
                        container.biometricAuthHelper.authenticateWithCrypto(
                            activity = activity,
                            title = "Migrate Vault to A17 PIN",
                            subtitle = "Confirm legacy biometric to unwrap VMK",
                            negativeButtonText = "Cancel",
                            cipher = decryptCipher,
                            onSuccess = { unlocked ->
                                viewModelScope.launch {
                                    val vmk = container.securityRepository.unwrapLegacyPasswordVmk(legacyPassword, unlocked)
                                    SensitiveBuffer.wipe(legacyPassword)
                                    finishLegacyMigration(activity, vmk, newPin, requestedMode, enableBiometrics)
                                }
                            },
                            onError = { msg ->
                                SensitiveBuffer.wipe(legacyPassword)
                                SensitiveBuffer.wipe(newPin)
                                _uiState.update { it.copy(isBusy = false, gateErrorMessage = msg) }
                            }
                        )
                    },
                    onFailure = {
                        SensitiveBuffer.wipe(legacyPassword)
                        SensitiveBuffer.wipe(newPin)
                        _uiState.update {
                            it.copy(isBusy = false, gateErrorMessage = "Legacy biometric unavailable; reset vault cleanly.")
                        }
                    }
                )
            } else {
                val vmk = container.securityRepository.unwrapLegacyPasswordVmk(legacyPassword)
                SensitiveBuffer.wipe(legacyPassword)
                finishLegacyMigration(activity, vmk, newPin, requestedMode, enableBiometrics)
            }
        }
    }

    private fun finishLegacyMigration(
        activity: FragmentActivity,
        vmk: ByteArray?,
        newPin: CharArray,
        requestedMode: AuthSecurityMode,
        enableBiometrics: Boolean
    ) {
        if (vmk == null) {
            SensitiveBuffer.wipe(newPin)
            _uiState.update {
                it.copy(isBusy = false, gateErrorMessage = "Legacy password incorrect.")
            }
            return
        }
        val bioReady = container.biometricAuthHelper.checkStrongBiometricStatus() == BiometricHardwareStatus.Ready
        if (enableBiometrics && bioReady) {
            container.biometricAuthHelper.tryPrepareEncryptCipher(container.keystoreManager).fold(
                onSuccess = { encryptCipher ->
                    container.biometricAuthHelper.authenticateWithCrypto(
                        activity = activity,
                        title = "Seal A17 Biometric Key",
                        subtitle = "Complete PIN-only login setup",
                        negativeButtonText = "Skip Biometrics",
                        cipher = encryptCipher,
                        onSuccess = { authed ->
                            applyLegacyUpgrade(vmk, newPin, requestedMode, authed)
                        },
                        onError = {
                            applyLegacyUpgrade(vmk, newPin, AuthSecurityMode.STANDARD, null)
                        }
                    )
                },
                onFailure = { applyLegacyUpgrade(vmk, newPin, AuthSecurityMode.STANDARD, null) }
            )
        } else {
            applyLegacyUpgrade(vmk, newPin, AuthSecurityMode.STANDARD, null)
        }
    }

    private fun applyLegacyUpgrade(
        vmk: ByteArray,
        newPin: CharArray,
        mode: AuthSecurityMode,
        bioCipher: Cipher?
    ) {
        viewModelScope.launch {
            try {
                container.securityRepository.updatePinAndBiometricSlots(vmk, newPin, mode, bioCipher)
                session.openRealVaultAndUnlock(vmk, isInitialSetup = false)
                _uiState.update { it.copy(isBusy = false, gateErrorMessage = null) }
            } finally {
                SensitiveBuffer.wipe(newPin)
            }
        }
    }

    fun submitRecoveryCodeUnlock(recoveryCode: CharArray) {
        if (_uiState.value.lockoutRemainingSeconds > 0L || _uiState.value.isBusy) {
            SensitiveBuffer.wipe(recoveryCode)
            return
        }
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            try {
                when (val res = container.securityRepository.recoverVmkWithRecoveryCode(recoveryCode)) {
                    is RecoveryUnlockResult.UnlockedReal -> {
                        container.securityRepository.markBiometricInvalidated()
                        clearSecondFactorSecrets()
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                recoveryDialogVisible = false,
                                bioInvalidatedPrompt = false,
                                gateErrorMessage = null
                            )
                        }
                        session.openRealVaultAndUnlock(res.vaultMasterKey)
                    }
                    is RecoveryUnlockResult.Failed -> {
                        if (res.wiped) {
                            clearSecondFactorSecrets()
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    gateErrorMessage = "Vault self-destruct limit reached. Encrypted data erased."
                                )
                            }
                            session.refreshFromStorage()
                        } else {
                            if (res.lockoutSeconds > 0L) startLockoutTicker(res.lockoutSeconds)
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    gateErrorMessage = if (res.lockoutSeconds > 0L) {
                                        "Cooldown · ${res.lockoutSeconds}s"
                                    } else {
                                        "Invalid Recovery Code (attempt ${res.attemptsUsed})"
                                    }
                                )
                            }
                        }
                    }
                    is RecoveryUnlockResult.LockedOut -> {
                        startLockoutTicker(res.remainingSeconds)
                        _uiState.update {
                            it.copy(isBusy = false, gateErrorMessage = "Cooldown · ${res.remainingSeconds}s")
                        }
                    }
                }
            } finally {
                SensitiveBuffer.wipe(recoveryCode)
            }
        }
    }

    fun setRecoveryDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(recoveryDialogVisible = visible, gateErrorMessage = null) }
    }

    /**
     * A17 post-unlock biometric re-enrollment (used after hardware biometric invalidation or
     * when enabling Class 3 biometrics from Vault Seal Controls).
     */
    fun reenableBiometricFromUnlockedSession(
        activity: FragmentActivity,
        strictModeCurrentPin: CharArray? = null
    ) {
        val vmk = container.vaultRepository.activeVmkCopyOrNull()
        if (vmk == null) {
            SensitiveBuffer.wipe(strictModeCurrentPin)
            session.showBanner("Unlock vault before re-enrolling biometric.")
            return
        }
        val mode = session.state.value.authSecurityMode
        if (mode == AuthSecurityMode.MAXIMUM && (strictModeCurrentPin == null || strictModeCurrentPin.size != 6)) {
            SensitiveBuffer.wipe(vmk)
            SensitiveBuffer.wipe(strictModeCurrentPin)
            session.showBanner("Enter current 6-digit PIN to re-bind Strict biometrics.")
            return
        }
        container.keystoreManager.regenerateBiometricKey()
        container.biometricAuthHelper.tryPrepareEncryptCipher(container.keystoreManager).fold(
            onSuccess = { cipher ->
                container.biometricAuthHelper.authenticateWithCrypto(
                    activity = activity,
                    title = "Re-seal Class 3 Biometric",
                    subtitle = "Bind current device biometrics to BxB Slot B",
                    negativeButtonText = "Cancel",
                    cipher = cipher,
                    onSuccess = { authedCipher ->
                        viewModelScope.launch {
                            try {
                                val latestMeta = container.securityRepository.loadMetadata()
                                if (latestMeta.authSecurityMode == AuthSecurityMode.MAXIMUM && strictModeCurrentPin != null) {
                                    container.securityRepository.updatePinAndBiometricSlots(
                                        vmk = vmk,
                                        newOrCurrentPin = strictModeCurrentPin,
                                        securityMode = AuthSecurityMode.MAXIMUM,
                                        biometricEncryptCipher = authedCipher
                                    )
                                } else {
                                    container.securityRepository.reenableFastBiometricSlot(vmk, authedCipher)
                                }
                                val updated = container.securityRepository.loadMetadata()
                                session.applyMetadata(updated)
                                _uiState.update { it.copy(bioInvalidatedPrompt = false, gateErrorMessage = null) }
                                session.showBanner("Biometric Slot B re-sealed.")
                            } finally {
                                SensitiveBuffer.wipe(vmk)
                                SensitiveBuffer.wipe(strictModeCurrentPin)
                            }
                        }
                    },
                    onError = { msg ->
                        SensitiveBuffer.wipe(vmk)
                        SensitiveBuffer.wipe(strictModeCurrentPin)
                        if (msg != "Cancelled") session.showBanner(msg)
                    }
                )
            },
            onFailure = { err ->
                SensitiveBuffer.wipe(vmk)
                SensitiveBuffer.wipe(strictModeCurrentPin)
                session.showBanner(err.message ?: "Biometric hardware unavailable.")
            }
        )
    }

    private suspend fun signalSuccessAndEnterVault(vmk: ByteArray) {
        _uiState.update {
            it.copy(
                isBusy = false,
                pinInput = "",
                pinSuccess = true,
                awaitingBiometricSecondFactor = false,
                awaitingPinAfterBiometric = false,
                bioInvalidatedPrompt = false,
                gateErrorMessage = null
            )
        }
        delay(120L)
        _uiState.update { it.copy(pinSuccess = false) }
        session.openRealVaultAndUnlock(vmk)
    }

    private fun startLockoutTicker(initialSeconds: Long) {
        lockoutTimerJob?.cancel()
        _uiState.update {
            it.copy(
                lockoutRemainingSeconds = initialSeconds,
                lockoutTotalSeconds = maxOf(it.lockoutTotalSeconds, initialSeconds)
            )
        }
        lockoutTimerJob = viewModelScope.launch {
            var remaining = initialSeconds
            while (isActive && remaining > 0L) {
                _uiState.update { it.copy(lockoutRemainingSeconds = remaining) }
                delay(1000L)
                remaining = container.securityRepository.currentLockoutRemainingSeconds()
            }
            _uiState.update { it.copy(lockoutRemainingSeconds = 0L, lockoutTotalSeconds = 0L) }
        }
    }

    private fun clearSecondFactorSecrets() {
        SensitiveBuffer.wipe(pendingBioFactorSecret)
        pendingBioFactorSecret = null
        SensitiveBuffer.wipe(pendingStrictPinChars)
        pendingStrictPinChars = null
    }

    override fun onCleared() {
        super.onCleared()
        clearSecondFactorSecrets()
        SensitiveBuffer.wipe(pendingSetupVmk)
        pendingSetupVmk = null
    }
}
