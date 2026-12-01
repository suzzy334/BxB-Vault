package com.bxb.blackbox.ui.viewmodel

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bxb.blackbox.BxBApplication
import com.bxb.blackbox.platform.BillingUiState
import com.bxb.blackbox.platform.BrandingConfig
import com.bxb.blackbox.platform.MdmPolicy
import com.bxb.core.vault.ItemTemplate
import com.bxb.core.vault.VaultItemSummary
import com.bxb.core.vault.VaultSection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SectionTileSummary(
    val section: VaultSection,
    val count: Int,
    val isLocked: Boolean
)

data class HomeUiState(
    val searchQuery: String = "",
    val allItems: List<VaultItemSummary> = emptyList(),
    val searchResults: List<VaultItemSummary> = emptyList(),
    val sectionTiles: List<SectionTileSummary> = VaultSection.entries.map {
        SectionTileSummary(it, 0, it.requiresCardsPinGate)
    },
    val totalItemCount: Int = 0,
    val totalStorageBytes: Long = 0L,
    val expiringCount: Int = 0,
    val showTransferBanner: Boolean = false,
    val daysSinceLastTransfer: Int = 0,
    val templates: List<ItemTemplate> = emptyList(),
    val supportSheetVisible: Boolean = false
)

/**
 * Focused Home & Section ViewModel backing the 10-Section Archival Paper Vault Home,
 * strict Cards-only lock indicator, 30-day transfer nudge, and Tier-0 + OCR search.
 */
class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = getApplication<BxBApplication>().container
    private val session get() = container.sessionCoordinator

    private val searchQuery = MutableStateFlow("")
    private val supportSheetVisible = MutableStateFlow(false)

    val billingState: StateFlow<BillingUiState> get() = container.distributionBridge.billingState
    val mdmPolicy: StateFlow<MdmPolicy> get() = container.distributionBridge.mdmPolicy
    val branding: BrandingConfig get() = container.distributionBridge.branding

    @OptIn(ExperimentalCoroutinesApi::class)
    private val matchingFtsIds = searchQuery.mapLatest { q ->
        container.vaultRepository.searchTier0Ids(q)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        container.vaultRepository.itemSummaries,
        container.vaultRepository.templates,
        searchQuery,
        matchingFtsIds,
        session.state,
        supportSheetVisible
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allItems = values[0] as List<VaultItemSummary>
        @Suppress("UNCHECKED_CAST")
        val templates = values[1] as List<ItemTemplate>
        val query = values[2] as String
        @Suppress("UNCHECKED_CAST")
        val ftsMatchIds = values[3] as Set<Long>?
        val sessionState = values[4] as SessionUiState
        val showSupport = values[5] as Boolean

        val bySection = allItems.groupBy { VaultSection.resolveSection(it) }
        val tiles = VaultSection.entries.map { sec ->
            SectionTileSummary(
                section = sec,
                count = bySection[sec].orEmpty().size,
                isLocked = sec.requiresCardsPinGate && !sessionState.isCardsUnlocked
            )
        }

        val searchResults = if (query.isBlank()) {
            emptyList()
        } else {
            val trimmed = query.trim().lowercase()
            allItems.filter { item ->
                (ftsMatchIds != null && item.id in ftsMatchIds) ||
                    item.title.lowercase().contains(trimmed) ||
                    item.issuer.lowercase().contains(trimmed) ||
                    item.templateName.lowercase().contains(trimmed)
            }
        }

        val now = System.currentTimeMillis()
        val daysSinceBackup = if (sessionState.lastBackupEpochMs > 0L) {
            ((now - sessionState.lastBackupEpochMs) / (24L * 3600L * 1000L)).toInt()
        } else {
            31
        }
        val recentlyDismissed = sessionState.lastBackupReminderDismissedMs > 0L &&
            (now - sessionState.lastBackupReminderDismissedMs) < 7L * 24L * 3600L * 1000L
        val showBanner = !recentlyDismissed && allItems.isNotEmpty() && daysSinceBackup >= 30

        val totalAttBytes = allItems.sumOf { it.totalAttachmentBytes }
        val estMetadataBytes = allItems.size * 2048L

        HomeUiState(
            searchQuery = query,
            allItems = allItems,
            searchResults = searchResults,
            sectionTiles = tiles,
            totalItemCount = allItems.size,
            totalStorageBytes = totalAttBytes + estMetadataBytes,
            expiringCount = allItems.count { VaultSessionCoordinator.isMonthYearExpiringOrExpired(it.expiryMonthYear) },
            showTransferBanner = showBanner,
            daysSinceLastTransfer = daysSinceBackup,
            templates = templates,
            supportSheetVisible = showSupport
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun setSearchQuery(q: String) {
        searchQuery.value = q
    }

    fun itemsFor(section: VaultSection, subsection: String): List<VaultItemSummary> {
        return uiState.value.allItems.filter { item ->
            VaultSection.resolveSection(item) == section &&
                VaultSection.matchesSubsection(item, subsection)
        }
    }

    fun moveCardOrder(itemId: Long, delta: Int) {
        val current = uiState.value.allItems.filter { VaultSection.resolveSection(it) == VaultSection.CARDS }.toMutableList()
        val idx = current.indexOfFirst { it.id == itemId }
        val target = idx + delta
        if (idx < 0 || target !in current.indices) return
        val moved = current.removeAt(idx)
        current.add(target, moved)
        viewModelScope.launch {
            container.vaultRepository.updateItemOrder(current.map { it.id })
        }
    }

    fun dismissTransferBanner() {
        session.dismissBackupReminderBanner()
    }

    fun openSupportSheet() {
        container.distributionBridge.ensureConnected()
        supportSheetVisible.update { true }
    }

    fun closeSupportSheet() {
        supportSheetVisible.update { false }
    }

    fun launchSupportPurchase(activity: Activity, productId: String) {
        container.distributionBridge.launchPurchase(activity, productId)
    }
}
