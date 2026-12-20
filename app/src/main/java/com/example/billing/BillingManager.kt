package com.example.billing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import com.android.billingclient.api.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class SubscriptionEntitlement(
    val email: String = "",
    val isActive: Boolean = false,
    val productId: String = "",
    val planName: String = "Free Tier",
    val purchaseTimeMs: Long = 0L,
    val expiryTimeMs: Long = 0L,
    val remainingDays: Int = 0,
    val isAutoRenewing: Boolean = false,
    val orderId: String = ""
) {
    val formattedExpiryDate: String
        get() = if (expiryTimeMs > 0L) {
            try {
                SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(expiryTimeMs))
            } catch (_: Throwable) {
                "N/A"
            }
        } else {
            "N/A"
        }
}

class BillingManager(private val context: Context) : PurchasesUpdatedListener {

    private val sharedPrefs: SharedPreferences =
        context.getSharedPreferences("aerosip_billing_prefs", Context.MODE_PRIVATE)

    private fun safeGetBoolean(key: String, default: Boolean): Boolean {
        return try {
            sharedPrefs.getBoolean(key, default)
        } catch (_: Throwable) {
            sharedPrefs.edit().remove(key).apply()
            default
        }
    }

    private fun safeGetString(key: String, default: String?): String? {
        return try {
            sharedPrefs.getString(key, default)
        } catch (_: Throwable) {
            sharedPrefs.edit().remove(key).apply()
            default
        }
    }

    private fun safeGetLong(key: String, default: Long): Long {
        return try {
            sharedPrefs.getLong(key, default)
        } catch (_: Throwable) {
            sharedPrefs.edit().remove(key).apply()
            default
        }
    }

    private fun safeGetStringSet(key: String): MutableSet<String> {
        return try {
            sharedPrefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        } catch (_: Throwable) {
            sharedPrefs.edit().remove(key).apply()
            mutableSetOf()
        }
    }

    private val _isPremium = MutableStateFlow(false)
    val isPremium: StateFlow<Boolean> = _isPremium.asStateFlow()

    private val _isGuestMode = MutableStateFlow(safeGetBoolean("is_guest_mode", false))
    val isGuestMode: StateFlow<Boolean> = _isGuestMode.asStateFlow()

    private val _googleEmail = MutableStateFlow(safeGetString("google_email", null))
    val googleEmail: StateFlow<String?> = _googleEmail.asStateFlow()

    private val _isEmailVerifiedByOAuth = MutableStateFlow(safeGetBoolean("google_email_oauth_verified", false))
    val isEmailVerifiedByOAuth: StateFlow<Boolean> = _isEmailVerifiedByOAuth.asStateFlow()

    private val _isNewAccount = MutableStateFlow(false)
    val isNewAccount: StateFlow<Boolean> = _isNewAccount.asStateFlow()

    private val _accountFirstSeenMs = MutableStateFlow(0L)
    val accountFirstSeenMs: StateFlow<Long> = _accountFirstSeenMs.asStateFlow()

    private val _entitlement = MutableStateFlow(SubscriptionEntitlement())
    val entitlement: StateFlow<SubscriptionEntitlement> = _entitlement.asStateFlow()

    private val _billingServiceConnected = MutableStateFlow(false)
    val billingServiceConnected: StateFlow<Boolean> = _billingServiceConnected.asStateFlow()

    private val _billingStatusMessage = MutableStateFlow<String?>(null)
    val billingStatusMessage: StateFlow<String?> = _billingStatusMessage.asStateFlow()

    private val _monthlyPriceLabel = MutableStateFlow(DEFAULT_MONTHLY_PRICE)
    val monthlyPriceLabel: StateFlow<String> = _monthlyPriceLabel.asStateFlow()

    private val _yearlyPriceLabel = MutableStateFlow(DEFAULT_ANNUAL_PRICE)
    val yearlyPriceLabel: StateFlow<String> = _yearlyPriceLabel.asStateFlow()

