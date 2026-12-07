package com.hssdade.light

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BillingUiState(
    val isConnected: Boolean = false,
    val isProActive: Boolean = false,
    val monthlyPrice: String = "$9.99",
    val yearlyPrice: String = "$79.99",
    val isLoading: Boolean = false,
    val statusMessage: String? = null
)

class BillingManager(context: Context) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext

    private val _uiState = MutableStateFlow(
        BillingUiState(isProActive = ProPlanManager.isProActive(appContext))
    )
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()

    private var productDetails: ProductDetails? = null

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

    fun startConnection() {
        if (billingClient.isReady) {
            queryProductDetails()
            queryActiveSubscriptions()
            return
        }
        _uiState.value = _uiState.value.copy(isLoading = true)
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    _uiState.value = _uiState.value.copy(isConnected = true, isLoading = false)
                    queryProductDetails()
                    queryActiveSubscriptions()
                } else {
                    _uiState.value = _uiState.value.copy(
                        isConnected = false,
                        isLoading = false,
                        statusMessage = billingResult.debugMessage.takeIf { it.isNotBlank() }
                    )
                }
            }

            override fun onBillingServiceDisconnected() {
                _uiState.value = _uiState.value.copy(isConnected = false)
            }
        })
    }

    fun endConnection() {
        if (billingClient.isReady) {
            billingClient.endConnection()
        }
    }

    fun queryProductDetails() {
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, detailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && detailsList.isNotEmpty()) {
                val details = detailsList.first()
                productDetails = details
                val offers = details.subscriptionOfferDetails.orEmpty()

                val monthlyPrice = extractRecurringPrice(offers, PLAN_MONTHLY) ?: "$9.99"
                val yearlyPrice = extractRecurringPrice(offers, PLAN_YEARLY) ?: "$79.99"

                _uiState.value = _uiState.value.copy(
                    monthlyPrice = monthlyPrice,
                    yearlyPrice = yearlyPrice
                )
            }
        }
    }

    private fun extractRecurringPrice(
        offers: List<ProductDetails.SubscriptionOfferDetails>,
        basePlanId: String
    ): String? {
        val offer = offers.firstOrNull { it.basePlanId == basePlanId } ?: return null
        val phases = offer.pricingPhases.pricingPhaseList
        val paidPhase = phases.lastOrNull { it.priceAmountMicros > 0L } ?: phases.lastOrNull()
        return paidPhase?.formattedPrice
    }

    fun queryActiveSubscriptions(onDone: ((Boolean) -> Unit)? = null) {
        if (!billingClient.isReady) {
            onDone?.invoke(_uiState.value.isProActive)
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                var hasActivePro = false
                purchases.forEach { purchase ->
                    if (purchase.products.contains(PRODUCT_ID) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    ) {
                        hasActivePro = true
                        if (!purchase.isAcknowledged) {
                            acknowledgePurchase(purchase)
                        }
                    }
                }
                ProPlanManager.setProActive(appContext, hasActivePro)
                _uiState.value = _uiState.value.copy(isProActive = hasActivePro)
                onDone?.invoke(hasActivePro)
            } else {
                onDone?.invoke(_uiState.value.isProActive)
            }
        }
    }

    fun launchSubscriptionFlow(activity: Activity, basePlanId: String, onError: (String) -> Unit) {
        val details = productDetails
        if (!billingClient.isReady || details == null) {
            onError("Google Play Billing is not ready yet. Make sure the app is installed from Google Play testing.")
            return
        }

        val offers = details.subscriptionOfferDetails.orEmpty()
        // Prefer an offer with a free trial phase if eligible, otherwise fall back to base plan offer
        val matchingOffers = offers.filter { it.basePlanId == basePlanId }
        val chosenOffer = matchingOffers.firstOrNull { offer ->
            offer.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L }
        } ?: matchingOffers.firstOrNull() ?: offers.firstOrNull()

        if (chosenOffer == null) {
            onError("Subscription plan ($basePlanId) not found in Google Play Console.")
            return
        }

        val productDetailsParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(chosenOffer.offerToken)
            .build()

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParams))
            .build()

        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK &&
            result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED
        ) {
            onError(result.debugMessage.ifBlank { "Unable to start purchase flow." })
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { purchase ->
                    if (purchase.products.contains(PRODUCT_ID) &&
                        purchase.purchaseState == Purchase.PurchaseState.PURCHASED
                    ) {
                        if (!purchase.isAcknowledged) {
                            acknowledgePurchase(purchase)
                        }
                        ProPlanManager.setProActive(appContext, true)
                        _uiState.value = _uiState.value.copy(isProActive = true, statusMessage = null)
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                // User backed out of checkout; no error needed
            }
            else -> {
                _uiState.value = _uiState.value.copy(
                    statusMessage = billingResult.debugMessage.takeIf { it.isNotBlank() }
                )
            }
        }
    }

    private fun acknowledgePurchase(purchase: Purchase) {
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(params) { }
    }

    companion object {
        const val PRODUCT_ID = "apexbid_pro"
        const val PLAN_MONTHLY = "monthly-plan"
        const val PLAN_YEARLY = "yearly-plan"

        fun openManageSubscriptions(context: Context) {
            val uri = Uri.parse(
                "https://play.google.com/store/account/subscriptions?sku=$PRODUCT_ID&package=${context.packageName}"
            )
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) { }
        }
    }
}
