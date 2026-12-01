package com.bxb.blackbox.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.core.cards.CardCategory
import com.bxb.core.cards.CardNetwork
import com.bxb.core.cards.CardNumberUtils
import com.bxb.core.cards.CardValidationStatus
import com.bxb.core.cards.DocumentValidators
import com.bxb.core.cards.EmvCardReadResult
import com.bxb.core.cards.OfflineBinDetector
import com.bxb.core.cards.ScannedCardDraft
import com.bxb.core.cards.ScannedIdDraft
import com.bxb.core.crypto.SensitiveBuffer
import com.bxb.core.vault.AttachmentKind
import com.bxb.core.vault.FaceLayoutSpec
import com.bxb.core.vault.FieldType
import com.bxb.core.vault.ItemTemplate
import com.bxb.core.vault.SealedTier2Value
import com.bxb.core.vault.SensitivityTier
import com.bxb.core.vault.TemplateFieldSpec
import com.bxb.core.vault.VaultAttachment
import com.bxb.core.vault.VaultGroupCategory
import com.bxb.core.vault.VaultItem
import com.bxb.feature.scan.ScannedDocumentOutput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PendingAttachmentDraft(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uri: Uri? = null,
    val rawBytes: ByteArray? = null,
    val displayName: String,
    val mimeType: String,
    val kind: AttachmentKind,
    val preserveExactOriginalBytes: Boolean
)

data class ItemEditorUiState(
    val editingItemId: Long? = null,
    val availableTemplates: List<ItemTemplate> = emptyList(),
    val selectedTemplate: ItemTemplate? = null,
    val subsection: String = "",
    val title: String = "",
    val issuer: String = "",
    val tagsText: String = "",
    val ocrSearchText: String = "",
    val expiryMonthYear: String = "",
    val billingCycleDayText: String = "",
    val helplineNumber: String = "",
    val cardFaceHex: Long = OfflineBinDetector.OBSIDIAN_GRAPHITE_HEX,
    val favorite: Boolean = false,
    val perItemBiometricRequired: Boolean = false,
    val fieldValues: Map<String, String> = emptyMap(),
    val existingSealedTier2Keys: Set<String> = emptySet(),
    val fieldWarnings: Map<String, String> = emptyMap(),
    val cardValidationStatus: CardValidationStatus = CardValidationStatus.INCOMPLETE,
    val detectedNetwork: CardNetwork = CardNetwork.UNKNOWN,
    val detectedBinBank: String? = null,
    val matchedBinPrefix: String? = null,
    val isBinLocalOverride: Boolean = false,
    val existingAttachments: List<VaultAttachment> = emptyList(),
    val pendingAttachments: List<PendingAttachmentDraft> = emptyList(),
    val stripExifOnNewPhotos: Boolean = false,
    val isCardFlippedToBack: Boolean = false,
    val isSaving: Boolean = false,
    val nfcListening: Boolean = false,
    val errorMessage: String? = null
)

class ItemEditorViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val session get() = container.sessionCoordinator

    private val _uiState = MutableStateFlow(ItemEditorUiState())
    val uiState: StateFlow<ItemEditorUiState> = _uiState.asStateFlow()

    private var existingSealedTier2Map: Map<String, SealedTier2Value> = emptyMap()
    private var manualIssuerEdited = false
    private var manualCardToneChosen = false
    @Volatile
    private var binDetector: OfflineBinDetector? = null

    init {
        viewModelScope.launch {
            binDetector = container.binIndexManager.createOfflineBinDetector(
                savedOverrides = container.vaultRepository.currentBinOverridesForDetector(),
                binaryOverridesProvider = { container.vaultRepository.binOverrides.value }
            )
        }
        viewModelScope.launch {
            container.vaultRepository.binOverrides.collect {
                binDetector?.updateLocalOverrides(container.vaultRepository.currentBinOverridesForDetector())
            }
        }
        viewModelScope.launch {
            container.vaultRepository.templates.collect { list ->
                _uiState.update { cur ->
                    val currentTpl = cur.selectedTemplate?.let { sel ->
                        list.firstOrNull { it.id == sel.id } ?: sel
                    } ?: list.firstOrNull()
                    cur.copy(availableTemplates = list, selectedTemplate = currentTpl)
                }
            }
        }
    }

    private suspend fun ensureDetector(): OfflineBinDetector {
        binDetector?.let { return it }
        return container.binIndexManager.createOfflineBinDetector(
            savedOverrides = container.vaultRepository.currentBinOverridesForDetector(),
            binaryOverridesProvider = { container.vaultRepository.binOverrides.value }
        ).also { binDetector = it }
    }

    fun startNew(templateId: String? = null, initialSubsection: String = "") {
        val templates = container.vaultRepository.templates.value
        val template = templates.firstOrNull { it.id == templateId } ?: templates.firstOrNull()
        existingSealedTier2Map = emptyMap()
        manualIssuerEdited = false
        manualCardToneChosen = false
        _uiState.value = ItemEditorUiState(
            editingItemId = null,
            availableTemplates = templates,
            selectedTemplate = template,
            subsection = initialSubsection.ifBlank { template?.defaultSubsection.orEmpty() },
            perItemBiometricRequired = template?.recommendPerItemAuth == true
        )
    }

    fun startEdit(itemId: Long) {
        viewModelScope.launch {
            val detector = ensureDetector()
            val item = container.vaultRepository.getItem(itemId) ?: return@launch
            val templates = container.vaultRepository.templates.value
            val template = templates.firstOrNull { it.id == item.templateId } ?: templates.firstOrNull()
            existingSealedTier2Map = item.sealedTier2Values
            manualIssuerEdited = item.issuer.isNotBlank()
            manualCardToneChosen = true
            val pan = item.tier0And1Values["number"].orEmpty()
            val checkRes = if (template?.supportsBinLookup == true) detector.analyzeCard(pan) else null
            _uiState.value = ItemEditorUiState(
                editingItemId = item.id,
                availableTemplates = templates,
                selectedTemplate = template,
                subsection = item.subsection,
                title = item.title,
                issuer = item.issuer,
                tagsText = item.tags.joinToString(", "),
                ocrSearchText = item.ocrText,
                expiryMonthYear = item.expiryMonthYear.orEmpty(),
                billingCycleDayText = item.billingCycleDay?.toString().orEmpty(),
                helplineNumber = item.helplineNumber,
                cardFaceHex = OfflineBinDetector.hexForColorToken(item.colorToken, item.issuer),
                favorite = item.favorite,
                perItemBiometricRequired = item.perItemBiometricRequired,
                fieldValues = item.tier0And1Values,
                existingSealedTier2Keys = item.sealedTier2Values.keys,
                cardValidationStatus = checkRes?.status ?: CardValidationStatus.INCOMPLETE,
                detectedNetwork = checkRes?.network ?: CardNumberUtils.detectNetwork(pan),
                detectedBinBank = checkRes?.bankName,
                matchedBinPrefix = if (pan.length >= 6) pan.take(8) else null,
                isBinLocalOverride = checkRes?.isLocalOverride == true,
                existingAttachments = item.attachments
            )
        }
    }

    fun selectTemplate(template: ItemTemplate) {
        manualIssuerEdited = false
        manualCardToneChosen = false
        _uiState.update {
            it.copy(
                selectedTemplate = template,
                subsection = template.defaultSubsection,
                perItemBiometricRequired = template.recommendPerItemAuth,
                fieldValues = emptyMap(),
                fieldWarnings = emptyMap(),
                cardValidationStatus = CardValidationStatus.INCOMPLETE,
                detectedNetwork = CardNetwork.UNKNOWN,
                detectedBinBank = null,
                matchedBinPrefix = null,
                isBinLocalOverride = false,
                cardFaceHex = OfflineBinDetector.OBSIDIAN_GRAPHITE_HEX,
                isCardFlippedToBack = false,
                errorMessage = null
            )
        }
    }

    fun updateTitle(v: String) = _uiState.update { it.copy(title = v, errorMessage = null) }

    fun updateIssuer(v: String) {
        manualIssuerEdited = v.isNotBlank()
        val autoTint = if (!manualCardToneChosen && v.isNotBlank()) {
            OfflineBinDetector.jewelToneForBank(OfflineBinDetector.cleanBankName(v))
        } else {
            _uiState.value.cardFaceHex
        }
        _uiState.update { it.copy(issuer = v, cardFaceHex = autoTint) }
    }

    fun selectIssuerFromDirectory(bankName: String) {
        manualIssuerEdited = true
        val clean = OfflineBinDetector.cleanBankName(bankName)
        val faceHex = if (!manualCardToneChosen) OfflineBinDetector.jewelToneForBank(clean) else _uiState.value.cardFaceHex
        _uiState.update { it.copy(issuer = clean, cardFaceHex = faceHex) }
    }

    fun selectCardToneHex(hex: Long) {
        manualCardToneChosen = true
        _uiState.update { it.copy(cardFaceHex = hex) }
    }

    fun updateTagsText(v: String) = _uiState.update { it.copy(tagsText = v) }
    fun updateBillingDay(v: String) = _uiState.update { it.copy(billingCycleDayText = v.filter { ch -> ch.isDigit() }.take(2)) }
    fun updateHelpline(v: String) = _uiState.update { it.copy(helplineNumber = v) }
    fun setFavorite(v: Boolean) = _uiState.update { it.copy(favorite = v) }
    fun setPerItemBiometric(v: Boolean) = _uiState.update { it.copy(perItemBiometricRequired = v) }
    fun setStripExif(v: Boolean) = _uiState.update { it.copy(stripExifOnNewPhotos = v) }
    fun setCardFlipped(back: Boolean) = _uiState.update { it.copy(isCardFlippedToBack = back) }
    fun setNfcListening(listening: Boolean) = _uiState.update { it.copy(nfcListening = listening) }

    fun appendCardKeypadDigit(digit: Char) {
        val tpl = _uiState.value.selectedTemplate ?: return
        val spec = tpl.fields.firstOrNull { it.key == "number" }
            ?: TemplateFieldSpec("number", "Card Number", FieldType.NUMBER, SensitivityTier.TIER_1_PRIVATE)
        val cur = _uiState.value.fieldValues["number"].orEmpty()
        val maxLen = OfflineBinDetector.expectedPrimaryLengthFor(_uiState.value.detectedNetwork)
        if (cur.length < maxLen) {
            updateField(spec, cur + digit)
        }
    }

    fun backspaceCardKeypadDigit() {
        val tpl = _uiState.value.selectedTemplate ?: return
        val spec = tpl.fields.firstOrNull { it.key == "number" }
            ?: TemplateFieldSpec("number", "Card Number", FieldType.NUMBER, SensitivityTier.TIER_1_PRIVATE)
        val cur = _uiState.value.fieldValues["number"].orEmpty()
        if (cur.isNotEmpty()) {
            updateField(spec, cur.dropLast(1))
        }
    }

    fun clearCardKeypad() {
        val tpl = _uiState.value.selectedTemplate ?: return
        val spec = tpl.fields.firstOrNull { it.key == "number" }
            ?: TemplateFieldSpec("number", "Card Number", FieldType.NUMBER, SensitivityTier.TIER_1_PRIVATE)
        updateField(spec, "")
    }

    fun updateField(spec: TemplateFieldSpec, rawValue: String) {
        val curState = _uiState.value
        val maxLen = if (spec.key == "number" && curState.selectedTemplate?.supportsBinLookup == true) {
            val preNet = CardNumberUtils.detectNetwork(CardNumberUtils.digitsOnly(rawValue))
            OfflineBinDetector.expectedPrimaryLengthFor(preNet)
        } else 19

        val normalized = when {
            spec.key == "number" && curState.selectedTemplate?.supportsBinLookup == true ->
                CardNumberUtils.digitsOnly(rawValue).take(maxLen)
            spec.key == "cvv" || spec.key == "pin" -> rawValue.filter { it.isDigit() }.take(8)
            spec.key == "expiry" || spec.key == "expiry_date" -> formatExpiryTyping(rawValue)
            else -> rawValue
        }

        val nextValues = curState.fieldValues.toMutableMap().apply { put(spec.key, normalized) }
        val nextWarnings = curState.fieldWarnings.toMutableMap()
        if (spec.key != "number") {
            val outcome = DocumentValidators.validateByRuleKey(spec.validator, normalized)
            if (!outcome.isValid && !outcome.warningMessage.isNullOrBlank()) {
                nextWarnings[spec.key] = outcome.warningMessage!!
            } else {
                nextWarnings.remove(spec.key)
            }
        }

        var nextStatus = curState.cardValidationStatus
        var nextNetwork = curState.detectedNetwork
        var nextIssuer = curState.issuer
        var nextDetectedBank = curState.detectedBinBank
        var nextPrefix = curState.matchedBinPrefix
        var nextFaceHex = curState.cardFaceHex
        var nextOverride = curState.isBinLocalOverride
        var nextHelpline = curState.helplineNumber
        var nextExpiry = curState.expiryMonthYear

        if (spec.key == "expiry" || spec.key == "expiry_date" || spec.key == "renewal_date" || spec.key == "valid_until") {
            nextExpiry = normalized
        }

        if (spec.key == "number" && curState.selectedTemplate?.supportsBinLookup == true) {
            val analysis = binDetector?.analyzeCard(normalized)
            if (analysis != null) {
                nextStatus = analysis.status
                nextNetwork = analysis.network
                nextDetectedBank = analysis.bankName
                nextPrefix = if (normalized.length >= 6) normalized.take(minOf(normalized.length, 8)) else null
                nextOverride = analysis.isLocalOverride
                val matchedBank = analysis.bankName
                if (matchedBank != null && !manualIssuerEdited) {
                    nextIssuer = matchedBank
                }
                if (!manualCardToneChosen) {
                    nextFaceHex = analysis.cardFaceHex
                }
                if (analysis.status == CardValidationStatus.INVALID_NUMBER) {
                    nextWarnings["number"] = "Invalid card number — check digits"
                } else {
                    nextWarnings.remove("number")
                }
            } else {
                nextNetwork = CardNumberUtils.detectNetwork(normalized)
            }
        }

        val flipped = if (spec.key == "cvv") true else curState.isCardFlippedToBack

        _uiState.update {
            it.copy(
                fieldValues = nextValues,
                fieldWarnings = nextWarnings,
                cardValidationStatus = nextStatus,
                detectedNetwork = nextNetwork,
                detectedBinBank = nextDetectedBank,
                matchedBinPrefix = nextPrefix,
                isBinLocalOverride = nextOverride,
                issuer = nextIssuer,
                cardFaceHex = nextFaceHex,
                helplineNumber = nextHelpline,
                expiryMonthYear = nextExpiry,
                isCardFlippedToBack = flipped,
                errorMessage = null
            )
        }
    }

    fun applyScannedCard(draft: ScannedCardDraft) {
        val panSpec = _uiState.value.selectedTemplate?.fields?.firstOrNull { it.key == "number" }
            ?: TemplateFieldSpec("number", "Card Number", FieldType.NUMBER, SensitivityTier.TIER_1_PRIVATE)
        updateField(panSpec, draft.cardNumber)
        if (draft.expiryMmYy.isNotBlank()) {
            val expSpec = _uiState.value.selectedTemplate?.fields?.firstOrNull { it.key == "expiry" }
                ?: TemplateFieldSpec("expiry", "Expiry", FieldType.DATE, SensitivityTier.TIER_0_SEARCHABLE)
            updateField(expSpec, draft.expiryMmYy)
        }
        if (draft.holderName.isNotBlank()) {
            val holderSpec = _uiState.value.selectedTemplate?.fields?.firstOrNull { it.key == "holder" }
                ?: TemplateFieldSpec("holder", "Cardholder", FieldType.TEXT, SensitivityTier.TIER_1_PRIVATE)
            updateField(holderSpec, draft.holderName)
        }
        session.showBanner("Scanned card offline on device.")
    }

    fun applyEmvNfcRead(result: EmvCardReadResult) {
        val panSpec = _uiState.value.selectedTemplate?.fields?.firstOrNull { it.key == "number" }
            ?: TemplateFieldSpec("number", "Card Number", FieldType.NUMBER, SensitivityTier.TIER_1_PRIVATE)
        updateField(panSpec, result.cardNumber)
        if (result.expiryMmYy.isNotBlank()) {
            val expSpec = _uiState.value.selectedTemplate?.fields?.firstOrNull { it.key == "expiry" }
                ?: TemplateFieldSpec("expiry", "Expiry", FieldType.DATE, SensitivityTier.TIER_0_SEARCHABLE)
            updateField(expSpec, result.expiryMmYy)
        }
        if (_uiState.value.title.isBlank() && result.applicationLabel.isNotBlank()) {
            updateTitle(result.applicationLabel)
        }
        _uiState.update { it.copy(nfcListening = false) }
        session.showBanner("Read EMV contactless chip offline.")
    }

    fun applyScannedId(draft: ScannedIdDraft) {
        val matchingTpl = _uiState.value.availableTemplates.firstOrNull { it.id == draft.detectedTypeHint }
        if (matchingTpl != null && _uiState.value.editingItemId == null) {
            selectTemplate(matchingTpl)
        }
        val activeTpl = _uiState.value.selectedTemplate
        val key = when (draft.detectedTypeHint) {
            "aadhaar_card" -> "aadhaar_number"
            "pan_card" -> "pan_number"
            "voter_id" -> "epic_number"
            else -> activeTpl?.fields?.firstOrNull()?.key
        }
        if (key != null) {
            val spec = activeTpl?.fields?.firstOrNull { it.key == key }
                ?: TemplateFieldSpec(key, "ID Number", FieldType.TEXT, SensitivityTier.TIER_1_PRIVATE)
            updateField(spec, draft.primaryIdNumber)
        }
        session.showBanner("ID captured via offline OCR.")
    }

    fun applyScannedBarcode(payload: String) {
        val tpl = _uiState.value.selectedTemplate
        val barcodeSpec = tpl?.fields?.firstOrNull { it.key == "barcode_payload" || it.type == FieldType.BARCODE }
            ?: TemplateFieldSpec("barcode_payload", "Barcode Payload", FieldType.BARCODE, SensitivityTier.TIER_1_PRIVATE)
        updateField(barcodeSpec, payload)
        session.showBanner("Captured offline barcode payload.")
    }

    fun queueDocumentUri(uri: Uri, name: String, mime: String) {
        val kind = when {
            mime == "application/pdf" -> AttachmentKind.PDF
            mime.startsWith("image/") -> AttachmentKind.PHOTO
            mime.startsWith("video/") -> AttachmentKind.VIDEO
            mime.startsWith("audio/") -> AttachmentKind.AUDIO
            mime.contains("epub") -> AttachmentKind.EBOOK
            mime.contains("word") || mime.contains("powerpoint") || mime.contains("presentation") || mime.contains("document") ->
                AttachmentKind.OFFICE_DOC
            else -> AttachmentKind.OTHER
        }
        val preserveOriginal = !(_uiState.value.stripExifOnNewPhotos && mime.startsWith("image/"))
        _uiState.update {
            it.copy(
                pendingAttachments = it.pendingAttachments + PendingAttachmentDraft(
                    uri = uri,
                    displayName = name,
                    mimeType = mime,
                    kind = kind,
                    preserveExactOriginalBytes = preserveOriginal
                )
            )
        }
    }

    fun queueScannedDocument(output: ScannedDocumentOutput) {
        val ts = System.currentTimeMillis()
        val ocr = output.ocrExtractedText
        when (output) {
            is ScannedDocumentOutput.LosslessImages -> {
                val added = output.pngPages.mapIndexed { idx, bytes ->
                    PendingAttachmentDraft(
                        rawBytes = bytes,
                        displayName = "scan_${ts}_p${idx + 1}.${if (output.isJpeg) "jpg" else "png"}",
                        mimeType = if (output.isJpeg) "image/jpeg" else "image/png",
                        kind = AttachmentKind.SCAN_PAGE,
                        preserveExactOriginalBytes = true
                    )
                }
                _uiState.update {
                    it.copy(
                        pendingAttachments = it.pendingAttachments + added,
                        ocrSearchText = listOf(it.ocrSearchText, ocr).filter { s -> s.isNotBlank() }.joinToString("\n")
                    )
                }
            }
            is ScannedDocumentOutput.LosslessPdf -> {
                _uiState.update {
                    it.copy(
                        pendingAttachments = it.pendingAttachments + PendingAttachmentDraft(
                            rawBytes = output.pdfBytes,
                            displayName = "scan_${ts}_${output.pageCount}p.pdf",
                            mimeType = "application/pdf",
                            kind = AttachmentKind.PDF,
                            preserveExactOriginalBytes = true
                        ),
                        ocrSearchText = listOf(it.ocrSearchText, ocr).filter { s -> s.isNotBlank() }.joinToString("\n")
                    )
                }
            }
        }
    }

    fun removePendingAttachment(draftId: String) {
        _uiState.update {
            it.copy(pendingAttachments = it.pendingAttachments.filterNot { d -> d.id == draftId })
        }
    }

    fun createCustomTemplate(
        name: String,
        category: VaultGroupCategory,
        fieldLabels: List<Pair<String, SensitivityTier>>
    ) {
        if (name.isBlank() || fieldLabels.isEmpty()) return
        val slug = "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') +
            "_" + (System.currentTimeMillis() % 10_000L)
        val specs = fieldLabels.mapIndexed { idx, (label, tier) ->
            TemplateFieldSpec(
                key = "f_${idx}_${label.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
                label = label.trim(),
                type = if (tier == SensitivityTier.TIER_2_CRITICAL) FieldType.SECRET else FieldType.TEXT,
                tier = tier,
                mask = tier == SensitivityTier.TIER_2_CRITICAL
            )
        }
        val custom = ItemTemplate(
            id = slug,
            version = 1,
            name = name.trim(),
            iconKey = "vault",
            category = category,
            isCustom = true,
            fields = specs,
            faceLayout = FaceLayoutSpec(primaryKeys = listOf(specs.first().key))
        )
        viewModelScope.launch {
            container.vaultRepository.saveCustomTemplate(custom)
            selectTemplate(custom)
            session.showBanner("Saved custom template '${custom.name}'.")
        }
    }

    fun saveItem(onSaved: (Long) -> Unit) {
        val s = _uiState.value
        val tpl = s.selectedTemplate ?: return
        val pan = s.fieldValues["number"].orEmpty()

        // Enforce OfflineBinDetector validation gate on Card forms
        if (tpl.supportsBinLookup && pan.isNotEmpty() && s.cardValidationStatus == CardValidationStatus.INVALID_NUMBER) {
            _uiState.update { it.copy(errorMessage = "Invalid card number — verify digits before sealing.") }
            return
        }

        val resolvedTitle = s.title.trim().ifBlank {
            s.issuer.trim().ifBlank { tpl.name }
        }
        if (resolvedTitle.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a title or bank name.") }
            return
        }

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                // Save encrypted local BIN override if unseen or manually refined
                if (tpl.supportsBinLookup && pan.length >= 6 && s.issuer.isNotBlank() &&
                    (s.detectedBinBank == null || !s.detectedBinBank.equals(s.issuer.trim(), ignoreCase = true))
                ) {
                    val cat = when (tpl.id) {
                        "credit_card" -> CardCategory.CREDIT
                        "prepaid_forex_card" -> CardCategory.PREPAID
                        "gift_card" -> CardCategory.GIFT
                        else -> CardCategory.DEBIT
                    }
                    container.vaultRepository.saveBinOverride(pan.take(8), s.issuer.trim(), cat)
                    binDetector?.registerLocalOverride(pan, s.issuer.trim(), cat.name)
                }

                val tier01 = mutableMapOf<String, String>()
                val tier2Plain = mutableMapOf<String, CharArray>()
                tpl.fields.forEach { spec ->
                    val valStr = s.fieldValues[spec.key]?.trim().orEmpty()
                    if (spec.tier == SensitivityTier.TIER_2_CRITICAL) {
                        if (valStr.isNotEmpty()) tier2Plain[spec.key] = valStr.toCharArray()
                    } else if (valStr.isNotEmpty()) {
                        tier01[spec.key] = valStr
                    }
                }

                val maskedSub = buildMaskedSubtitle(tpl, tier01, tier2Plain.keys + s.existingSealedTier2Keys)
                val tags = s.tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val billingDay = s.billingCycleDayText.toIntOrNull()?.takeIf { it in 1..31 }

                val draft = VaultItem(
                    id = s.editingItemId ?: 0L,
                    templateId = tpl.id,
                    templateVersion = tpl.version,
                    category = tpl.category,
                    subsection = s.subsection,
                    title = resolvedTitle,
                    issuer = s.issuer.trim(),
                    maskedSubtitle = maskedSub,
                    tags = tags,
                    ocrText = s.ocrSearchText.trim(),
                    expiryMonthYear = s.expiryMonthYear.trim().ifBlank { null },
                    billingCycleDay = billingDay,
                    helplineNumber = s.helplineNumber.trim(),
                    favorite = s.favorite,
                    perItemBiometricRequired = s.perItemBiometricRequired,
                    colorToken = OfflineBinDetector.colorTokenForHex(s.cardFaceHex),
                    tier0And1Values = tier01
                )

                val savedId = container.vaultRepository.saveItem(
                    draft = draft,
                    tier2Plaintexts = tier2Plain,
                    existingSealedTier2 = existingSealedTier2Map
                )

                s.pendingAttachments.forEach { att ->
                    when {
                        att.uri != null -> container.vaultRepository.attachUriToItem(
                            itemId = savedId,
                            uri = att.uri,
                            kind = att.kind,
                            preserveExactOriginalBytes = att.preserveExactOriginalBytes
                        )
                        att.rawBytes != null -> {
                            container.vaultRepository.attachBytesToItem(
                                itemId = savedId,
                                bytes = att.rawBytes,
                                kind = att.kind,
                                displayName = att.displayName,
                                mimeType = att.mimeType,
                                losslessPreserved = true
                            )
                            SensitiveBuffer.wipe(att.rawBytes)
                        }
                    }
                }

                session.syncReminderState()
                _uiState.update { it.copy(isSaving = false, pendingAttachments = emptyList()) }
                session.showBanner("Sealed '${draft.title}' on this device.")
                onSaved(savedId)
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false, errorMessage = e.message ?: "Unable to save item.") }
            }
        }
    }

    private fun buildMaskedSubtitle(
        tpl: ItemTemplate,
        tier01: Map<String, String>,
        tier2Keys: Set<String>
    ): String {
        val primaryVal = tier01["number"]
            ?: tier01["aadhaar_number"]
            ?: tier01["pan_number"]
            ?: tier01["passport_number"]
            ?: tier01["account_number"]
            ?: tier01["upi_handle"]
            ?: tier01["pnr"]
            ?: tier01["policy_number"]
            ?: tier01["reg_number"]
            ?: tier01["ssid"]

        return when {
            !primaryVal.isNullOrBlank() && primaryVal.count { it.isDigit() } >= 4 ->
                CardNumberUtils.formatMaskedCardNumber(primaryVal)
            !primaryVal.isNullOrBlank() -> primaryVal.take(18)
            "seed_phrase" in tier2Keys -> "Sealed Cold Seed"
            else -> tpl.name
        }
    }

    private fun formatExpiryTyping(raw: String): String {
        val digits = raw.filter { it.isDigit() }.take(4)
        return if (digits.length <= 2) digits else "${digits.take(2)}/${digits.drop(2)}"
    }
}
