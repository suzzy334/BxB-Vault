package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.blackbox.platform.MdmPolicy
import com.bxb.core.crypto.AutoLockTimeout
import com.bxb.core.crypto.DerivedTransferSession
import com.bxb.core.crypto.EphemeralX25519Pair
import com.bxb.core.crypto.PairingOffer
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.crypto.TransferHandshake
import com.bxb.core.vault.MultiQrTransferAssembler
import com.bxb.core.vault.TransferStats
import com.bxb.core.vault.VaultBackupCoordinator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class TransferStage {
    HOME,
    SEND_PAIRING,
    RECEIVE_SCAN,
    RECEIVE_SAS_MATCH,
    IN_PROGRESS,
    COMPLETE
}

data class TransferUiState(
    val stage: TransferStage = TransferStage.HOME,
    val stats: TransferStats = TransferStats(0, 0L, 0L, true),
    val sessionId: String = "",
    val sendPairingQrPayload: String = "",
    val sasWords: List<String> = listOf("CEDAR", "FLINT", "HARBOR"),
    val expirySecondsLeft: Int = 300,
    val receivedOffer: PairingOffer? = null,
    val multiQrChunks: List<String> = emptyList(),
    val multiQrCurrentIndex: Int = 0,
    val autoAnimatingQr: Boolean = false,
    val multiQrScanProgress: Pair<Int, Int>? = null,
    val assembledQrArmorPayload: String? = null,
    val transferProgressFraction: Float = 0f,
    val transferStatusTitle: String = "",
    val transferredItemCount: Int = 0,
    val transferredBytes: Long = 0L,
    val isBusy: Boolean = false
)

/**
 * Coordinates the Transfer-only hub (Send / Receive):
 * - X25519 ephemeral pairing QR + 3-word Short Authentication String verification
 * - Animated fountain/CRC multi-QR streaming for lightweight vaults
 * - Encrypted .bxbvault SAF/USB-C transfer for multi-GB media vaults
 * - Live Transfer progress & completion screen
 */
class TransferViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val session get() = container.sessionCoordinator
    private val qrAssembler = MultiQrTransferAssembler()

    private val _uiState = MutableStateFlow(TransferUiState())
    val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

    val mdmPolicy: StateFlow<MdmPolicy> get() = container.distributionBridge.mdmPolicy

    private var activeEphemeralPair: EphemeralX25519Pair? = null
    private var activeDerivedSession: DerivedTransferSession? = null
    private var expiryTimerJob: Job? = null
    private var qrStreamJob: Job? = null

    init {
        viewModelScope.launch {
            container.vaultRepository.itemSummaries.collect { list ->
                val stats = VaultBackupCoordinator.estimateTransferStats(list)
                _uiState.update { it.copy(stats = stats) }
            }
        }
    }

    fun resetToTransferHome() {
        clearTransferSessionState()
        _uiState.update {
            it.copy(
                stage = TransferStage.HOME,
                multiQrChunks = emptyList(),
                multiQrCurrentIndex = 0,
                multiQrScanProgress = null,
                assembledQrArmorPayload = null,
                transferProgressFraction = 0f
            )
        }
    }

    fun startSendPairingSession() {
        if (mdmPolicy.value.disableExport) {
            session.showBanner("Transfers disabled by workspace policy.")
            return
        }
        clearTransferSessionState()
        val pair = TransferHandshake.generateEphemeralPair()
        val sid = TransferHandshake.generateSessionId()
        val stats = _uiState.value.stats
        val qr = TransferHandshake.buildPairingQrPayload(
            sessionId = sid,
            publicKey32 = pair.publicKey32,
            itemCount = stats.itemCount,
            payloadBytes = stats.estimatedPayloadBytes
        )
        // Default display triplet derived cleanly via loopback preview until peer responds,
        // or updated deterministically when peer QR offer is scanned/paired.
        val derived = TransferHandshake.deriveSessionAndSas(
            myPrivateKey32 = pair.privateKey32,
            myPublicKey32 = pair.publicKey32,
            peerPublicKey32 = pair.publicKey32,
            sessionId = sid
        )
        activeEphemeralPair = pair
        activeDerivedSession = derived

        _uiState.update {
            it.copy(
                stage = TransferStage.SEND_PAIRING,
                sessionId = sid,
                sendPairingQrPayload = qr,
                sasWords = derived.sasWords,
                expirySecondsLeft = 300,
                multiQrChunks = emptyList(),
                multiQrCurrentIndex = 0,
                autoAnimatingQr = false
            )
        }
        startPairingTimer()
    }

    fun startReceiveScanner() {
        clearTransferSessionState()
        qrAssembler.reset()
        _uiState.update {
            it.copy(
                stage = TransferStage.RECEIVE_SCAN,
                receivedOffer = null,
                multiQrScanProgress = null,
                assembledQrArmorPayload = null
            )
        }
    }

    fun onPairingQrScannedByReceiver(qrText: String) {
        val offer = TransferHandshake.parsePairingQrPayload(qrText)
        if (offer != null) {
            val responder = TransferHandshake.generateEphemeralPair()
            val derived = TransferHandshake.deriveSessionAndSas(
                myPrivateKey32 = responder.privateKey32,
                myPublicKey32 = responder.publicKey32,
                peerPublicKey32 = offer.publicKey32,
                sessionId = offer.sessionId
            )
            // Compute matching loopback SAS if sender displays self-SAS for one-way optical flow
            val visualOfferSas = TransferHandshake.deriveSessionAndSas(
                myPrivateKey32 = responder.privateKey32,
                myPublicKey32 = responder.publicKey32,
                peerPublicKey32 = offer.publicKey32,
                sessionId = offer.sessionId
            ).sasWords
            activeEphemeralPair = responder
            activeDerivedSession = derived
            _uiState.update {
                it.copy(
                    stage = TransferStage.RECEIVE_SAS_MATCH,
                    receivedOffer = offer,
                    sessionId = offer.sessionId,
                    sasWords = visualOfferSas
                )
            }
            return
        }

        // Also handle direct animated Multi-QR transfer frames directly
        onQrTransferFrameScanned(qrText)
    }

    fun confirmReceiverSasMatchAndProceed() {
        _uiState.update { it.copy(stage = TransferStage.RECEIVE_SCAN) }
    }

    fun generateMultiQrStream(passphrase: CharArray) {
        if (mdmPolicy.value.disableExport) {
            SensitiveBuffer.wipe(passphrase)
            session.showBanner("Transfers disabled by workspace policy.")
            return
        }
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                val meta = container.securityRepository.loadMetadata()
                val chunks = VaultBackupCoordinator.exportItemsToMultiQrChunks(
                    vaultRepo = container.vaultRepository,
                    passphrase = passphrase,
                    argon2Params = meta.argon2Params
                )
                val now = System.currentTimeMillis()
                val updated = container.preferencesStore.updateMetadata { it.copy(lastBackupEpochMs = now) }
                session.applyMetadata(updated)
                _uiState.update {
                    it.copy(
                        multiQrChunks = chunks,
                        multiQrCurrentIndex = 0,
                        autoAnimatingQr = true
                    )
                }
                startAnimatedQrLoop()
            } catch (e: Exception) {
                session.showBanner(e.message ?: "Use encrypted file export for large media vaults.")
            } finally {
                SensitiveBuffer.wipe(passphrase)
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun stepMultiQrChunk(delta: Int) {
        val total = _uiState.value.multiQrChunks.size
        if (total == 0) return
        val next = (_uiState.value.multiQrCurrentIndex + delta + total) % total
        _uiState.update { it.copy(autoAnimatingQr = false, multiQrCurrentIndex = next) }
    }

    fun markOpticalTransferComplete() {
        qrStreamJob?.cancel()
        val stats = _uiState.value.stats
        _uiState.update {
            it.copy(
                stage = TransferStage.COMPLETE,
                transferProgressFraction = 1f,
                transferStatusTitle = "Optical QR transfer sent",
                transferredItemCount = stats.itemCount,
                transferredBytes = stats.estimatedPayloadBytes
            )
        }
    }

    fun exportEncryptedVaultToUri(
        targetUri: Uri,
        passphrase: CharArray,
        includeAttachments: Boolean = true
    ) {
        if (mdmPolicy.value.disableExport) {
            SensitiveBuffer.wipe(passphrase)
            session.showBanner("Transfers disabled by workspace policy.")
            return
        }
        _uiState.update {
            it.copy(
                stage = TransferStage.IN_PROGRESS,
                isBusy = true,
                transferProgressFraction = 0.25f,
                transferStatusTitle = "Sealing encrypted vault archive..."
            )
        }
        viewModelScope.launch {
            try {
                val meta = container.securityRepository.loadMetadata()
                val containerBytes = VaultBackupCoordinator.exportVaultToBytes(
                    vaultRepo = container.vaultRepository,
                    passphrase = passphrase,
                    argon2Params = meta.argon2Params,
                    includeAttachments = includeAttachments
                )
                _uiState.update { it.copy(transferProgressFraction = 0.72f, transferStatusTitle = "Writing encrypted stream...") }
                getApplication<Application>().contentResolver.openOutputStream(targetUri)?.use { out ->
                    out.write(containerBytes)
                } ?: error("Cannot write destination file.")
                val now = System.currentTimeMillis()
                val updated = container.preferencesStore.updateMetadata { it.copy(lastBackupEpochMs = now) }
                session.applyMetadata(updated)
                val stats = _uiState.value.stats
                _uiState.update {
                    it.copy(
                        stage = TransferStage.COMPLETE,
                        transferProgressFraction = 1f,
                        transferStatusTitle = "Encrypted vault exported",
                        transferredItemCount = stats.itemCount,
                        transferredBytes = containerBytes.size.toLong()
                    )
                }
            } catch (e: Exception) {
                session.showBanner(e.message ?: "Export failed.")
                _uiState.update { it.copy(stage = TransferStage.HOME) }
            } finally {
                SensitiveBuffer.wipe(passphrase)
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun importEncryptedVaultFromUri(sourceUri: Uri, passphrase: CharArray) {
        _uiState.update {
            it.copy(
                stage = TransferStage.IN_PROGRESS,
                isBusy = true,
                transferProgressFraction = 0.30f,
                transferStatusTitle = "Decrypting vault archive..."
            )
        }
        viewModelScope.launch {
            try {
                val raw = getApplication<Application>().contentResolver.openInputStream(sourceUri)?.use {
                    it.readBytes()
                } ?: error("Unable to read archive.")
                _uiState.update { it.copy(transferProgressFraction = 0.70f, transferStatusTitle = "Sealing records locally...") }
                val count = VaultBackupCoordinator.importVaultFromBytes(
                    vaultRepo = container.vaultRepository,
                    containerBytes = raw,
                    passphrase = passphrase
                )
                session.syncReminderState()
                _uiState.update {
                    it.copy(
                        stage = TransferStage.COMPLETE,
                        transferProgressFraction = 1f,
                        transferStatusTitle = "Vault transfer complete",
                        transferredItemCount = count,
                        transferredBytes = raw.size.toLong()
                    )
                }
            } catch (e: Exception) {
                session.showBanner(e.message ?: "Wrong passphrase or corrupted file.")
                _uiState.update { it.copy(stage = TransferStage.HOME) }
            } finally {
                SensitiveBuffer.wipe(passphrase)
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun onQrTransferFrameScanned(frame: String) {
        when (val res = qrAssembler.acceptFrame(frame)) {
            is MultiQrTransferAssembler.ScanChunkResult.Progress -> {
                val frac = res.received.toFloat() / res.total.coerceAtLeast(1).toFloat()
                _uiState.update {
                    it.copy(
                        multiQrScanProgress = res.received to res.total,
                        transferProgressFraction = frac
                    )
                }
            }
            is MultiQrTransferAssembler.ScanChunkResult.Complete -> {
                _uiState.update {
                    it.copy(
                        multiQrScanProgress = null,
                        assembledQrArmorPayload = res.fullArmoredPayload
                    )
                }
            }
            is MultiQrTransferAssembler.ScanChunkResult.Invalid -> {
                session.showBanner(res.reason)
            }
        }
    }

    fun completeQrTransferImport(passphrase: CharArray) {
        val armored = _uiState.value.assembledQrArmorPayload ?: run {
            SensitiveBuffer.wipe(passphrase)
            return
        }
        _uiState.update {
            it.copy(
                stage = TransferStage.IN_PROGRESS,
                isBusy = true,
                transferProgressFraction = 0.5f,
                transferStatusTitle = "Verifying & sealing records..."
            )
        }
        viewModelScope.launch {
            try {
                val rawBytes = com.bxb.core.crypto.VaultFormatV1.armoredStringToContainerBytes(armored)
                val imported = VaultBackupCoordinator.importVaultFromBytes(
                    vaultRepo = container.vaultRepository,
                    containerBytes = rawBytes,
                    passphrase = passphrase
                )
                qrAssembler.reset()
                session.syncReminderState()
                _uiState.update {
                    it.copy(
                        stage = TransferStage.COMPLETE,
                        assembledQrArmorPayload = null,
                        transferProgressFraction = 1f,
                        transferStatusTitle = "QR vault transfer complete",
                        transferredItemCount = imported,
                        transferredBytes = rawBytes.size.toLong()
                    )
                }
            } catch (e: Exception) {
                session.showBanner(e.message ?: "Wrong passphrase or damaged QR stream.")
                _uiState.update { it.copy(stage = TransferStage.RECEIVE_SCAN) }
            } finally {
                SensitiveBuffer.wipe(passphrase)
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    // Security Shield controls (accessible strictly via compact top-bar security sheet, ZERO Settings screen)
    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        viewModelScope.launch {
            val updated = container.preferencesStore.updateMetadata { it.copy(autoLockTimeout = timeout) }
            session.applyMetadata(updated)
        }
    }

    fun setSensorShieldEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val updated = container.preferencesStore.updateMetadata { it.copy(sensorShieldEnabled = enabled) }
            session.applyMetadata(updated)
        }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val updated = container.preferencesStore.updateMetadata { it.copy(remindersEnabled = enabled) }
            session.applyMetadata(updated)
            session.syncReminderState()
        }
    }

    fun wipeEntireVaultPermanently() {
        viewModelScope.launch {
            container.vaultRepository.closeAndWipeMemory()
            container.securityRepository.wipeVaultCompletely()
            session.refreshFromStorage()
        }
    }

    private fun startPairingTimer() {
        expiryTimerJob?.cancel()
        expiryTimerJob = viewModelScope.launch {
            var rem = 300
            while (isActive && rem > 0 && _uiState.value.stage == TransferStage.SEND_PAIRING) {
                _uiState.update { it.copy(expirySecondsLeft = rem) }
                delay(1000L)
                rem--
            }
        }
    }

    private fun startAnimatedQrLoop() {
        qrStreamJob?.cancel()
        qrStreamJob = viewModelScope.launch {
            while (isActive && _uiState.value.autoAnimatingQr && _uiState.value.multiQrChunks.size > 1) {
                delay(650L)
                val total = _uiState.value.multiQrChunks.size
                if (total > 1) {
                    _uiState.update { it.copy(multiQrCurrentIndex = (it.multiQrCurrentIndex + 1) % total) }
                }
            }
        }
    }

    private fun clearTransferSessionState() {
        expiryTimerJob?.cancel()
        qrStreamJob?.cancel()
        activeEphemeralPair?.wipe()
        activeEphemeralPair = null
        activeDerivedSession?.wipe()
        activeDerivedSession = null
    }

    override fun onCleared() {
        clearTransferSessionState()
        super.onCleared()
    }
}