    private var billingClient: BillingClient? = null
    private var pendingCheckout: Pair<WeakReference<Activity>, String>? = null
    private val isConnecting = AtomicBoolean(false)

    companion object {
        const val SKU_MONTHLY = "premium_sip_monthly"
        const val SKU_ANNUAL = "premium_sip_annual"
        const val DEFAULT_MONTHLY_PRICE = "$4.99/mo"
        const val DEFAULT_ANNUAL_PRICE = "$39.99/yr"
        const val MS_PER_DAY = 86_400_000L
        const val MONTHLY_CYCLE_DAYS = 30
        const val ANNUAL_CYCLE_DAYS = 365
        // Sanity lower bound: Jan 1, 2020 UTC — rejects corrupt/near-zero timestamps
        private const val MIN_VALID_EPOCH_MS = 1_577_836_800_000L
        // Reject timestamps more than 2 days in the future due to corrupt prefs
        private const val MAX_FUTURE_SKEW_MS = 2L * MS_PER_DAY

        fun normalizeEmail(email: String?): String = email?.trim()?.lowercase(Locale.US).orEmpty()

        fun hashEmail(email: String): String {
            val bytes = MessageDigest.getInstance("SHA-256")
                .digest(normalizeEmail(email).toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }.take(32)
        }

        fun planDisplayName(productId: String): String = when (productId) {
            SKU_MONTHLY -> "AeroSIP Pro Monthly"
            SKU_ANNUAL -> "AeroSIP Pro Annual"
            else -> "Free Ad-Supported Tier"
        }

        /**
         * Verifies whether a Play Store [Purchase] belongs to the active signed-in email.
         * Purchases that include an `obfuscatedAccountId` must strictly match the active email hash.
         * Purchases redeemed outside in-app checkout (null/blank `obfuscatedAccountId`) are only
         * attributed when the email was verified through Google Sign-In OAuth (never manual input).
         */
        fun doesPurchaseMatchAccount(
            obfuscatedAccountId: String?,
            currentEmailHash: String,
            isEmailVerifiedByOAuth: Boolean
        ): Boolean {
            if (currentEmailHash.isBlank()) return false
            if (!obfuscatedAccountId.isNullOrBlank()) {
                return obfuscatedAccountId == currentEmailHash
            }
            return isEmailVerifiedByOAuth
        }

        /**
         * Calculates subscription expiry timestamp & remaining days from Play Purchase metadata
         * in O(1) time with strict timestamp sanity bounds so corrupted values can never loop or overflow.
         */
        fun computeValidity(
            productId: String,
            purchaseTimeMs: Long,
            isAutoRenewing: Boolean,
            nowMs: Long = System.currentTimeMillis()
        ): Pair<Long, Int> {
            if (productId != SKU_MONTHLY && productId != SKU_ANNUAL) return 0L to 0
            if (purchaseTimeMs < MIN_VALID_EPOCH_MS || purchaseTimeMs > nowMs + MAX_FUTURE_SKEW_MS) {
                return 0L to 0
            }
            val cycleDays = if (productId == SKU_ANNUAL) ANNUAL_CYCLE_DAYS else MONTHLY_CYCLE_DAYS
            val cycleMs = cycleDays * MS_PER_DAY
            var expiryMs = purchaseTimeMs + cycleMs
            if (isAutoRenewing && expiryMs <= nowMs) {
                val elapsedAfterFirstCycle = nowMs - expiryMs
                val extraCycles = (elapsedAfterFirstCycle / cycleMs) + 1L
                expiryMs += extraCycles * cycleMs
            }
            val diff = (expiryMs - nowMs).coerceAtLeast(0L)
            val remainingDays = if (diff == 0L) {
                0
            } else {
                ((diff + MS_PER_DAY - 1L) / MS_PER_DAY).coerceIn(0L, 3650L).toInt()
            }
            return expiryMs to remainingDays
        }
    }

