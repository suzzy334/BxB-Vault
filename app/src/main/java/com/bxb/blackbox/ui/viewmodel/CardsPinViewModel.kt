package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.core.crypto.CardsPinUnlockOutcome
import com.bxb.core.crypto.SensitiveBuffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class CardsPinGateMode {
    VERIFY,
    CREATE_FIRST,
    CONFIRM_NEW
}

data class CardsPinUiState(
    val mode: CardsPinGateMode = CardsPinGateMode.VERIFY,
    val pinInput: String = "",
    val firstPinTemp: String = "",
    val errorTrigger: Int = 0,
    val errorMessage: String? = null,
    val lockoutRemainingSeconds: Long = 0L,
    val isBusy: Boolean = false
)

/**
 * Dedicated controller for the 4-digit Cards-Only PIN Gate (Prompt A + K_cards cryptographic unlock).
 */
class CardsPinViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val _uiState = MutableStateFlow(CardsPinUiState())
    val uiState: StateFlow<CardsPinUiState> = _uiState.asStateFlow()

    private var lockoutJob: Job? = null
    private var pendingSuccessCallback: (() -> Unit)? = null

    fun prepareGate(onUnlocked: () -> Unit) {
        pendingSuccessCallback = onUnlocked
        viewModelScope.launch {
            val hasPin = container.coreSdk.cardsPinManager.hasPin()
            val remSec = container.coreSdk.cardsPinManager.currentLockoutRemainingSeconds()
            _uiState.value = CardsPinUiState(
                mode = if (hasPin) CardsPinGateMode.VERIFY else CardsPinGateMode.CREATE_FIRST,
                lockoutRemainingSeconds = remSec,
                errorMessage = if (remSec > 0L) "Cooldown active (${remSec}s)" else null
            )
            if (remSec > 0L) startLockoutTicker(remSec)
        }
    }

    fun appendDigit(digit: Char) {
        val st = _uiState.value
        if (st.isBusy || st.lockoutRemainingSeconds > 0L) return
        val next = st.pinInput + digit
        if (next.length > 4) return
        _uiState.update { it.copy(pinInput = next, errorMessage = null) }
        if (next.length == 4) {
            handleFourDigits(next)
        }
    }

    fun backspace() {
        val st = _uiState.value
        if (st.isBusy || st.pinInput.isEmpty()) return
        _uiState.update { it.copy(pinInput = it.pinInput.dropLast(1), errorMessage = null) }
    }

    fun clear() {
        _uiState.update { it.copy(pinInput = "", errorMessage = null) }
    }

    private fun handleFourDigits(pinStr: String) {
        val st = _uiState.value
        when (st.mode) {
            CardsPinGateMode.CREATE_FIRST -> {
                _uiState.update {
                    it.copy(
                        mode = CardsPinGateMode.CONFIRM_NEW,
                        firstPinTemp = pinStr,
                        pinInput = "",
                        errorMessage = null
                    )
                }
            }

            CardsPinGateMode.CONFIRM_NEW -> {
                if (pinStr != st.firstPinTemp) {
                    _uiState.update {
                        it.copy(
                            mode = CardsPinGateMode.CREATE_FIRST,
                            firstPinTemp = "",
                            pinInput = "",
                            errorTrigger = it.errorTrigger + 1,
                            errorMessage = "PINs did not match"
                        )
                    }
                    return
                }
                val vmk = container.vaultRepository.activeVmkCopyOrNull()
                if (vmk == null) {
                    _uiState.update { it.copy(pinInput = "", errorMessage = "Vault locked") }
                    return
                }
                val chars = pinStr.toCharArray()
                _uiState.update { it.copy(isBusy = true, firstPinTemp = "") }
                viewModelScope.launch {
                    try {
                        val cardsKey = container.coreSdk.cardsPinManager.setupPin(chars, vmk)
                        container.vaultRepository.unlockCardsSection(cardsKey)
                        SensitiveBuffer.wipe(cardsKey)
                        val meta = container.securityRepository.loadMetadata()
                        container.sessionCoordinator.applyMetadata(meta)
                        _uiState.update { it.copy(isBusy = false, pinInput = "") }
                        pendingSuccessCallback?.invoke()
                    } finally {
                        SensitiveBuffer.wipe(chars)
                        SensitiveBuffer.wipe(vmk)
                    }
                }
            }

            CardsPinGateMode.VERIFY -> {
                val vmk = container.vaultRepository.activeVmkCopyOrNull()
                if (vmk == null) {
                    _uiState.update { it.copy(pinInput = "", errorMessage = "Vault locked") }
                    return
                }
                val chars = pinStr.toCharArray()
                _uiState.update { it.copy(isBusy = true) }
                viewModelScope.launch {
                    try {
                        when (val outcome = container.coreSdk.cardsPinManager.verifyPin(chars, vmk)) {
                            is CardsPinUnlockOutcome.Unlocked -> {
                                container.vaultRepository.unlockCardsSection(outcome.cardsSectionKey)
                                SensitiveBuffer.wipe(outcome.cardsSectionKey)
                                _uiState.update { it.copy(isBusy = false, pinInput = "", errorMessage = null) }
                                pendingSuccessCallback?.invoke()
                            }
                            is CardsPinUnlockOutcome.InvalidPin -> {
                                if (outcome.lockoutSeconds > 0L) startLockoutTicker(outcome.lockoutSeconds)
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        pinInput = "",
                                        errorTrigger = it.errorTrigger + 1,
                                        errorMessage = if (outcome.lockoutSeconds > 0L) {
                                            "Wait ${outcome.lockoutSeconds}s"
                                        } else {
                                            "Incorrect PIN"
                                        }
                                    )
                                }
                            }
                            is CardsPinUnlockOutcome.LockedOut -> {
                                startLockoutTicker(outcome.remainingSeconds)
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        pinInput = "",
                                        errorTrigger = it.errorTrigger + 1,
                                        errorMessage = "Locked ${outcome.remainingSeconds}s"
                                    )
                                }
                            }
                            CardsPinUnlockOutcome.NotConfigured -> {
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        mode = CardsPinGateMode.CREATE_FIRST,
                                        pinInput = ""
                                    )
                                }
                            }
                        }
                    } finally {
                        SensitiveBuffer.wipe(chars)
                        SensitiveBuffer.wipe(vmk)
                    }
                }
            }
        }
    }

    private fun startLockoutTicker(seconds: Long) {
        lockoutJob?.cancel()
        lockoutJob = viewModelScope.launch {
            var rem = seconds
            while (isActive && rem > 0L) {
                _uiState.update { it.copy(lockoutRemainingSeconds = rem) }
                delay(1000L)
                rem--
            }
            _uiState.update { it.copy(lockoutRemainingSeconds = 0L, errorMessage = null) }
        }
    }
}
