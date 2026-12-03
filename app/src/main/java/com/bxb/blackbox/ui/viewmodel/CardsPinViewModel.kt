package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.core.crypto.CardsPinManager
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
    LEGACY_UPGRADE_OLD_4,
    CREATE_FIRST,
    CONFIRM_NEW
}

data class CardsPinUiState(
    val mode: CardsPinGateMode = CardsPinGateMode.VERIFY,
    val pinInput: String = "",
    val firstPinTemp: String = "",
    val legacyOldPinTemp: String = "",
    val errorTrigger: Int = 0,
    val pinSuccess: Boolean = false,
    val errorMessage: String? = null,
    val lockoutRemainingSeconds: Long = 0L,
    val isBusy: Boolean = false
) {
    val requiredPinLength: Int
        get() = if (mode == CardsPinGateMode.LEGACY_UPGRADE_OLD_4) 4 else CardsPinManager.CARDS_PIN_LENGTH
}

/**
 * Dedicated controller for the 6-digit Cards-Only Section PIN Gate (A10 + A17).
 * Enforces 6 digits distinct from the vault login PIN and binds `K_cards` to `S_hw`.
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
            val needsUpgrade = container.coreSdk.cardsPinManager.needsLegacyUpgrade()
            val remSec = container.coreSdk.cardsPinManager.currentLockoutRemainingSeconds()
            _uiState.value = CardsPinUiState(
                mode = when {
                    !hasPin -> CardsPinGateMode.CREATE_FIRST
                    needsUpgrade -> CardsPinGateMode.LEGACY_UPGRADE_OLD_4
                    else -> CardsPinGateMode.VERIFY
                },
                lockoutRemainingSeconds = remSec,
                errorMessage = if (remSec > 0L) "Cooldown · ${remSec}s" else null
            )
            if (remSec > 0L) startLockoutTicker(remSec)
        }
    }

    fun appendDigit(digit: Char) {
        val st = _uiState.value
        if (st.isBusy || st.lockoutRemainingSeconds > 0L || st.pinSuccess) return
        val maxLen = st.requiredPinLength
        val next = st.pinInput + digit
        if (next.length > maxLen) return
        _uiState.update { it.copy(pinInput = next, errorMessage = null) }
        if (next.length == maxLen) {
            handleCompletedPin(next)
        }
    }

    fun backspace() {
        val st = _uiState.value
        if (st.isBusy || st.pinInput.isEmpty() || st.pinSuccess) return
        _uiState.update { it.copy(pinInput = it.pinInput.dropLast(1), errorMessage = null) }
    }

    fun clear() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(pinInput = "", errorMessage = null) }
    }

    private fun handleCompletedPin(pinStr: String) {
        val st = _uiState.value
        when (st.mode) {
            CardsPinGateMode.LEGACY_UPGRADE_OLD_4 -> {
                _uiState.update {
                    it.copy(
                        mode = CardsPinGateMode.CREATE_FIRST,
                        legacyOldPinTemp = pinStr,
                        pinInput = "",
                        errorMessage = null
                    )
                }
            }

            CardsPinGateMode.CREATE_FIRST -> {
                val chars = pinStr.toCharArray()
                _uiState.update { it.copy(isBusy = true, errorMessage = null) }
                viewModelScope.launch {
                    try {
                        val sameAsLogin = container.securityRepository.verifyLoginPinMatches(chars)
                        if (sameAsLogin) {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    pinInput = "",
                                    errorTrigger = it.errorTrigger + 1,
                                    errorMessage = "Cards PIN must differ from Login PIN"
                                )
                            }
                            return@launch
                        }
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                mode = CardsPinGateMode.CONFIRM_NEW,
                                firstPinTemp = pinStr,
                                pinInput = "",
                                errorMessage = null
                            )
                        }
                    } finally {
                        SensitiveBuffer.wipe(chars)
                    }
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
                val newChars = pinStr.toCharArray()
                val old4 = st.legacyOldPinTemp
                _uiState.update { it.copy(isBusy = true, firstPinTemp = "") }
                viewModelScope.launch {
                    try {
                        if (old4.isNotEmpty()) {
                            val oldChars = old4.toCharArray()
                            val res = try {
                                container.coreSdk.cardsPinManager.upgradeLegacy4DigitPin(oldChars, newChars, vmk)
                            } finally {
                                SensitiveBuffer.wipe(oldChars)
                            }
                            when (res) {
                                is CardsPinUnlockOutcome.Unlocked -> completeCardsUnlock(res.cardsSectionKey)
                                is CardsPinUnlockOutcome.InvalidPin -> {
                                    _uiState.update {
                                        it.copy(
                                            isBusy = false,
                                            mode = CardsPinGateMode.LEGACY_UPGRADE_OLD_4,
                                            legacyOldPinTemp = "",
                                            pinInput = "",
                                            errorTrigger = it.errorTrigger + 1,
                                            errorMessage = "Incorrect current 4-digit Cards PIN"
                                        )
                                    }
                                }
                                else -> {
                                    _uiState.update {
                                        it.copy(
                                            isBusy = false,
                                            pinInput = "",
                                            errorMessage = "Could not upgrade Cards PIN"
                                        )
                                    }
                                }
                            }
                        } else {
                            val cardsKey = container.coreSdk.cardsPinManager.setupPin(newChars, vmk)
                            completeCardsUnlock(cardsKey)
                        }
                    } catch (e: IllegalArgumentException) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                mode = CardsPinGateMode.CREATE_FIRST,
                                pinInput = "",
                                errorTrigger = it.errorTrigger + 1,
                                errorMessage = e.message ?: "Invalid Cards PIN"
                            )
                        }
                    } finally {
                        SensitiveBuffer.wipe(newChars)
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
                                completeCardsUnlock(outcome.cardsSectionKey)
                            }
                            is CardsPinUnlockOutcome.InvalidPin -> {
                                if (outcome.lockoutSeconds > 0L) startLockoutTicker(outcome.lockoutSeconds)
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        pinInput = "",
                                        errorTrigger = it.errorTrigger + 1,
                                        errorMessage = if (outcome.lockoutSeconds > 0L) {
                                            "Cooldown · ${outcome.lockoutSeconds}s"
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
                                        errorMessage = "Locked · ${outcome.remainingSeconds}s"
                                    )
                                }
                            }
                            CardsPinUnlockOutcome.LegacyPinUpgradeRequired -> {
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        mode = CardsPinGateMode.LEGACY_UPGRADE_OLD_4,
                                        pinInput = ""
                                    )
                                }
                            }
                            CardsPinUnlockOutcome.HardwareSecretUnavailable -> {
                                _uiState.update {
                                    it.copy(
                                        isBusy = false,
                                        pinInput = "",
                                        errorTrigger = it.errorTrigger + 1,
                                        errorMessage = "Hardware keystore secret unavailable"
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

    private suspend fun completeCardsUnlock(cardsKey: ByteArray) {
        container.vaultRepository.unlockCardsSection(cardsKey)
        SensitiveBuffer.wipe(cardsKey)
        val meta = container.securityRepository.loadMetadata()
        container.sessionCoordinator.applyMetadata(meta)
        _uiState.update { it.copy(isBusy = false, legacyOldPinTemp = "", pinInput = "", pinSuccess = true, errorMessage = null) }
        delay(120L)
        _uiState.update { it.copy(pinSuccess = false) }
        pendingSuccessCallback?.invoke()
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
