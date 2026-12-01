package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.core.cards.PassphraseGenerator
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.BiometricHardwareStatus
import com.bxb.core.crypto.Gate1VerifyResult
import com.bxb.core.crypto.Gate2UnlockResult
import com.bxb.core.crypto.SensitiveBuffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AuthUiState(
    val isBusy: Boolean = false,
    val gate1PinInput: String = "",
    val pinErrorTrigger: Int = 0,
    val gateErrorMessage: String? = null,
    val lockoutRemainingSeconds: Long = 0L,
    val awaitingPasswordAfterBiometric: Boolean = false,
    val bioInvalidatedRecoveryPrompt: Boolean = false,
    val recoveryDialogVisible: Boolean = false,
    val onboardingGeneratedRecoveryCode: String? = null,
    val pendingOnboardingRecoveryAck: Boolean = false
)

class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val session get() = container.sessionCoordinator

    private val _uiState = MutableStateFlow(
        AuthUiState(
            onboardingGeneratedRecoveryCode = container.securityRepository.generateRecoveryCode()
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var pendingHwFactorSecret: ByteArray? = null
    private var pendingSetupVmk: ByteArray? = null
    private var lockoutTimerJob: Job? = null

    init {
        viewModelScope.launch {
            val rem = container.securityRepository.currentLockoutRemainingSeconds()
            if (rem > 0L) startLockoutTicker(rem)
        }
    }

    fun appendGate1Digit(digit: Char) {
        if (_uiState.value.lockoutRemainingSeconds > 0L || _uiState.value.isBusy) return
        val next = _uiState.value.gate1PinInput + digit
        if (next.length <= 6) {
            _uiState.update { it.copy(gate1PinInput = next, gateErrorMessage = null) }
            if (next.length == 6) {
                verifyGate1Pin(next)
            }
        }
    }

    fun backspaceGate1() {
        if (_uiState.value.isBusy) return
        val cur = _uiState.value.gate1PinInput
        if (cur.isNotEmpty()) {
            _uiState.update { it.copy(gate1PinInput = cur.dropLast(1), gateErrorMessage = null) }
        }
    }

    fun clearGate1() {
        _uiState.update { it.copy(gate1PinInput = "", gateErrorMessage = null) }
    }

    private fun verifyGate1Pin(pinStr: String) {
        val chars = pinStr.toCharArray()
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            try {
                when (val res = container.securityRepository.verifyGate1Pin(chars)) {
                    is Gate1VerifyResult.Success -> {
                        _uiState.update { it.copy(isBusy = false, gate1PinInput = "") }
                        clearPendingHwFactor()
                        session.moveToGate2()
                    }
                    is Gate1VerifyResult.Failed -> {
                        if (res.wiped) {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    gate1PinInput = "",
                                    pinErrorTrigger = it.pinErrorTrigger + 1,
                                    gateErrorMessage = "Vault self-destruct threshold reached. Local store wiped."
                                )
                            }
                            session.refreshFromStorage()
                        } else {
                            if (res.lockoutSeconds > 0L) startLockoutTicker(res.lockoutSeconds)
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    gate1PinInput = "",
                                    pinErrorTrigger = it.pinErrorTrigger + 1,
                                    gateErrorMessage = if (res.lockoutSeconds > 0L) {
                                        "Incorrect PIN. Cooldown active (${res.lockoutSeconds}s)."
                                    } else {
                                        "Incorrect opening PIN (attempt ${res.attemptsUsed})."
                                    }
                                )
                            }
                        }
                    }
                    is Gate1VerifyResult.LockedOut -> {
                        startLockoutTicker(res.remainingSeconds)
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                gate1PinInput = "",
                                pinErrorTrigger = it.pinErrorTrigger + 1,
                                gateErrorMessage = "Locked out for ${res.remainingSeconds}s."
                            )
                        }
                    }
                }
            } finally {
                SensitiveBuffer.wipe(chars)
            }
        }
    }

    fun generateOnboardingPassphrase(): String = PassphraseGenerator.generate(wordCount = 5)

    fun regenerateOnboardingRecoveryCode() {
        _uiState.update {
            it.copy(onboardingGeneratedRecoveryCode = container.securityRepository.generateRecoveryCode())
        }
    }

    fun completeOnboardingSetup(
        activity: FragmentActivity,
        pin: CharArray,
        vaultPassword: CharArray,
        requestedMode: AuthSecurityMode,
        enableBiometrics: Boolean
    ) {
        val bioReady = container.biometricAuthHelper.checkStrongBiometricStatus() == BiometricHardwareStatus.Ready
        if (enableBiometrics && bioReady) {
            val cipherResult = container.biometricAuthHelper.tryPrepareEncryptCipher(container.keystoreManager)
            cipherResult.fold(
                onSuccess = { encryptCipher ->
                    container.biometricAuthHelper.authenticateWithCrypto(
                        activity = activity,
                        title = "Seal Hardware Biometric Key",
                        subtitle = if (requestedMode == AuthSecurityMode.MAXIMUM) {
                            "Required for Dual-Factor Maximum Security Mode"
                        } else {
                            "Enable Class 3 fingerprint unlock for BxB"
                        },
                        negativeButtonText = "Skip Biometrics",
                        cipher = encryptCipher,
                        onSuccess = { authedCipher ->
                            finalizeOnboarding(pin, vaultPassword, requestedMode, authedCipher)
                        },
                        onError = { msg ->
                            if (msg == "Cancelled" && requestedMode == AuthSecurityMode.STANDARD) {
                                finalizeOnboarding(pin, vaultPassword, AuthSecurityMode.STANDARD, null)
                            } else {
                                SensitiveBuffer.wipe(pin)
                                SensitiveBuffer.wipe(vaultPassword)
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        gateErrorMessage = if (msg == "Cancelled") "Biometric enrolment skipped." else msg
                                    )
                                }
                            }
                        }
                    )
                },
                onFailure = {
                    finalizeOnboarding(pin, vaultPassword, AuthSecurityMode.STANDARD, null)
                }
            )
        } else {
            finalizeOnboarding(pin, vaultPassword, AuthSecurityMode.STANDARD, null)
        }
    }

    private fun finalizeOnboarding(
        pin: CharArray,
        vaultPassword: CharArray,
        mode: AuthSecurityMode,
        biometricCipher: javax.crypto.Cipher?
    ) {
        val recCode = _uiState.value.onboardingGeneratedRecoveryCode?.toCharArray()
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            try {
                val vmk = container.securityRepository.setupVault(
                    gate1Pin = pin,
                    gate2Password = vaultPassword,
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
                        pendingOnboardingRecoveryAck = true
                    )
                }
            } finally {
                SensitiveBuffer.wipe(pin)
                SensitiveBuffer.wipe(vaultPassword)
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

    fun triggerGate2Biometric(activity: FragmentActivity) {
        if (_uiState.value.lockoutRemainingSeconds > 0L || _uiState.value.isBusy) return
        viewModelScope.launch {
            val meta = container.securityRepository.loadMetadata()
            val ivB64 = meta.biometricSlotIvB64
            if (!meta.biometricEnabled || ivB64.isNullOrBlank()) {
                _uiState.update { it.copy(gateErrorMessage = "Biometric key not enrolled on this vault.") }
                return@launch
            }
            val iv = java.util.Base64.getDecoder().decode(ivB64)
            val cipherRes = container.biometricAuthHelper.tryPrepareDecryptCipher(container.keystoreManager, iv)
            cipherRes.fold(
                onSuccess = { decryptCipher ->
                    container.biometricAuthHelper.authenticateWithCrypto(
                        activity = activity,
                        title = "Unseal BxB Vault",
                        subtitle = if (meta.authSecurityMode == AuthSecurityMode.MAXIMUM) {
                            "Step 1 of 2 · Verify Class 3 biometric"
                        } else {
                            "Verify hardware biometric"
                        },
                        negativeButtonText = "Use Password",
                        cipher = decryptCipher,
                        onSuccess = { unlockedCipher ->
                            viewModelScope.launch {
                                when (val res = container.securityRepository.unwrapBiometricFactor(unlockedCipher)) {
                                    is Gate2UnlockResult.UnlockedReal -> {
                                        clearPendingHwFactor()
                                        session.openRealVaultAndUnlock(res.vaultMasterKey)
                                    }
                                    is Gate2UnlockResult.NeedPasswordSecondFactor -> {
                                        clearPendingHwFactor()
                                        pendingHwFactorSecret = res.hwFactorSecret
                                        _uiState.update {
                                            it.copy(
                                                awaitingPasswordAfterBiometric = true,
                                                gateErrorMessage = null
                                            )
                                        }
                                    }
                                    is Gate2UnlockResult.BiometricInvalidated -> {
                                        _uiState.update {
                                            it.copy(
                                                bioInvalidatedRecoveryPrompt = true,
                                                gateErrorMessage = "Device biometrics changed — keystore key permanently invalidated. Use your Recovery Code to re-seal biometrics."
                                            )
                                        }
                                    }
                                    is Gate2UnlockResult.LockedOut -> {
                                        startLockoutTicker(res.remainingSeconds)
                                    }
                                    else -> Unit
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
                    _uiState.update {
                        it.copy(
                            bioInvalidatedRecoveryPrompt = true,
                            gateErrorMessage = "Hardware biometric key was invalidated (fingerprint list modified). Use your Recovery Code below."
                        )
                    }
                }
            )
        }
    }

    fun submitGate2Password(password: CharArray) {
        if (_uiState.value.lockoutRemainingSeconds > 0L || _uiState.value.isBusy) {
            SensitiveBuffer.wipe(password)
            return
        }
        _uiState.update { it.copy(isBusy = true, gateErrorMessage = null) }
        viewModelScope.launch {
            try {
                val res = container.securityRepository.unlockGate2WithPassword(
                    password = password,
                    hwFactorSecret = pendingHwFactorSecret
                )
                handleGate2UnlockResult(res, gateStageLabel = "GATE2_PASSWORD")
            } finally {
                SensitiveBuffer.wipe(password)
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
                val res = container.securityRepository.recoverVmkWithRecoveryCode(recoveryCode)
                if (res is Gate2UnlockResult.UnlockedReal) {
                    container.securityRepository.invalidateBiometricSlot()
                    _uiState.update { it.copy(recoveryDialogVisible = false, bioInvalidatedRecoveryPrompt = false) }
                }
                handleGate2UnlockResult(res, gateStageLabel = "GATE2_RECOVERY")
            } finally {
                SensitiveBuffer.wipe(recoveryCode)
            }
        }
    }

    fun setRecoveryDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(recoveryDialogVisible = visible, gateErrorMessage = null) }
    }

    private suspend fun handleGate2UnlockResult(res: Gate2UnlockResult, gateStageLabel: String) {
        when (res) {
            is Gate2UnlockResult.UnlockedReal -> {
                clearPendingHwFactor()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        awaitingPasswordAfterBiometric = false,
                        gateErrorMessage = null
                    )
                }
                session.openRealVaultAndUnlock(res.vaultMasterKey)
            }
            is Gate2UnlockResult.UnlockedGhost -> {
                clearPendingHwFactor()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        awaitingPasswordAfterBiometric = false,
                        gateErrorMessage = null
                    )
                }
                session.openGhostVaultAndUnlock(res.ghostVaultKey)
            }
            is Gate2UnlockResult.NeedBiometricFirstFactor -> {
                _uiState.update { it.copy(isBusy = false, gateErrorMessage = res.reason) }
            }
            is Gate2UnlockResult.Failed -> {
                if (res.wiped) {
                    clearPendingHwFactor()
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            awaitingPasswordAfterBiometric = false,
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
                                "Incorrect credential. Lockout: ${res.lockoutSeconds}s."
                            } else {
                                "Incorrect vault credential (attempt ${res.attemptsUsed})."
                            }
                        )
                    }
                }
            }
            is Gate2UnlockResult.LockedOut -> {
                startLockoutTicker(res.remainingSeconds)
                _uiState.update {
                    it.copy(isBusy = false, gateErrorMessage = "Locked out (${res.remainingSeconds}s).")
                }
            }
            is Gate2UnlockResult.NeedPasswordSecondFactor -> {
                clearPendingHwFactor()
                pendingHwFactorSecret = res.hwFactorSecret
                _uiState.update { it.copy(isBusy = false, awaitingPasswordAfterBiometric = true) }
            }
            is Gate2UnlockResult.BiometricInvalidated -> {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        bioInvalidatedRecoveryPrompt = true,
                        gateErrorMessage = "Biometric key invalidated ($gateStageLabel)."
                    )
                }
            }
        }
    }

    private fun startLockoutTicker(initialSeconds: Long) {
        lockoutTimerJob?.cancel()
        lockoutTimerJob = viewModelScope.launch {
            var remaining = initialSeconds
            while (isActive && remaining > 0L) {
                _uiState.update { it.copy(lockoutRemainingSeconds = remaining) }
                delay(1000L)
                remaining = container.securityRepository.currentLockoutRemainingSeconds()
            }
            _uiState.update { it.copy(lockoutRemainingSeconds = 0L) }
        }
    }

    private fun clearPendingHwFactor() {
        SensitiveBuffer.wipe(pendingHwFactorSecret)
        pendingHwFactorSecret = null
    }

    override fun onCleared() {
        super.onCleared()
        clearPendingHwFactor()
        SensitiveBuffer.wipe(pendingSetupVmk)
        pendingSetupVmk = null
    }
}
