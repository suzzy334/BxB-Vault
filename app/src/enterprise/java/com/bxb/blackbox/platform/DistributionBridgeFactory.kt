package com.bxb.blackbox.platform

import android.app.Activity
import android.content.Context
import android.content.RestrictionsManager
import android.graphics.Color
import com.bxb.blackbox.BuildConfig
import com.bxb.blackbox.R
import com.bxb.core.crypto.TinkPreferencesStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Enterprise / White-Label distribution bridge.
 * Contains ZERO Google Play Billing SDK dependencies, supports Android MDM RestrictionsManager,
 * and overlays branding/accent via XML resources.
 */
class EnterpriseDistributionBridge(private val context: Context) : DistributionBridge {

    private val _billingState = MutableStateFlow(
        BillingUiState(
            isBillingSupported = false,
            isConnected = false,
            isProUnlocked = true,
            items = emptyList(),
            statusMessage = "Licensed under BxB Enterprise deployment."
        )
    )
    override val billingState: StateFlow<BillingUiState> = _billingState.asStateFlow()

    private val _mdmPolicy = MutableStateFlow(readRestrictions())
    override val mdmPolicy: StateFlow<MdmPolicy> = _mdmPolicy.asStateFlow()

    override val branding: BrandingConfig by lazy {
        val accentHex = runCatching { context.getString(R.string.enterprise_accent_hex) }.getOrNull()
        val parsedAccent = accentHex?.let { hex ->
            runCatching { Color.parseColor(hex).toLong() and 0xFFFFFFFFL }.getOrNull()
        }
        val label = _mdmPolicy.value.brandNameOverride
            ?: runCatching { context.getString(R.string.enterprise_brand_label) }.getOrNull()
            ?: BuildConfig.BRAND_PRODUCT_NAME
        BrandingConfig(
            productName = label,
            companyName = BuildConfig.BRAND_COMPANY_NAME,
            accentArgbOverride = parsedAccent
        )
    }

    override fun ensureConnected() = Unit

    override fun launchPurchase(activity: Activity, productId: String) = Unit

    override fun refreshEntitlements() = Unit

    override fun refreshMdmPolicy() {
        _mdmPolicy.value = readRestrictions()
    }

    private fun readRestrictions(): MdmPolicy {
        val mgr = context.getSystemService(Context.RESTRICTIONS_SERVICE) as? RestrictionsManager
            ?: return MdmPolicy()
        val bundle = runCatching { mgr.applicationRestrictions }.getOrNull() ?: return MdmPolicy()
        if (bundle.isEmpty) return MdmPolicy()

        val disableExport = bundle.getBoolean("disable_export", false)
        val disableGhost = bundle.getBoolean("disable_ghost_vault", false)
        val lockSeconds = if (bundle.containsKey("force_auto_lock_seconds")) {
            bundle.getInt("force_auto_lock_seconds", 0).coerceAtLeast(0)
        } else null
        val brandOverride = bundle.getString("brand_name_override")?.trim()?.takeIf { it.isNotEmpty() }

        return MdmPolicy(
            isManaged = disableExport || disableGhost || lockSeconds != null || brandOverride != null,
            disableExport = disableExport,
            disableGhostVault = disableGhost,
            forcedAutoLockSeconds = lockSeconds,
            brandNameOverride = brandOverride
        )
    }
}

object DistributionBridgeFactory {
    fun create(context: Context, preferencesStore: TinkPreferencesStore): DistributionBridge =
        EnterpriseDistributionBridge(context)
}
