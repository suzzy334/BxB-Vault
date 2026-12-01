package com.bxb.blackbox.platform

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.bxb.blackbox.BuildConfig
import com.bxb.core.crypto.TinkPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Consumer flavor Play Billing implementation.
 * BillingClient initializes lazily only when the Support/Pro sheet is opened (never on cold launch).
 */
class ConsumerDistributionBridge(
    private val context: Context,
    private val preferencesStore: TinkPreferencesStore
) : DistributionBridge {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _billingState = MutableStateFlow(BillingUiState(isBillingSupported = true))
    override val billingState: StateFlow<BillingUiState> = _billingState.asStateFlow()

    private val _mdmPolicy = MutableStateFlow(MdmPolicy())
    override val mdmPolicy: StateFlow<MdmPolicy> = _mdmPolicy.asStateFlow()

    override val branding = BrandingConfig(
        productName = BuildConfig.BRAND_PRODUCT_NAME,
        companyName = BuildConfig.BRAND_COMPANY_NAME
    )

    private val productDetailsById = mutableMapOf<String, ProductDetails>()
    private var billingClient: BillingClient? = null

    init {
        scope.launch(Dispatchers.IO) {
            val saved = preferencesStore.loadMetadata()
            if (saved.isProUnlocked) {
                _billingState.update { it.copy(isProUnlocked = true) }
            }
        }
    }

    private val purchasesUpdatedListener = PurchasesUpdatedListener { result, purchases ->
        if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            purchases.forEach(::handlePurchase)
        } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            _billingState.update {
                it.copy(statusMessage = "Play Store status: ${result.debugMessage.ifBlank { "Unavailable" }}")
            }
        }
    }

    override fun ensureConnected() {
        val client = billingClient ?: BillingClient.newBuilder(context.applicationContext)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
            .also { billingClient = it }

        if (client.isReady) {
            queryCatalogAndPurchases(client)
            return
        }

        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _billingState.update { it.copy(isConnected = true) }
                    queryCatalogAndPurchases(client)
                } else {
                    _billingState.update {
                        it.copy(isConnected = false, statusMessage = "Offline mode: Google Play Billing paused.")
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                _billingState.update { it.copy(isConnected = false) }
            }
        })
    }

    override fun refreshEntitlements() {
        ensureConnected()
    }

    override fun refreshMdmPolicy() = Unit

    override fun launchPurchase(activity: Activity, productId: String) {
        val client = billingClient
        if (client == null || !client.isReady) {
            ensureConnected()
            _billingState.update { it.copy(statusMessage = "Connecting to Google Play...") }
            return
        }
        val details = productDetailsById[productId]
        if (details == null) {
            _billingState.update {
                it.copy(statusMessage = "Configure Play Console SKU '$productId' after publishing to test purchases.")
            }
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        client.launchBillingFlow(activity, flowParams)
    }

    private fun queryCatalogAndPurchases(client: BillingClient) {
        val products = BillingUiState.defaultCatalog().map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        client.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                detailsList.productDetailsList.forEach { d -> productDetailsById[d.productId] = d }
                _billingState.update { current ->
                    current.copy(
                        items = current.items.map { item ->
                            val live = productDetailsById[item.productId]?.oneTimePurchaseOfferDetails?.formattedPrice
                            if (live != null) item.copy(formattedPrice = live) else item
                        }
                    )
                }
            }
        }

        val purchaseParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(purchaseParams) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                purchases.forEach(::handlePurchase)
            }
        }
    }

    private fun handlePurchase(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val client = billingClient ?: return

        if (purchase.products.contains(BillingUiState.SKU_LIFETIME_PRO)) {
            if (!purchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(purchase.purchaseToken)
                    .build()
                client.acknowledgePurchase(ackParams) { ackResult ->
                    if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        grantProUnlock()
                    }
                }
            } else {
                grantProUnlock()
            }
        } else {
            val consumeParams = ConsumeParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            client.consumeAsync(consumeParams) { result, _ ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _billingState.update {
                        it.copy(statusMessage = "Thank you for supporting offline development at BxB Labs.")
                    }
                }
            }
        }
    }

    private fun grantProUnlock() {
        _billingState.update {
            it.copy(isProUnlocked = true, statusMessage = "BxB Pro Lifetime activated on this device.")
        }
        scope.launch(Dispatchers.IO) {
            preferencesStore.updateMetadata { it.copy(isProUnlocked = true) }
        }
    }
}

object DistributionBridgeFactory {
    fun create(context: Context, preferencesStore: TinkPreferencesStore): DistributionBridge =
        ConsumerDistributionBridge(context, preferencesStore)
}
