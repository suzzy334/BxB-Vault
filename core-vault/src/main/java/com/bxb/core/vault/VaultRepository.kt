package com.bxb.core.vault

import android.content.Context
import android.net.Uri
import com.bxb.core.cards.BinInfo
import com.bxb.core.cards.CardCategory
import com.bxb.core.cards.CardNumberUtils
import com.bxb.core.cards.OfflineBinDetector
import com.bxb.core.crypto.AesGcmCipher
import com.bxb.core.crypto.HkdfSha256
import com.bxb.core.crypto.SensitiveBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.util.Base64

@Serializable
data class StoredPayloadEnvelope(
    val tier0And1: Map<String, String> = emptyMap(),
    val sealedTier2: Map<String, SealedTier2Value> = emptyMap(),
    val legacyPlainCvv: String? = null
)

/**
 * Core Universal Vault repository managing:
 * - Encrypted Room + SQLCipher lifecycle & RAM key hygiene
 * - Dedicated Cards Section PIN isolation (activeCardsKey)
 * - Tier-0-only + scan-OCR FTS4 search indexing
 * - Field-level HKDF(VMK / K_cards) Tier 2 encryption/decryption
 * - Lossless/streaming attachment encryption in noBackupFilesDir
 */
class VaultRepository(
    private val context: Context,
    val attachmentStore: EncryptedAttachmentStore = EncryptedAttachmentStore(context)
) {
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val templateLoader = TemplateLoader(context)

    private var activeDb: BxBDatabase? = null
    private var activeVmkCopy: ByteArray? = null
    private var activeCardsKeyCopy: ByteArray? = null
    private var itemCollectJob: Job? = null
    private var templateCollectJob: Job? = null
    private var overrideCollectJob: Job? = null
    private var intruderCollectJob: Job? = null

    private val _isCardsSectionUnlocked = MutableStateFlow(false)
    val isCardsSectionUnlocked: StateFlow<Boolean> = _isCardsSectionUnlocked.asStateFlow()

    private val _builtInTemplates: List<ItemTemplate> by lazy { templateLoader.loadBuiltInTemplates() }
    private val _templates = MutableStateFlow<List<ItemTemplate>>(_builtInTemplates)
    val templates: StateFlow<List<ItemTemplate>> = _templates.asStateFlow()

    private val _itemSummaries = MutableStateFlow<List<VaultItemSummary>>(emptyList())
    val itemSummaries: StateFlow<List<VaultItemSummary>> = _itemSummaries.asStateFlow()

    private val _binOverrides = MutableStateFlow<Map<String, Pair<String, CardCategory?>>>(emptyMap())
    val binOverrides: StateFlow<Map<String, Pair<String, CardCategory?>>> = _binOverrides.asStateFlow()

    private val _intruderEvents = MutableStateFlow<List<IntruderEvent>>(emptyList())
    val intruderEvents: StateFlow<List<IntruderEvent>> = _intruderEvents.asStateFlow()

    suspend fun openRealVault(vmk: ByteArray) = mutex.withLock {
        withContext(Dispatchers.IO) {
            closeInternal()
            val keyCopy = vmk.copyOf()
            activeVmkCopy = keyCopy
            val db = BxBDatabase.openEncrypted(context, BxBDatabase.REAL_DB_NAME, keyCopy)
            activeDb = db
            upgradeLegacyMigratedItems(db, keyCopy)
            _itemSummaries.value = mapSummaries(db, db.itemDao().getAllItemsOnce())
            startObserving(db)
        }
    }

    suspend fun openGhostVault(ghostKey: ByteArray) = mutex.withLock {
        withContext(Dispatchers.IO) {
            closeInternal()
            val keyCopy = ghostKey.copyOf()
            activeVmkCopy = keyCopy
            val db = BxBDatabase.openEncrypted(context, BxBDatabase.GHOST_DB_NAME, keyCopy)
            activeDb = db
            seedGhostDecoyIfEmpty(db, keyCopy)
            _itemSummaries.value = mapSummaries(db, db.itemDao().getAllItemsOnce())
            startObserving(db)
        }
    }

    fun unlockCardsSection(cardsSectionKey: ByteArray) {
        SensitiveBuffer.wipe(activeCardsKeyCopy)
        activeCardsKeyCopy = cardsSectionKey.copyOf()
        _isCardsSectionUnlocked.value = true
    }

    fun lockCardsSection() {
        SensitiveBuffer.wipe(activeCardsKeyCopy)
        activeCardsKeyCopy = null
        _isCardsSectionUnlocked.value = false
    }

    fun hasActiveSession(): Boolean = activeDb != null && activeVmkCopy != null

    fun activeVmkCopyOrNull(): ByteArray? = activeVmkCopy?.copyOf()

    fun activeCardsKeyCopyOrNull(): ByteArray? = activeCardsKeyCopy?.copyOf()

    fun findTemplate(templateId: String): ItemTemplate? =
        _templates.value.firstOrNull { it.id == templateId }

    suspend fun getItem(id: Long): VaultItem? = withContext(Dispatchers.IO) {
        val db = activeDb ?: return@withContext null
        val entity = db.itemDao().getItemById(id) ?: return@withContext null
        val attachments = db.attachmentDao().getForItemOnce(id).map { it.toDomain() }
        entity.toDomain(attachments)
    }

    suspend fun getAllItemsFull(): List<VaultItem> = withContext(Dispatchers.IO) {
        val db = activeDb ?: return@withContext emptyList()
        val attByItem = db.attachmentDao().getAllOnce().groupBy { it.itemId }
        db.itemDao().getAllItemsOnce().map { entity ->
            entity.toDomain(attByItem[entity.id].orEmpty().map { it.toDomain() })
        }
    }

    /**
     * Decrypts a single Tier 2 field using either the isolated Cards Section Key (when keyScope == CARDS_PIN)
     * or VMK via HKDF into a wipeable CharArray.
     */
    fun decryptTier2Chars(itemId: Long, fieldKey: String, sealed: SealedTier2Value): CharArray {
        val vmk = activeVmkCopy ?: error("Vault is sealed.")
        val rootKey = if (sealed.keyScope == SealedTier2Value.KEY_SCOPE_CARDS_PIN) {
            activeCardsKeyCopy ?: error("Cards section is sealed. Enter Cards PIN first.")
        } else {
            vmk
        }
        val contextStr = if (sealed.keyScope == SealedTier2Value.KEY_SCOPE_CARDS_PIN) {
            "cards|$itemId|$fieldKey"
        } else {
            "$itemId|$fieldKey"
        }
        val subKey = HkdfSha256.deriveTier2FieldKey(rootKey, contextStr)
        return try {
            val iv = Base64.getDecoder().decode(sealed.ivB64)
            val cipher = Base64.getDecoder().decode(sealed.cipherB64)
            val plainBytes = AesGcmCipher.decrypt(
                key256 = subKey,
                iv = iv,
                ciphertext = cipher,
                aad = contextStr.toByteArray(Charsets.UTF_8)
            )
            val text = String(plainBytes, Charsets.UTF_8)
            SensitiveBuffer.wipe(plainBytes)
            text.toCharArray()
        } finally {
            SensitiveBuffer.wipe(subKey)
        }
    }

    suspend fun saveItem(
        draft: VaultItem,
        tier2Plaintexts: Map<String, CharArray> = emptyMap(),
        existingSealedTier2: Map<String, SealedTier2Value> = emptyMap()
    ): Long = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault is sealed.")
        val vmk = activeVmkCopy ?: error("Vault is sealed.")
        val now = System.currentTimeMillis()
        val tpl = findTemplate(draft.templateId)
        val templateName = tpl?.name ?: draft.templateId
        val resolvedSubsection = draft.subsection.ifBlank { tpl?.defaultSubsection.orEmpty() }

        val initialEnvelope = StoredPayloadEnvelope(
            tier0And1 = draft.tier0And1Values,
            sealedTier2 = existingSealedTier2
        )
        val initialJson = json.encodeToString(StoredPayloadEnvelope.serializer(), initialEnvelope)
        val entity = VaultItemEntity(
            id = draft.id,
            templateId = draft.templateId,
            templateVersion = draft.templateVersion,
            category = draft.category.name,
            subsection = resolvedSubsection,
            title = draft.title.trim(),
            issuer = draft.issuer.trim(),
            maskedSubtitle = draft.maskedSubtitle,
            tagsJson = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.serializer<String>()), draft.tags),
            ocrText = draft.ocrText.trim(),
            expiryMonthYear = draft.expiryMonthYear,
            billingCycleDay = draft.billingCycleDay,
            helplineNumber = draft.helplineNumber.trim(),
            favorite = draft.favorite,
            perItemBiometricRequired = draft.perItemBiometricRequired,
            colorToken = draft.colorToken,
            sortOrder = draft.sortOrder,
            lastUsedAt = draft.lastUsedAt,
            createdAt = if (draft.id == 0L) now else draft.createdAt,
            updatedAt = now,
            payloadBlobJson = initialJson
        )

        val itemId = if (draft.id == 0L) {
            db.itemDao().insertItem(entity)
        } else {
            db.itemDao().updateItem(entity)
            draft.id
        }

        val isCardsCategory = draft.category == VaultGroupCategory.CARDS
        val cardsKey = activeCardsKeyCopy
        val useCardsPinScope = isCardsCategory && cardsKey != null

        if (tier2Plaintexts.isNotEmpty()) {
            val mergedTier2 = existingSealedTier2.toMutableMap()
            tier2Plaintexts.forEach { (k, chars) ->
                if (chars.isNotEmpty()) {
                    mergedTier2[k] = if (useCardsPinScope) {
                        sealTier2Chars(
                            rootKey = cardsKey,
                            itemId = itemId,
                            fieldKey = k,
                            chars = chars,
                            keyScope = SealedTier2Value.KEY_SCOPE_CARDS_PIN
                        )
                    } else {
                        sealTier2Chars(
                            rootKey = vmk,
                            itemId = itemId,
                            fieldKey = k,
                            chars = chars,
                            keyScope = SealedTier2Value.KEY_SCOPE_VMK
                        )
                    }
                } else {
                    mergedTier2.remove(k)
                }
                SensitiveBuffer.wipe(chars)
            }
            val finalEnvelope = StoredPayloadEnvelope(
                tier0And1 = draft.tier0And1Values,
                sealedTier2 = mergedTier2
            )
            db.itemDao().updateItem(
                entity.copy(
                    id = itemId,
                    payloadBlobJson = json.encodeToString(StoredPayloadEnvelope.serializer(), finalEnvelope)
                )
            )
        }

        // Update Tier-0 + scan OCR search index (never Tier 1 / Tier 2)
        db.itemDao().upsertSearchDoc(
            VaultItemSearchEntity(
                rowId = itemId,
                title = draft.title.trim(),
                issuer = draft.issuer.trim(),
                templateName = templateName,
                tagsText = (draft.tags + resolvedSubsection).joinToString(" ").trim(),
                expiryMonthYear = draft.expiryMonthYear.orEmpty(),
                ocrText = draft.ocrText.trim()
            )
        )
        itemId
    }

    suspend fun appendOcrSearchText(itemId: Long, extractedText: String) = withContext(Dispatchers.IO) {
        val clean = extractedText.trim()
        if (clean.isBlank()) return@withContext
        val db = activeDb ?: return@withContext
        val entity = db.itemDao().getItemById(itemId) ?: return@withContext
        val combined = listOf(entity.ocrText, clean).filter { it.isNotBlank() }.joinToString("\n").take(8192)
        val updated = entity.copy(ocrText = combined, updatedAt = System.currentTimeMillis())
        db.itemDao().updateItem(updated)
        val templateName = findTemplate(entity.templateId)?.name ?: entity.templateId
        val parsedTags = runCatching { json.decodeFromString<List<String>>(entity.tagsJson) }.getOrDefault(emptyList())
        db.itemDao().upsertSearchDoc(
            VaultItemSearchEntity(
                rowId = itemId,
                title = updated.title,
                issuer = updated.issuer,
                templateName = templateName,
                tagsText = (parsedTags + updated.subsection).joinToString(" ").trim(),
                expiryMonthYear = updated.expiryMonthYear.orEmpty(),
                ocrText = combined
            )
        )
    }

    suspend fun deleteItem(id: Long) = withContext(Dispatchers.IO) {
        val db = activeDb ?: return@withContext
        val attachments = db.attachmentDao().getForItemOnce(id)
        attachments.forEach { att -> attachmentStore.deletePhysicalBlob(att.uuid) }
        db.attachmentDao().deleteByItemId(id)
        db.itemDao().deleteSearchDocById(id)
        db.itemDao().deleteItemById(id)
    }

    suspend fun touchLastUsed(id: Long) = withContext(Dispatchers.IO) {
        activeDb?.itemDao()?.touchLastUsed(id, System.currentTimeMillis())
    }

    suspend fun updateItemOrder(orderedIds: List<Long>) = withContext(Dispatchers.IO) {
        val dao = activeDb?.itemDao() ?: return@withContext
        orderedIds.forEachIndexed { index, id -> dao.updateSortOrder(id, index) }
    }

    suspend fun searchTier0Ids(rawQuery: String): Set<Long>? = withContext(Dispatchers.IO) {
        val clean = rawQuery.trim()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .trim()
        if (clean.isBlank()) return@withContext null
        val ftsTokens = clean.split(Regex("""\s+""")).filter { it.isNotEmpty() }.joinToString(" ") { "$it*" }
        if (ftsTokens.isBlank()) return@withContext null
        val db = activeDb ?: return@withContext emptySet()
        db.itemDao().searchTier0ItemIds(ftsTokens).toSet()
    }

    suspend fun attachUriToItem(
        itemId: Long,
        uri: Uri,
        kind: AttachmentKind? = null,
        preserveExactOriginalBytes: Boolean = true
    ): VaultAttachment = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault is sealed.")
        val vmk = activeVmkCopy ?: error("Vault is sealed.")
        attachmentStore.sealFromUri(vmk, db.attachmentDao(), itemId, uri, kind, preserveExactOriginalBytes)
    }

    suspend fun attachBytesToItem(
        itemId: Long,
        bytes: ByteArray,
        kind: AttachmentKind,
        displayName: String,
        mimeType: String,
        losslessPreserved: Boolean = true
    ): VaultAttachment = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault is sealed.")
        val vmk = activeVmkCopy ?: error("Vault is sealed.")
        attachmentStore.sealFromBytes(vmk, db.attachmentDao(), itemId, bytes, kind, displayName, mimeType, losslessPreserved)
    }

    suspend fun attachStreamToItem(
        itemId: Long,
        stream: InputStream,
        kind: AttachmentKind,
        displayName: String,
        mimeType: String,
        losslessPreserved: Boolean = true
    ): VaultAttachment = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault is sealed.")
        val vmk = activeVmkCopy ?: error("Vault is sealed.")
        attachmentStore.sealFromStream(vmk, db.attachmentDao(), itemId, stream, kind, displayName, mimeType, losslessPreserved)
    }

    suspend fun decryptAttachmentBytes(uuid: String, maxBytes: Int = 64 * 1024 * 1024): ByteArray =
        withContext(Dispatchers.IO) {
            val db = activeDb ?: error("Vault is sealed.")
            val vmk = activeVmkCopy ?: error("Vault is sealed.")
            val entity = db.attachmentDao().getByUuid(uuid) ?: error("Attachment not found.")
            attachmentStore.decryptBytes(vmk, entity, maxBytes)
        }

    suspend fun openAttachmentVideoSource(uuid: String): DecryptingMediaDataSource =
        withContext(Dispatchers.IO) {
            val db = activeDb ?: error("Vault is sealed.")
            val vmk = activeVmkCopy ?: error("Vault is sealed.")
            val entity = db.attachmentDao().getByUuid(uuid) ?: error("Attachment not found.")
            attachmentStore.openDecryptingVideoDataSource(vmk, entity)
        }

    suspend fun deleteAttachment(uuid: String) = withContext(Dispatchers.IO) {
        val db = activeDb ?: return@withContext
        db.attachmentDao().deleteByUuid(uuid)
        attachmentStore.deletePhysicalBlob(uuid)
    }

    suspend fun saveCustomTemplate(template: ItemTemplate) = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault is sealed.")
        val entity = ItemTemplateEntity(
            id = template.id,
            version = template.version,
            name = template.name.trim(),
            category = template.category.name,
            definitionJson = json.encodeToString(ItemTemplate.serializer(), template.copy(isCustom = true)),
            createdAt = System.currentTimeMillis()
        )
        db.templateDao().upsertTemplate(entity)
    }

    suspend fun deleteCustomTemplate(id: String) = withContext(Dispatchers.IO) {
        activeDb?.templateDao()?.deleteTemplate(id)
    }

    suspend fun saveBinOverride(binPrefix: String, bankName: String, category: CardCategory?) =
        withContext(Dispatchers.IO) {
            val clean = CardNumberUtils.digitsOnly(binPrefix).take(8)
            if (clean.length !in setOf(6, 8) || bankName.isBlank()) return@withContext
            activeDb?.binOverrideDao()?.upsertOverride(
                BinOverrideEntity(
                    binPrefix = clean,
                    bankName = OfflineBinDetector.cleanBankName(bankName),
                    cardCategory = category?.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    fun currentBinOverridesForDetector(): Map<String, BinInfo> {
        return _binOverrides.value.mapValues { (_, pair) ->
            val clean = OfflineBinDetector.cleanBankName(pair.first)
            BinInfo(
                bankName = clean,
                network = com.bxb.core.cards.CardNetwork.UNKNOWN,
                cardType = pair.second?.name ?: "CREDIT",
                cardFaceHex = OfflineBinDetector.jewelToneForBank(clean)
            )
        }
    }

    suspend fun recordIntruderEvent(gateStage: String, detail: String, photoUuid: String? = null) =
        withContext(Dispatchers.IO) {
            activeDb?.intruderDao()?.insertEvent(
                IntruderEventEntity(
                    timestampEpochMs = System.currentTimeMillis(),
                    gateStage = gateStage,
                    detail = detail,
                    photoAttachmentUuid = photoUuid
                )
            )
        }

    suspend fun clearIntruderEvents() = withContext(Dispatchers.IO) {
        activeDb?.intruderDao()?.clearEvents()
    }

    suspend fun closeAndWipeMemory() = mutex.withLock {
        closeInternal()
    }

    private fun sealTier2Chars(
        rootKey: ByteArray,
        itemId: Long,
        fieldKey: String,
        chars: CharArray,
        keyScope: String = SealedTier2Value.KEY_SCOPE_VMK
    ): SealedTier2Value {
        val contextStr = if (keyScope == SealedTier2Value.KEY_SCOPE_CARDS_PIN) {
            "cards|$itemId|$fieldKey"
        } else {
            "$itemId|$fieldKey"
        }
        val subKey = HkdfSha256.deriveTier2FieldKey(rootKey, contextStr)
        val plainBytes = String(chars).toByteArray(Charsets.UTF_8)
        return try {
            val sealed = AesGcmCipher.encrypt(
                key256 = subKey,
                plaintext = plainBytes,
                aad = contextStr.toByteArray(Charsets.UTF_8)
            )
            SealedTier2Value(
                ivB64 = Base64.getEncoder().encodeToString(sealed.iv),
                cipherB64 = Base64.getEncoder().encodeToString(sealed.ciphertext),
                lengthHint = chars.size,
                keyScope = keyScope
            )
        } finally {
            SensitiveBuffer.wipe(subKey)
            SensitiveBuffer.wipe(plainBytes)
        }
    }

    private suspend fun upgradeLegacyMigratedItems(db: BxBDatabase, vmk: ByteArray) = withContext(Dispatchers.IO) {
        db.itemDao().getAllItemsOnce().forEach { entity ->
            val env = runCatching {
                json.decodeFromString<StoredPayloadEnvelope>(entity.payloadBlobJson)
            }.getOrNull() ?: return@forEach

            val legacyCvv = env.legacyPlainCvv
            if (!legacyCvv.isNullOrEmpty()) {
                val chars = legacyCvv.toCharArray()
                val sealedMap = env.sealedTier2.toMutableMap()
                sealedMap["cvv"] = sealTier2Chars(vmk, entity.id, "cvv", chars)
                SensitiveBuffer.wipe(chars)
                val upgraded = env.copy(sealedTier2 = sealedMap, legacyPlainCvv = null)
                db.itemDao().updateItem(
                    entity.copy(
                        payloadBlobJson = json.encodeToString(StoredPayloadEnvelope.serializer(), upgraded)
                    )
                )
            }
        }
    }

    private suspend fun seedGhostDecoyIfEmpty(db: BxBDatabase, ghostKey: ByteArray) = withContext(Dispatchers.IO) {
        if (db.itemDao().getAllItemsOnce().isNotEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val id1 = db.itemDao().insertItem(
            VaultItemEntity(
                templateId = "secure_note",
                templateVersion = 1,
                category = VaultGroupCategory.NOTES_MEDIA.name,
                subsection = "Custom",
                title = "Personal Errands",
                issuer = "Local Note",
                maskedSubtitle = "Archived checklist",
                tagsJson = "[\"notes\"]",
                expiryMonthYear = null,
                billingCycleDay = null,
                helplineNumber = "",
                favorite = false,
                perItemBiometricRequired = false,
                colorToken = "PAPER",
                sortOrder = 0,
                lastUsedAt = 0L,
                createdAt = now,
                updatedAt = now,
                payloadBlobJson = json.encodeToString(
                    StoredPayloadEnvelope.serializer(),
                    StoredPayloadEnvelope(
                        tier0And1 = mapOf(
                            "note_title" to "Personal Errands",
                            "summary" to "Utility reading & hardware maintenance"
                        ),
                        sealedTier2 = emptyMap()
                    )
                )
            )
        )
        val noteSealed = sealTier2Chars(ghostKey, id1, "secret_body", "Meter check first Friday".toCharArray())
        val updatedEnv = StoredPayloadEnvelope(
            tier0And1 = mapOf(
                "note_title" to "Personal Errands",
                "summary" to "Utility reading & hardware maintenance"
            ),
            sealedTier2 = mapOf("secret_body" to noteSealed)
        )
        db.itemDao().getItemById(id1)?.let { ent ->
            db.itemDao().updateItem(ent.copy(payloadBlobJson = json.encodeToString(StoredPayloadEnvelope.serializer(), updatedEnv)))
        }
        db.itemDao().upsertSearchDoc(
            VaultItemSearchEntity(id1, "Personal Errands", "Local Note", "Secure Note", "notes", "")
        )
    }

    private suspend fun mapSummaries(
        db: BxBDatabase,
        entities: List<VaultItemEntity>
    ): List<VaultItemSummary> {
        val allAtts = db.attachmentDao().getAllOnce()
        val attGrouped = allAtts.groupBy { it.itemId }
        return entities.map { e ->
            val atts = attGrouped[e.id].orEmpty()
            e.toSummary(
                templateName = findTemplate(e.templateId)?.name ?: e.templateId,
                attachmentCount = atts.size,
                totalAttachmentBytes = atts.sumOf { it.byteSize }
            )
        }
    }

    private fun startObserving(db: BxBDatabase) {
        itemCollectJob?.cancel()
        itemCollectJob = scope.launch {
            db.itemDao().observeAllItems().collect { entities ->
                _itemSummaries.value = mapSummaries(db, entities)
            }
        }

        templateCollectJob?.cancel()
        templateCollectJob = scope.launch {
            db.templateDao().observeCustomTemplates().collect { customRows ->
                val custom = customRows.mapNotNull { row ->
                    runCatching { json.decodeFromString<ItemTemplate>(row.definitionJson) }.getOrNull()
                }
                _templates.value = _builtInTemplates + custom
            }
        }

        overrideCollectJob?.cancel()
        overrideCollectJob = scope.launch {
            db.binOverrideDao().observeOverrides().collect { list ->
                _binOverrides.value = list.associate { row ->
                    val cat = row.cardCategory?.let { runCatching { CardCategory.valueOf(it) }.getOrNull() }
                    row.binPrefix to (row.bankName to cat)
                }
            }
        }

        intruderCollectJob?.cancel()
        intruderCollectJob = scope.launch {
            db.intruderDao().observeEvents().collect { rows ->
                _intruderEvents.value = rows.map {
                    IntruderEvent(
                        id = it.id,
                        timestampEpochMs = it.timestampEpochMs,
                        gateStage = it.gateStage,
                        detail = it.detail,
                        photoAttachmentUuid = it.photoAttachmentUuid
                    )
                }
            }
        }
    }

    private fun closeInternal() {
        itemCollectJob?.cancel()
        templateCollectJob?.cancel()
        overrideCollectJob?.cancel()
        intruderCollectJob?.cancel()
        _itemSummaries.value = emptyList()
        _binOverrides.value = emptyMap()
        _intruderEvents.value = emptyList()
        runCatching { activeDb?.close() }
        activeDb = null
        SensitiveBuffer.wipe(activeVmkCopy)
        activeVmkCopy = null
        lockCardsSection()
    }

    private fun VaultItemEntity.toDomain(attachments: List<VaultAttachment>): VaultItem {
        val env = runCatching {
            json.decodeFromString<StoredPayloadEnvelope>(payloadBlobJson)
        }.getOrDefault(StoredPayloadEnvelope())
        val parsedTags = runCatching {
            json.decodeFromString<List<String>>(tagsJson)
        }.getOrDefault(emptyList())
        return VaultItem(
            id = id,
            templateId = templateId,
            templateVersion = templateVersion,
            category = runCatching { VaultGroupCategory.valueOf(category) }.getOrDefault(VaultGroupCategory.NOTES_MEDIA),
            subsection = subsection,
            title = title,
            issuer = issuer,
            maskedSubtitle = maskedSubtitle,
            tags = parsedTags,
            ocrText = ocrText,
            expiryMonthYear = expiryMonthYear,
            billingCycleDay = billingCycleDay,
            helplineNumber = helplineNumber,
            favorite = favorite,
            perItemBiometricRequired = perItemBiometricRequired,
            colorToken = colorToken,
            sortOrder = sortOrder,
            lastUsedAt = lastUsedAt,
            createdAt = createdAt,
            updatedAt = updatedAt,
            tier0And1Values = env.tier0And1,
            sealedTier2Values = env.sealedTier2,
            attachments = attachments
        )
    }

    private fun VaultItemEntity.toSummary(
        templateName: String,
        attachmentCount: Int,
        totalAttachmentBytes: Long
    ): VaultItemSummary {
        val parsedTags = runCatching {
            json.decodeFromString<List<String>>(tagsJson)
        }.getOrDefault(emptyList())
        return VaultItemSummary(
            id = id,
            templateId = templateId,
            templateName = templateName,
            category = runCatching { VaultGroupCategory.valueOf(category) }.getOrDefault(VaultGroupCategory.NOTES_MEDIA),
            subsection = subsection,
            title = title,
            issuer = issuer,
            maskedSubtitle = maskedSubtitle,
            tags = parsedTags,
            expiryMonthYear = expiryMonthYear,
            billingCycleDay = billingCycleDay,
            favorite = favorite,
            perItemBiometricRequired = perItemBiometricRequired,
            colorToken = colorToken,
            attachmentCount = attachmentCount,
            totalAttachmentBytes = totalAttachmentBytes,
            lastUsedAt = lastUsedAt,
            sortOrder = sortOrder,
            updatedAt = updatedAt
        )
    }
}
