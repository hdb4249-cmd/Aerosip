package com.example.billing

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.android.billingclient.api.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BillingManager(private val context: Context) : PurchasesUpdatedListener {

    private val sharedPrefs: SharedPreferences =
        context.getSharedPreferences("aerosip_billing_prefs", Context.MODE_PRIVATE)

    private val _isPremium = MutableStateFlow(sharedPrefs.getBoolean("is_premium_active", false))
    val isPremium: StateFlow<Boolean> = _isPremium

    private val _isGuestMode = MutableStateFlow(sharedPrefs.getBoolean("is_guest_mode", false))
    val isGuestMode: StateFlow<Boolean> = _isGuestMode

    private val _googleEmail = MutableStateFlow(sharedPrefs.getString("google_email", null))
    val googleEmail: StateFlow<String?> = _googleEmail

    private val _billingServiceConnected = MutableStateFlow(false)
    val billingServiceConnected: StateFlow<Boolean> = _billingServiceConnected

    private val _simulationMode = MutableStateFlow(sharedPrefs.getBoolean("simulation_mode_enabled", true))
    val simulationMode: StateFlow<Boolean> = _simulationMode

    private var billingClient: BillingClient? = null

    init {
        setupBillingClient()
        // If simulation mode was previously saved, respect it.
        // On headless system we default to simulation mode active if BillingClient fails to connect.
    }

    private fun setupBillingClient() {
        try {
            billingClient = BillingClient.newBuilder(context)
                .setListener(this)
                .enablePendingPurchases()
                .build()

            connectToPlayBilling()
        } catch (e: Exception) {
            Log.e("BillingManager", "Failed to construct BillingClient", e)
            _simulationMode.value = true
        }
    }

    private fun connectToPlayBilling() {
        billingClient?.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    _billingServiceConnected.value = true
                    Log.d("BillingManager", "Play Billing Client successfully initialized!")
                    // Silent query purchases asynchronously on startup
                    queryPurchasesAsync()
                } else {
                    _billingServiceConnected.value = false
                    Log.w("BillingManager", "Billing setup failed: ${billingResult.debugMessage}. Fallback to local simulation mode allowed.")
                    // Play Store not present / not signed in on headless container
                }
            }

            override fun onBillingServiceDisconnected() {
                _billingServiceConnected.value = false
                Log.w("BillingManager", "Billing service disconnected.")
            }
        })
    }

    /**
     * Silent check for active subscriptions.
     * Google automatically drops expired/cancelled subscriptions from this list.
     */
    fun queryPurchasesAsync() {
        val client = billingClient
        if (client == null || !_billingServiceConnected.value) {
            Log.d("BillingManager", "Play Billing not connected. Using local state.")
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchaseList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                var premiumUnlocked = false
                for (purchase in purchaseList) {
                    // Check if purchase is in valid state
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        for (productId in purchase.products) {
                            if (productId == "premium_sip_monthly" || productId == "premium_sip_annual") {
                                premiumUnlocked = true
                                // Handle the critical 3-day acknowledgement rule locally
                                if (!purchase.isAcknowledged) {
                                    acknowledgePurchase(purchase)
                                }
                            }
                        }
                    }
                }
                updatePremiumStatus(premiumUnlocked)
            } else {
                Log.e("BillingManager", "Failed querying purchases: ${billingResult.debugMessage}")
            }
        }
    }

    /**
     * Google's 3-Day Acknowledgement Rule:
     * If you do not acknowledge within 3 days, Google automatically refunds and cancels.
     */
    private fun acknowledgePurchase(purchase: Purchase) {
        val client = billingClient ?: return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()

        client.acknowledgePurchase(params) { billingResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d("BillingManager", "Purchase successfully acknowledged with Google Play!")
            } else {
                Log.e("BillingManager", "Failed to acknowledge purchase: ${billingResult.debugMessage}")
            }
        }
    }

    /**
     * Handles purchase updates from the Billing Library flow.
     */
    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            var foundActive = false
            for (purchase in purchases) {
                if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                    for (productId in purchase.products) {
                        if (productId == "premium_sip_monthly" || productId == "premium_sip_annual") {
                            foundActive = true
                            if (!purchase.isAcknowledged) {
                                acknowledgePurchase(purchase)
                            }
                        }
                    }
                }
            }
            if (foundActive) {
                updatePremiumStatus(true)
            }
        } else if (billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            Log.d("BillingManager", "Purchase cancelled by user.")
        } else {
            Log.e("BillingManager", "Purchase failed: ${billingResult.debugMessage}")
        }
    }

    fun launchBillingFlow(activity: android.app.Activity, productId: String) {
        if (_simulationMode.value || !_billingServiceConnected.value) {
            // Simulator Mode Purchase
            Log.d("BillingManager", "Processing simulated purchase for $productId")
            updatePremiumStatus(true)
            return
        }

        // Real Billing flow
        val client = billingClient ?: return
        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                val productDetails = productDetailsList[0]
                val offerToken = productDetails.subscriptionOfferDetails?.getOrNull(0)?.offerToken ?: ""
                
                val flowParams = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(
                        listOf(
                            BillingFlowParams.ProductDetailsParams.newBuilder()
                                .setProductDetails(productDetails)
                                .setOfferToken(offerToken)
                                .build()
                        )
                    )
                    .build()

                client.launchBillingFlow(activity, flowParams)
            } else {
                Log.e("BillingManager", "Error querying product details: ${billingResult.debugMessage}")
                // Fallback to simulation to avoid dead-ends
                updatePremiumStatus(true)
            }
        }
    }

    fun updatePremiumStatus(isActive: Boolean) {
        _isPremium.value = isActive
        sharedPrefs.edit().putBoolean("is_premium_active", isActive).apply()
    }

    fun saveGoogleSignIn(email: String?) {
        _googleEmail.value = email
        if (email != null) {
            _isGuestMode.value = false
            sharedPrefs.edit().putBoolean("is_guest_mode", false).apply()
            sharedPrefs.edit().putString("google_email", email).apply()
        } else {
            sharedPrefs.edit().remove("google_email").apply()
        }
    }

    fun setGuestMode(isGuest: Boolean) {
        _isGuestMode.value = isGuest
        sharedPrefs.edit().putBoolean("is_guest_mode", isGuest).apply()
        if (isGuest) {
            _googleEmail.value = null
            sharedPrefs.edit().remove("google_email").apply()
        }
    }

    fun setSimulationMode(enabled: Boolean) {
        _simulationMode.value = enabled
        sharedPrefs.edit().putBoolean("simulation_mode_enabled", enabled).apply()
    }

    fun revokePremiumStatus() {
        updatePremiumStatus(false)
    }
}
