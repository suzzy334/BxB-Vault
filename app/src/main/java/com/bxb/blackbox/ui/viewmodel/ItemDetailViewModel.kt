package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.core.crypto.AuthSecurityMode
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.vault.AttachmentKind
import com.bxb.core.vault.ItemTemplate
import com.bxb.core.vault.VaultAttachment
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItem
import com.bxb.feature.scan.BarcodeGenerator
import com.bxb.feature.scan.PassBarcodeFormat
import com.bxb.feature.scan.ScannedDocumentOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

data class ItemDetailUiState(
    val item: VaultItem? = null,
    val template: ItemTemplate? = null,
    val isLockedByPerItemAuth: Boolean = false,
    val tier2Revealed: Boolean = false,
    val revealedTier2Values: Map<String, String> = emptyMap(),
    val tier2CountdownSeconds: Int = 0,
    val isFlippedToBack: Boolean = false,
    val selectedBarcodeFormat: PassBarcodeFormat = PassBarcodeFormat.QR_CODE,
    val passBarcodeBitmap: ImageBitmap? = null,
    val ticketBrightnessBoost: Boolean = false,
    val folioSelectedPageIndex: Int = 0,
    val inspectingAttachment: VaultAttachment? = null,
    val isAttaching: Boolean = false
)

class ItemDetailViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val session get() = container.sessionCoordinator

    private val _uiState = MutableStateFlow(ItemDetailUiState())
    val uiState: StateFlow<ItemDetailUiState> = _uiState.asStateFlow()

    private var tier2RevealJob: Job? = null

    fun loadItem(itemId: Long) {
        hideTier2Secrets()
        viewModelScope.launch {
            val item = container.vaultRepository.getItem(itemId)
            val tpl = item?.let { container.vaultRepository.findTemplate(it.templateId) }
            val passImg = buildPassBarcode(item, PassBarcodeFormat.QR_CODE)

            _uiState.update {
                it.copy(
                    item = item,
                    template = tpl,
                    isLockedByPerItemAuth = item?.perItemBiometricRequired == true,
                    tier2Revealed = false,
                    revealedTier2Values = emptyMap(),
                    isFlippedToBack = false,
                    selectedBarcodeFormat = PassBarcodeFormat.QR_CODE,
                    passBarcodeBitmap = passImg,
                    folioSelectedPageIndex = 0
                )
            }
            if (item != null) {
                container.vaultRepository.touchLastUsed(item.id)
            }
        }
    }

    fun selectFolioPage(index: Int) {
        _uiState.update { it.copy(folioSelectedPageIndex = index.coerceAtLeast(0)) }
    }

    fun unlockPerItemGate(activity: FragmentActivity) {
        authenticateThenRun(
            activity = activity,
            title = "Unlock Protected Item",
            subtitle = "Confirm biometric identity"
        ) {
            _uiState.update { it.copy(isLockedByPerItemAuth = false) }
        }
    }

    fun toggleTier2Reveal(activity: FragmentActivity) {
        if (_uiState.value.tier2Revealed) {
            hideTier2Secrets()
            return
        }
        val item = _uiState.value.item ?: return
        if (item.category == VaultGroupCategory.CARDS && !session.state.value.isCardsUnlocked) {
            session.showBanner("Enter Cards PIN first to reveal card secrets.")
            return
        }

        authenticateThenRun(
            activity = activity,
            title = if (item.category == VaultGroupCategory.CARDS) "Unlock Quick Pay" else "Reveal Sealed Secrets",
            subtitle = "Auto-hides in 15 seconds"
        ) {
            val map = mutableMapOf<String, String>()
            item.sealedTier2Values.forEach { (k, sealed) ->
                val chars = container.vaultRepository.decryptTier2Chars(item.id, k, sealed)
                map[k] = String(chars)
                SensitiveBuffer.wipe(chars)
            }
            _uiState.update { it.copy(tier2Revealed = true, revealedTier2Values = map) }
            startRevealCountdown()
        }
    }

    fun hideTier2Secrets() {
        tier2RevealJob?.cancel()
        _uiState.update {
            it.copy(tier2Revealed = false, revealedTier2Values = emptyMap(), tier2CountdownSeconds = 0)
        }
    }

    private fun startRevealCountdown() {
        tier2RevealJob?.cancel()
        tier2RevealJob = viewModelScope.launch {
            var remaining = 15
            while (isActive && remaining > 0) {
                _uiState.update { it.copy(tier2CountdownSeconds = remaining) }
                delay(1000L)
                remaining--
            }
            hideTier2Secrets()
        }
    }

    fun toggleFlip() = _uiState.update { it.copy(isFlippedToBack = !it.isFlippedToBack) }

    fun toggleTicketBrightnessBoost() = _uiState.update { it.copy(ticketBrightnessBoost = !it.ticketBrightnessBoost) }

    fun changeBarcodeFormat(format: PassBarcodeFormat) {
        val item = _uiState.value.item ?: return
        _uiState.update { it.copy(selectedBarcodeFormat = format) }
        viewModelScope.launch {
            val img = buildPassBarcode(item, format)
            if (_uiState.value.item?.id == item.id && _uiState.value.selectedBarcodeFormat == format) {
                _uiState.update { it.copy(passBarcodeBitmap = img) }
            }
        }
    }

    private suspend fun buildPassBarcode(
        item: VaultItem?,
        format: PassBarcodeFormat
    ): ImageBitmap? {
        val payload = item?.tier0And1Values?.get("barcode_payload").orEmpty()
            .ifBlank { item?.tier0And1Values?.get("public_address").orEmpty() }
            .ifBlank { item?.tier0And1Values?.get("pnr").orEmpty() }
        if (payload.isBlank()) return null
        return withContext(Dispatchers.Default) {
            BarcodeGenerator.generatePassBarcode(payload, format)
        }
    }

    fun copyField(label: String, value: String) {
        session.copySensitiveSecret("BxB · $label", value, 15L)
    }

    fun attachDocumentUri(uri: Uri, stripExifIfPhoto: Boolean) {
        val itemId = _uiState.value.item?.id ?: return
        _uiState.update { it.copy(isAttaching = true) }
        viewModelScope.launch {
            runCatching {
                container.vaultRepository.attachUriToItem(
                    itemId = itemId,
                    uri = uri,
                    preserveExactOriginalBytes = !stripExifIfPhoto
                )
            }.onSuccess {
                reloadAttachments(itemId)
                session.showBanner("File encrypted locally (lossless sealed).")
            }.onFailure { err ->
                session.showBanner(err.message ?: "Unable to seal attachment.")
            }
            _uiState.update { it.copy(isAttaching = false) }
        }
    }

    fun attachScannedDocument(output: ScannedDocumentOutput) {
        val itemId = _uiState.value.item?.id ?: return
        _uiState.update { it.copy(isAttaching = true) }
        viewModelScope.launch {
            val ts = System.currentTimeMillis()
            when (output) {
                is ScannedDocumentOutput.LosslessImages -> {
                    output.pngPages.forEachIndexed { idx, bytes ->
                        container.vaultRepository.attachBytesToItem(
                            itemId = itemId,
                            bytes = bytes,
                            kind = AttachmentKind.SCAN_PAGE,
                            displayName = "scan_${ts}_p${idx + 1}.${if (output.isJpeg) "jpg" else "png"}",
                            mimeType = if (output.isJpeg) "image/jpeg" else "image/png",
                            losslessPreserved = true
                        )
                        SensitiveBuffer.wipe(bytes)
                    }
                }
                is ScannedDocumentOutput.LosslessPdf -> {
                    container.vaultRepository.attachBytesToItem(
                        itemId = itemId,
                        bytes = output.pdfBytes,
                        kind = AttachmentKind.PDF,
                        displayName = "scan_${ts}_${output.pageCount}p.pdf",
                        mimeType = "application/pdf",
                        losslessPreserved = true
                    )
                    SensitiveBuffer.wipe(output.pdfBytes)
                }
            }
            if (output.ocrExtractedText.isNotBlank()) {
                container.vaultRepository.appendOcrSearchText(itemId, output.ocrExtractedText)
            }
            reloadAttachments(itemId)
            _uiState.update { it.copy(isAttaching = false) }
            session.showBanner("Scan sealed & indexed locally.")
        }
    }

    fun openAttachmentViewer(attachment: VaultAttachment) {
        _uiState.update { it.copy(inspectingAttachment = attachment) }
    }

    fun closeAttachmentViewer() {
        _uiState.update { it.copy(inspectingAttachment = null) }
    }

    fun deleteAttachment(attachment: VaultAttachment) {
        val itemId = _uiState.value.item?.id ?: return
        viewModelScope.launch {
            container.vaultRepository.deleteAttachment(attachment.uuid)
            if (_uiState.value.inspectingAttachment?.uuid == attachment.uuid) {
                closeAttachmentViewer()
            }
            reloadAttachments(itemId)
            session.showBanner("Attachment deleted permanently.")
        }
    }

    fun exportAttachmentToSafUri(attachment: VaultAttachment, targetUri: Uri) {
        viewModelScope.launch {
            runCatching {
                val plain = container.vaultRepository.decryptAttachmentBytes(attachment.uuid)
                try {
                    getApplication<Application>().contentResolver.openOutputStream(targetUri)?.use { out ->
                        out.write(plain)
                    } ?: error("Cannot open output destination.")
                } finally {
                    SensitiveBuffer.wipe(plain)
                }
            }.onSuccess {
                session.showBanner("Exported '${attachment.displayName}'.")
            }.onFailure { err ->
                session.showBanner(err.message ?: "Export failed.")
            }
        }
    }

    fun deleteCurrentItem(onDeleted: () -> Unit) {
        val id = _uiState.value.item?.id ?: return
        viewModelScope.launch {
            hideTier2Secrets()
            container.vaultRepository.deleteItem(id)
            session.syncReminderState()
            session.showBanner("Record permanently erased.")
            onDeleted()
        }
    }

    private suspend fun reloadAttachments(itemId: Long) {
        val refreshed = container.vaultRepository.getItem(itemId) ?: return
        _uiState.update { it.copy(item = refreshed) }
    }

    private fun authenticateThenRun(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onAuthorized: () -> Unit
    ) {
        viewModelScope.launch {
            val meta = container.securityRepository.loadMetadata()
            val ivB64 = meta.biometricSlotIvB64
            if (meta.biometricEnabled && !ivB64.isNullOrBlank()) {
                val iv = Base64.getDecoder().decode(ivB64)
                container.biometricAuthHelper.tryPrepareDecryptCipher(container.keystoreManager, iv).fold(
                    onSuccess = { cipher ->
                        container.biometricAuthHelper.authenticateWithCrypto(
                            activity = activity,
                            title = title,
                            subtitle = subtitle,
                            negativeButtonText = "Cancel",
                            cipher = cipher,
                            onSuccess = { _ -> onAuthorized() },
                            onError = { msg -> if (msg != "Cancelled") session.showBanner(msg) }
                        )
                    },
                    onFailure = {
                        session.showBanner("Biometric slot invalidated; unlock with PIN or Recovery Code.")
                    }
                )
            } else if (meta.authSecurityMode == AuthSecurityMode.STANDARD) {
                onAuthorized()
            } else {
                session.showBanner("Hardware biometric required for reveal.")
            }
        }
    }
}