    init {
        restoreCachedSessionState()
        setupBillingClient()
    }

    private fun restoreCachedSessionState() {
        val savedEmail = normalizeEmail(_googleEmail.value)
        if (savedEmail.isNotBlank()) {
            val hash = hashEmail(savedEmail)
            _accountFirstSeenMs.value = safeGetLong("first_seen_$hash", 0L).coerceAtLeast(0L)
            _isNewAccount.value = false // Saved across sessions -> returning account
            loadPersistedEntitlementForEmail(savedEmail)
        } else {
            _isPremium.value = false
            _entitlement.value = SubscriptionEntitlement()
        }
    }

    private fun setupBillingClient() {
        try {
            billingClient = BillingClient.newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build()
                )
                .build()

            connectToPlayBilling()
        } catch (e: Exception) {
            Log.e("BillingManager", "Failed to initialize Play BillingClient", e)
            _billingServiceConnected.value = false
        }
    }

    private fun connectToPlayBilling() {
        val client = billingClient ?: return
        if (_billingServiceConnected.value || !isConnecting.compareAndSet(false, true)) return
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    isConnecting.set(false)
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        _billingServiceConnected.value = true
                        queryPurchasesAsync()
                        queryProductPricingAsync()
                        val queued = pendingCheckout
                        pendingCheckout = null
                        val act = queued?.first?.get()
                        if (queued != null && act != null && !act.isFinishing && !act.isDestroyed) {
                            launchBillingFlow(act, queued.second)
                        }
                    } else {
                        _billingServiceConnected.value = false
                        pendingCheckout = null
                        Log.w("BillingManager", "Billing setup unavailable: ${billingResult.debugMessage}")
                    }
                }

                override fun onBillingServiceDisconnected() {
                    isConnecting.set(false)
                    _billingServiceConnected.value = false
                    Log.w("BillingManager", "Play Billing service disconnected.")
                }
            })
        } catch (t: Throwable) {
            isConnecting.set(false)
            _billingServiceConnected.value = false
            Log.w("BillingManager", "Billing connection attempt failed: ${t.message}")
        }
    }

    fun clearStatusMessage() {
        _billingStatusMessage.value = null
    }

    /**
     * Fetches localized Google Play subscription pricing so the paywall reflects the user's currency.
     */
    fun queryProductPricingAsync() {
        val client = billingClient ?: return
        if (!_billingServiceConnected.value) return

        val productList = listOf(SKU_MONTHLY, SKU_ANNUAL).map { sku ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(sku)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val detailsList = productDetailsResult.productDetailsList
                detailsList.forEach { details ->
                    val formatted = details.subscriptionOfferDetails
                        ?.firstOrNull()
                        ?.pricingPhases
                        ?.pricingPhaseList
                        ?.lastOrNull()
                        ?.formattedPrice
                        .orEmpty()
                    if (formatted.isNotBlank()) {
                        when (details.productId) {
                            SKU_MONTHLY -> _monthlyPriceLabel.value = "$formatted/mo"
                            SKU_ANNUAL -> _yearlyPriceLabel.value = "$formatted/yr"
                        }
                    }
                }
            }
        }
    }

    /**
     * Queries active subscriptions from Google Play Store and matches against the signed-in Google email.
     */
    fun queryPurchasesAsync(notifyUserIfEmpty: Boolean = false) {
        val currentEmail = normalizeEmail(_googleEmail.value)
        val client = billingClient
        if (client == null || !_billingServiceConnected.value) {
            // Revalidate persisted entitlement clock for the currently signed-in account even offline
            if (currentEmail.isNotBlank()) {
                loadPersistedEntitlementForEmail(currentEmail)
            }
            if (notifyUserIfEmpty) {
                _billingStatusMessage.value = if (currentEmail.isBlank()) {
                    "Sign in with your Google account to sync and restore subscriptions."
                } else if (_entitlement.value.isActive) {
                    "Restored ${_entitlement.value.planName} (${_entitlement.value.remainingDays} days remaining) for $currentEmail."
                } else {
                    "Google Play Billing unavailable offline. Connect to Play Services to fetch merchant receipt."
                }
            }
            // Attempt background reconnect on resume or manual restore whenever disconnected
            if (client != null) {
                connectToPlayBilling()
            }
            return
        }

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        client.queryPurchasesAsync(params) { billingResult, purchaseList ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                applyMerchantPurchases(
                    currentEmail = currentEmail,
                    purchases = purchaseList,
                    notifyUserIfEmpty = notifyUserIfEmpty,
                    isAuthoritativeSnapshot = true
                )
            } else {
                Log.e("BillingManager", "Failed querying purchases: ${billingResult.debugMessage}")
                if (notifyUserIfEmpty) {
                    _billingStatusMessage.value = "Unable to verify purchases: ${billingResult.debugMessage}"
                }
            }
        }
    }

    internal fun applyMerchantPurchases(
        currentEmail: String,
        purchases: List<Purchase>,
        notifyUserIfEmpty: Boolean,
        isAuthoritativeSnapshot: Boolean = false
    ) {
        if (currentEmail.isBlank()) {
            _isPremium.value = false
            _entitlement.value = SubscriptionEntitlement()
            return
        }

        val currentHash = hashEmail(currentEmail)
        var matchedPurchase: Purchase? = null
        var matchedSku = ""

        for (purchase in purchases) {
            if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED) {
                val obfuscatedId = purchase.accountIdentifiers?.obfuscatedAccountId
                val belongsToEmail = doesPurchaseMatchAccount(
                    obfuscatedAccountId = obfuscatedId,
                    currentEmailHash = currentHash,
                    isEmailVerifiedByOAuth = _isEmailVerifiedByOAuth.value
                )
                if (belongsToEmail) {
                    val sku = purchase.products.firstOrNull { it == SKU_MONTHLY || it == SKU_ANNUAL }
                    if (sku != null) {
                        matchedPurchase = purchase
                        matchedSku = sku
                        if (!purchase.isAcknowledged) {
                            acknowledgePurchase(purchase)
                        }
                        break
                    }
                }
            }
        }

        if (matchedPurchase != null) {
            recordVerifiedSubscription(
                email = currentEmail,
                productId = matchedSku,
                purchaseTimeMs = matchedPurchase.purchaseTime.takeIf { it >= MIN_VALID_EPOCH_MS } ?: System.currentTimeMillis(),
                isAutoRenewing = matchedPurchase.isAutoRenewing,
                orderId = matchedPurchase.orderId.orEmpty()
            )
            if (notifyUserIfEmpty) {
                val ent = _entitlement.value
                _billingStatusMessage.value =
                    "${ent.planName} active for $currentEmail (${ent.remainingDays} days remaining, valid until ${ent.formattedExpiryDate})."
            }
        } else {
            if (isAuthoritativeSnapshot) {
                clearCachedEntitlementForEmail(currentEmail)
                _entitlement.value = SubscriptionEntitlement(email = currentEmail)
                _isPremium.value = false
            } else {
                loadPersistedEntitlementForEmail(currentEmail)
            }
            if (notifyUserIfEmpty) {
                val ent = _entitlement.value
                _billingStatusMessage.value = if (ent.isActive) {
                    "Active ${ent.planName} synced for $currentEmail (${ent.remainingDays} days left)."
                } else {
                    "No active Play subscription found for $currentEmail. Using Free Ad-Supported Tier."
                }
            }
        }
    }

    private fun acknowledgePurchase(purchase: Purchase) {
        val client = billingClient ?: return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()

        client.acknowledgePurchase(params) { billingResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d("BillingManager", "Purchase acknowledged with store billing.")
            } else {
                Log.e("BillingManager", "Failed to acknowledge purchase: ${billingResult.debugMessage}")
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        val currentEmail = normalizeEmail(_googleEmail.value)
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases.isNullOrEmpty()) return
                val hasPending = purchases.any { it.purchaseState == Purchase.PurchaseState.PENDING }
                if (hasPending) {
                    _billingStatusMessage.value = "Purchase is pending payment confirmation in Google Play."
                }
                if (currentEmail.isNotBlank()) {
                    applyMerchantPurchases(
                        currentEmail = currentEmail,
                        purchases = purchases,
                        notifyUserIfEmpty = false,
                        isAuthoritativeSnapshot = false
                    )
                    if (_isPremium.value) {
                        val ent = _entitlement.value
                        _billingStatusMessage.value =
                            "Google Play confirmed ${ent.planName} for $currentEmail (${ent.remainingDays} days valid)."
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _billingStatusMessage.value = "Purchase canceled."
            }
            else -> {
                _billingStatusMessage.value = "Google Play checkout error: ${billingResult.debugMessage}"
                Log.e("BillingManager", "Purchase failed: ${billingResult.debugMessage}")
            }
        }
    }

    /**
     * Launches Google Play Merchant subscription flow bound via obfuscatedAccountId to the signed-in Google email.
     */
    fun launchBillingFlow(activity: Activity, productId: String) {
        val email = normalizeEmail(_googleEmail.value)
        if (email.isBlank()) {
            _billingStatusMessage.value =
                "Please sign in with your Google email first so your subscription validity is linked to your account."
            return
        }

        val client = billingClient
        if (client == null || !_billingServiceConnected.value) {
            pendingCheckout = WeakReference(activity) to productId
            _billingStatusMessage.value =
                "Connecting to Google Play Merchant Checkout for $email..."
            connectToPlayBilling()
            return
        }

        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        val activityRef = WeakReference(activity)
        client.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
            val productDetailsList = productDetailsResult.productDetailsList
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && productDetailsList.isNotEmpty()) {
                val productDetails = productDetailsList[0]
                val offerToken = productDetails.subscriptionOfferDetails?.getOrNull(0)?.offerToken.orEmpty()
                if (offerToken.isBlank()) {
                    _billingStatusMessage.value = "Subscription offer not configured for $productId."
                    return@queryProductDetailsAsync
                }

                val flowParams = BillingFlowParams.newBuilder()
                    .setObfuscatedAccountId(hashEmail(email))
                    .setProductDetailsParamsList(
                        listOf(
                            BillingFlowParams.ProductDetailsParams.newBuilder()
                                .setProductDetails(productDetails)
                                .setOfferToken(offerToken)
                                .build()
                        )
                    )
                    .build()

                val targetActivity = activityRef.get()
                if (targetActivity != null && !targetActivity.isFinishing && !targetActivity.isDestroyed) {
                    // Play Billing requires launchBillingFlow to execute on the main UI thread
                    targetActivity.runOnUiThread {
                        if (!targetActivity.isFinishing && !targetActivity.isDestroyed) {
                            try {
                                client.launchBillingFlow(targetActivity, flowParams)
                            } catch (t: Throwable) {
                                _billingStatusMessage.value = "Unable to open Google Play Checkout: ${t.message}"
                            }
                        }
                    }
                }
            } else {
                Log.e("BillingManager", "Error querying product details: ${billingResult.debugMessage}")
                _billingStatusMessage.value =
                    "Google Play SKU '$productId' not found on Play Console yet (${billingResult.debugMessage})."
            }
        }
    }

    /**
     * Signs in or switches Google account email, detects New vs Returning account,
     * and reloads subscription validity + remaining days linked to that email.
     */
    fun saveGoogleSignIn(
        email: String?,
        nowMs: Long = System.currentTimeMillis(),
        verifiedByGoogleAuth: Boolean = true
    ) {
        val normalized = normalizeEmail(email)
        if (normalized.isNotBlank()) {
            val hash = hashEmail(normalized)
            val knownAccounts = safeGetStringSet("known_google_accounts")
            val isNew = !knownAccounts.contains(normalized)
            val firstSeen = if (isNew) {
                knownAccounts.add(normalized)
                nowMs
            } else {
                safeGetLong("first_seen_$hash", nowMs).takeIf { it > 0L } ?: nowMs
            }

            sharedPrefs.edit()
                .putBoolean("is_guest_mode", false)
                .putString("google_email", normalized)
                .putBoolean("google_email_oauth_verified", verifiedByGoogleAuth)
                .putStringSet("known_google_accounts", knownAccounts)
                .putLong("first_seen_$hash", firstSeen)
                .apply()

            _googleEmail.value = normalized
            _isEmailVerifiedByOAuth.value = verifiedByGoogleAuth
            _isGuestMode.value = false
            _isNewAccount.value = isNew
            _accountFirstSeenMs.value = firstSeen

            loadPersistedEntitlementForEmail(normalized, nowMs)
        } else {
            sharedPrefs.edit()
                .remove("google_email")
                .remove("google_email_oauth_verified")
                .apply()
            _googleEmail.value = null
            _isEmailVerifiedByOAuth.value = false
            _isNewAccount.value = false
            _accountFirstSeenMs.value = 0L
            _isPremium.value = false
            _entitlement.value = SubscriptionEntitlement()
        }
    }

    /**
     * Persists a verified subscription entitlement for a specific normalized email
     * so re-signing in with the same email continues the subscription accurately.
     */
    fun recordVerifiedSubscription(
        email: String,
        productId: String,
        purchaseTimeMs: Long,
        isAutoRenewing: Boolean,
        orderId: String = "",
        nowMs: Long = System.currentTimeMillis()
    ) {
        val normalized = normalizeEmail(email)
        if (normalized.isBlank()) return
        val hash = hashEmail(normalized)
        val (expiryMs, remainingDays) = computeValidity(productId, purchaseTimeMs, isAutoRenewing, nowMs)
        val stillActive = expiryMs > nowMs && remainingDays > 0

        val knownAccounts = safeGetStringSet("known_google_accounts")
        knownAccounts.add(normalized)
        val firstSeen = safeGetLong("first_seen_$hash", purchaseTimeMs.coerceAtMost(nowMs))
            .takeIf { it > 0L } ?: nowMs

        sharedPrefs.edit()
            .putStringSet("known_google_accounts", knownAccounts)
            .putLong("first_seen_$hash", firstSeen)
            .putString("sub_sku_$hash", productId)
            .putLong("sub_purchase_ms_$hash", purchaseTimeMs)
            .putLong("sub_expiry_ms_$hash", expiryMs)
            .putBoolean("sub_autorenew_$hash", isAutoRenewing)
            .putString("sub_order_$hash", orderId)
            .apply()

        if (normalizeEmail(_googleEmail.value) == normalized) {
            val ent = SubscriptionEntitlement(
                email = normalized,
                isActive = stillActive,
                productId = if (stillActive) productId else "",
                planName = if (stillActive) planDisplayName(productId) else "Free Ad-Supported Tier",
                purchaseTimeMs = purchaseTimeMs,
                expiryTimeMs = expiryMs,
                remainingDays = remainingDays,
                isAutoRenewing = isAutoRenewing,
                orderId = orderId
            )
            val verifiedActive = stillActive && com.example.security.AppIntegrityGuard.isGenuineBuild(context)
            _entitlement.value = ent.copy(isActive = verifiedActive)
            _isPremium.value = verifiedActive
        }
    }

    fun loadPersistedEntitlementForEmail(
        email: String,
        nowMs: Long = System.currentTimeMillis()
    ): SubscriptionEntitlement {
        val normalized = normalizeEmail(email)
        if (normalized.isBlank()) {
            val empty = SubscriptionEntitlement()
            _entitlement.value = empty
            _isPremium.value = false
            return empty
        }
        val hash = hashEmail(normalized)
        val sku = safeGetString("sub_sku_$hash", null).orEmpty()
        val purchaseMs = safeGetLong("sub_purchase_ms_$hash", 0L)
        val isAutoRenew = safeGetBoolean("sub_autorenew_$hash", false)
        val orderId = safeGetString("sub_order_$hash", "").orEmpty()

        val (computedExpiryMs, remainingDays) = computeValidity(sku, purchaseMs, isAutoRenew, nowMs)
        val active = sku.isNotBlank() && computedExpiryMs > nowMs && remainingDays > 0

        // Self-heal corrupted subscription metadata if SKU exists but timestamp/SKU is invalid
        if (sku.isNotBlank() && computedExpiryMs == 0L) {
            clearCachedEntitlementForEmail(normalized)
        }

        val ent = SubscriptionEntitlement(
            email = normalized,
            isActive = active,
            productId = if (active) sku else "",
            planName = if (active) planDisplayName(sku) else "Free Ad-Supported Tier",
            purchaseTimeMs = if (computedExpiryMs > 0L) purchaseMs else 0L,
            expiryTimeMs = computedExpiryMs,
            remainingDays = remainingDays,
            isAutoRenewing = isAutoRenew,
            orderId = orderId
        )
        val verifiedActive = active && com.example.security.AppIntegrityGuard.isGenuineBuild(context)
        _entitlement.value = ent.copy(isActive = verifiedActive)
        _isPremium.value = verifiedActive
        return ent.copy(isActive = verifiedActive)
    }

    fun setGuestMode(isGuest: Boolean) {
        _isGuestMode.value = isGuest
        sharedPrefs.edit().putBoolean("is_guest_mode", isGuest).apply()
        if (isGuest) {
            saveGoogleSignIn(null)
        }
    }

    /**
     * Signs out the active Google account while keeping previously recorded Play entitlement
     * cached per-email hash so re-signing in restores remaining Pro days automatically.
     */
    fun signOut() {
        _isGuestMode.value = false
        sharedPrefs.edit().putBoolean("is_guest_mode", false).apply()
        saveGoogleSignIn(null)
        _billingStatusMessage.value = "Signed out of Google account. Sign back in anytime to restore your plan."
    }

    fun getPlaySubscriptionManagementUrl(productId: String = _entitlement.value.productId): String {
        val packageName = Uri.encode(context.packageName)
        return if (productId.isNotBlank()) {
            "https://play.google.com/store/account/subscriptions?sku=${Uri.encode(productId)}&package=$packageName"
        } else {
            "https://play.google.com/store/account/subscriptions?package=$packageName"
        }
    }

    fun openPlaySubscriptionManagement(activity: Activity?) {
        val url = getPlaySubscriptionManagementUrl()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            (activity ?: context).startActivity(intent)
        } catch (_: Exception) {
            _billingStatusMessage.value = "Open Google Play Store → Payments & subscriptions to manage your plan."
        }
    }

    private fun clearCachedEntitlementForEmail(normalizedEmail: String) {
        val hash = hashEmail(normalizedEmail)
        sharedPrefs.edit()
            .remove("sub_sku_$hash")
            .remove("sub_purchase_ms_$hash")
            .remove("sub_expiry_ms_$hash")
            .remove("sub_autorenew_$hash")
            .remove("sub_order_$hash")
            .apply()
    }

    fun updatePremiumStatus(isActive: Boolean) {
        val email = normalizeEmail(_googleEmail.value)
        val verifiedActive = isActive && com.example.security.AppIntegrityGuard.isGenuineBuild(context)
        _isPremium.value = verifiedActive
        if (!verifiedActive && email.isNotBlank()) {
            clearCachedEntitlementForEmail(email)
            _entitlement.value = SubscriptionEntitlement(email = email)
        }
    }

    fun destroy() {
        pendingCheckout = null
        isConnecting.set(false)
        try {
            billingClient?.endConnection()
        } catch (_: Throwable) {}
        billingClient = null
        _billingServiceConnected.value = false
    }
}
