package com.bxb.blackbox.platform

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

data class BillingCatalogItem(
    val productId: String,
    val title: String,
    val description: String,
    val fallbackPrice: String,
    val formattedPrice: String = fallbackPrice,
    val isConsumableTip: Boolean
)

data class BillingUiState(
    val isBillingSupported: Boolean = true,
    val isConnected: Boolean = false,
    val isProUnlocked: Boolean = false,
    val items: List<BillingCatalogItem> = defaultCatalog(),
    val statusMessage: String? = null
) {
    companion object {
        const val SKU_LIFETIME_PRO = "bxb_lifetime_pro"
        const val SKU_TIP_CHAI = "bxb_tip_chai"
        const val SKU_TIP_COFFEE = "bxb_tip_coffee"
        const val SKU_TIP_SUPERFAN = "bxb_tip_superfan"

        fun defaultCatalog(): List<BillingCatalogItem> = listOf(
            BillingCatalogItem(
                productId = SKU_LIFETIME_PRO,
                title = "BxB Supporter Pack",
                description = "Voluntary contribution supporting offline engineering.",
                fallbackPrice = "₹199",
                isConsumableTip = false
            ),
            BillingCatalogItem(
                productId = SKU_TIP_CHAI,
                title = "Small Contribution",
                description = "Optional support for BxB Labs.",
                fallbackPrice = "₹49",
                isConsumableTip = true
            ),
            BillingCatalogItem(
                productId = SKU_TIP_COFFEE,
                title = "Standard Contribution",
                description = "Optional support for BxB Labs.",
                fallbackPrice = "₹149",
                isConsumableTip = true
            ),
            BillingCatalogItem(
                productId = SKU_TIP_SUPERFAN,
                title = "Patron Contribution",
                description = "Optional support for BxB Labs.",
                fallbackPrice = "₹499",
                isConsumableTip = true
            )
        )
    }
}

data class MdmPolicy(
    val isManaged: Boolean = false,
    val disableExport: Boolean = false,
    val disableGhostVault: Boolean = false,
    val forcedAutoLockSeconds: Int? = null,
    val brandNameOverride: String? = null
)

data class BrandingConfig(
    val productName: String,
    val companyName: String,
    val accentArgbOverride: Long? = null
)

interface DistributionBridge {
    val billingState: StateFlow<BillingUiState>
    val mdmPolicy: StateFlow<MdmPolicy>
    val branding: BrandingConfig

    fun ensureConnected()
    fun launchPurchase(activity: Activity, productId: String)
    fun refreshEntitlements()
    fun refreshMdmPolicy()
}
