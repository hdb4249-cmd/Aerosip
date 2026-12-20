package com.example

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.billing.BillingManager
import com.example.billing.FeatureTier
import com.example.billing.FeatureTierCatalog
import com.example.data.RecordingRetentionManager
import com.example.ui.AeroSipApp
import com.example.ui.MainViewModel
import com.example.ui.components.AD_REFRESH_INTERVAL_MS
import com.example.ui.components.AdBannerBar
import com.example.ui.components.CallDiagnosticsChartOverlay
import com.example.ui.components.CallHealthTier
import com.example.ui.components.classifyCallHealth
import com.example.ui.dialogs.PbxImportDialog
import com.example.ui.screens.GoogleSignInScreen
import com.example.ui.screens.PremiumCenterScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.voip.CallQualityStats
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MonetizationAndDiagnosticsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val viewModelStores = mutableListOf<ViewModelStore>()

    private fun createManagedViewModel(app: Application): MainViewModel {
        val store = ViewModelStore()
        viewModelStores.add(store)
        return ViewModelProvider(
            store,
            ViewModelProvider.AndroidViewModelFactory(app)
        )[MainViewModel::class.java]
    }

    @After
    fun tearDownViewModels() {
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
    }

    @Test
    fun callHealthClassificationDetectsJitterLatencyAndPacketLoss() {
        assertEquals(
            CallHealthTier.EXCELLENT,
            classifyCallHealth(CallQualityStats(jitterMs = 4f, packetLossPct = 0f, roundTripTimeMs = 20f))
        )
        assertEquals(
            CallHealthTier.GOOD,
            classifyCallHealth(CallQualityStats(jitterMs = 15f, packetLossPct = 0.5f, roundTripTimeMs = 70f))
        )
        assertEquals(
            CallHealthTier.FAIR,
            classifyCallHealth(CallQualityStats(jitterMs = 30f, packetLossPct = 1.5f, roundTripTimeMs = 160f))
        )
        assertEquals(
            CallHealthTier.POOR,
            classifyCallHealth(CallQualityStats(jitterMs = 55f, packetLossPct = 4.0f, roundTripTimeMs = 280f))
        )
    }

    @Test
    fun callDiagnosticsOverlayRendersAndCollapsesCharts() {
        val sampleStats = CallQualityStats(
            codec = "OPUS",
            mosRating = 4.6f,
            jitterMs = 6.5f,
            packetLossPct = 0.2f,
            bitrateKbps = 48f,
            roundTripTimeMs = 24f,
            encryption = "SRTP"
        )
        val history = listOf(
            sampleStats.copy(jitterMs = 4.0f, roundTripTimeMs = 18f, packetLossPct = 0.0f),
            sampleStats.copy(jitterMs = 6.5f, roundTripTimeMs = 24f, packetLossPct = 0.2f),
            sampleStats.copy(jitterMs = 5.1f, roundTripTimeMs = 21f, packetLossPct = 0.1f)
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                CallDiagnosticsChartOverlay(
                    latestStats = sampleStats,
                    history = history
                )
            }
        }

        composeTestRule.onNodeWithTag("call_diagnostics_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chart_latency").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chart_jitter").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chart_packet_loss").assertIsDisplayed()

        // Collapse charts
        composeTestRule.onNodeWithTag("toggle_call_charts_button").performClick()
        assertEquals(0, composeTestRule.onAllNodesWithTag("chart_latency").fetchSemanticsNodes().size)
    }

    @Test
    fun recordingQualityAndThirtyDayPurgePolicyWorkAccurately() {
        val nowMs = 1_750_000_000_000L
        val fileName = RecordingRetentionManager.buildRecordingFileName(
            RecordingRetentionManager.QUALITY_STUDIO_HD_48K,
            nowMs
        )
        assertTrue(fileName.contains("hd48k"))
        assertEquals("48 kHz HD", RecordingRetentionManager.parseQualityBadge(fileName))
        assertEquals(48000, RecordingRetentionManager.sampleRateForQuality(RecordingRetentionManager.QUALITY_STUDIO_HD_48K))

        val day29 = nowMs - 29L * RecordingRetentionManager.MS_PER_DAY
        val day31 = nowMs - 31L * RecordingRetentionManager.MS_PER_DAY
        assertFalse(RecordingRetentionManager.isExpired(day29, 30, nowMs))
        assertTrue(RecordingRetentionManager.isExpired(day31, 30, nowMs))
        assertFalse(RecordingRetentionManager.isExpired(day31, 0, nowMs)) // Keep Forever never expires

        // Verify actual purge deletes expired recording files on disk
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recDir = File(app.filesDir, "recordings")
        recDir.mkdirs()
        recDir.listFiles()?.forEach { it.delete() }

        val oldFile = File(recDir, "call_wb16k_old.wav").apply {
            writeBytes(ByteArray(32000))
            setLastModified(System.currentTimeMillis() - 35L * RecordingRetentionManager.MS_PER_DAY)
        }
        val freshFile = File(recDir, "call_std8k_fresh.wav").apply {
            writeBytes(ByteArray(16000))
            setLastModified(System.currentTimeMillis() - 2L * RecordingRetentionManager.MS_PER_DAY)
        }

        val vm = createManagedViewModel(app)
        vm.selectRecordingRetentionDays(30)
        val deadline = System.currentTimeMillis() + 5000L
        while (oldFile.exists() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
        }

        assertFalse("Expired 35-day-old file should be purged", oldFile.exists())
        assertTrue("Recent 2-day-old file should be retained", freshFile.exists())
        freshFile.delete()
    }

    @Test
    fun googleAccountRecognizesNewVsReturningAndContinuesSubscription() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val billing = BillingManager(app)
        val nowMs = 1_750_000_000_000L

        // 1. First sign-in detects New Account
        billing.saveGoogleSignIn("Alice@Gmail.com", nowMs = nowMs)
        assertEquals("alice@gmail.com", billing.googleEmail.value)
        assertTrue("First sign-in should be flagged as New Account", billing.isNewAccount.value)
        assertFalse(billing.isPremium.value)

        // 2. Purchasing Monthly Pro binds 30-day validity to alice@gmail.com
        val purchaseTime = nowMs - (10L * BillingManager.MS_PER_DAY)
        billing.recordVerifiedSubscription(
            email = "alice@gmail.com",
            productId = BillingManager.SKU_MONTHLY,
            purchaseTimeMs = purchaseTime,
            isAutoRenewing = false,
            orderId = "GPA.1234-5678",
            nowMs = nowMs
        )
        assertTrue(billing.isPremium.value)
        assertEquals(20, billing.entitlement.value.remainingDays)
        assertEquals("AeroSIP Pro Monthly", billing.entitlement.value.planName)

        // 3. Switching to a new unsubscribed Google email keeps accounts isolated
        billing.saveGoogleSignIn("bob@gmail.com", nowMs = nowMs)
        assertTrue(billing.isNewAccount.value)
        assertFalse(billing.isPremium.value)

        // 4. Re-logging in with Alice's same email recognizes Returning Account & restores 20 days
        billing.saveGoogleSignIn("alice@gmail.com", nowMs = nowMs)
        assertFalse("Re-login should be flagged as Returning Account", billing.isNewAccount.value)
        assertTrue(billing.isPremium.value)
        assertEquals(20, billing.entitlement.value.remainingDays)

        // Clean up
        billing.updatePremiumStatus(false)
        billing.saveGoogleSignIn(null)
    }

    @Test
    fun freeTierEnforcesDailyLimitedQuotasAndDisplaysBannerAdsUntilPro() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("aerosip_settings_prefs", 0).edit().clear().commit()
        app.getSharedPreferences("aerosip_billing_prefs", 0).edit().clear().commit()

        val vm = createManagedViewModel(app)
        assertFalse(vm.isPremiumActive)

        // Free quota allows 5 network probes per day, then gates 6th to PremiumCenter
        repeat(FeatureTierCatalog.FREE_DAILY_PROBES_LIMIT) {
            assertTrue("Probe #$it should be allowed on Free tier", vm.consumeNetworkProbeQuota())
        }
        assertEquals(0, vm.remainingFreeProbesToday())
        assertFalse("6th probe should be blocked on Free tier", vm.consumeNetworkProbeQuota())
        assertEquals("PremiumCenter", vm.currentScreen)

        // Banner Ad visible in Free Mode, hidden in Pro Mode
        composeTestRule.setContent {
            MyApplicationTheme {
                AdBannerBar(
                    isPremiumActive = vm.isPremiumActive,
                    onUpgradeClick = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("free_tier_banner_ad").assertIsDisplayed()

        // Feature classification catalog contains Free, Limited, and Pro tiers
        assertTrue(FeatureTierCatalog.features.any { it.tier == FeatureTier.FREE_UNLIMITED })
        assertTrue(FeatureTierCatalog.features.any { it.tier == FeatureTier.FREE_LIMITED })
        assertTrue(FeatureTierCatalog.features.any { it.tier == FeatureTier.PRO_ONLY })
    }

    @Test
    fun adBannerBarRotatesEvery45SecondsWhenVisibleAndPausesWhenHiddenOrPro() {
        assertEquals(45_000L, AD_REFRESH_INTERVAL_MS)

        val isVisibleState = mutableStateOf(true)
        val isPremiumState = mutableStateOf(false)
        var refreshCount = 0

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            MyApplicationTheme {
                AdBannerBar(
                    isPremiumActive = isPremiumState.value,
                    isVisible = isVisibleState.value,
                    refreshIntervalMs = AD_REFRESH_INTERVAL_MS,
                    onAdRefreshRequested = { refreshCount += 1 },
                    onUpgradeClick = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Before 45s elapses, no scheduled rotation has fired yet
        composeTestRule.mainClock.advanceTimeBy(44_000L)
        composeTestRule.waitForIdle()
        assertEquals(0, refreshCount)

        // Crossing 45s triggers the first automatic ad rotation
        composeTestRule.mainClock.advanceTimeBy(2_000L)
        composeTestRule.waitForIdle()
        assertEquals(1, refreshCount)

        // Another 45s triggers the second rotation
        composeTestRule.mainClock.advanceTimeBy(45_000L)
        composeTestRule.waitForIdle()
        assertEquals(2, refreshCount)

        // Pausing visibility (e.g., active call or open drawer) suspends rotations
        isVisibleState.value = false
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(90_000L)
        composeTestRule.waitForIdle()
        assertEquals(2, refreshCount)

        // Upgrading to Pro hides the ad bar and stops rotations
        isVisibleState.value = true
        isPremiumState.value = true
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(90_000L)
        composeTestRule.waitForIdle()
        assertEquals(2, refreshCount)
        assertEquals(0, composeTestRule.onAllNodesWithTag("free_tier_banner_ad").fetchSemanticsNodes().size)
    }

    @Test
    fun contactsSearchBarRendersPlaceholderUnclippedAndDrawerOpensCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = createManagedViewModel(app).apply {
            currentScreen = "Main"
            activeTab = 1
            searchQuery = ""
        }

        composeTestRule.setContent {
            MyApplicationTheme {
                AeroSipApp(viewModel = vm)
            }
        }

        composeTestRule.onNodeWithText("Search VoIP directory...").assertIsDisplayed()
        composeTestRule.onNodeWithTag("directory_search_input").assertIsDisplayed()

        // Entering search text exposes the clear button and updates ViewModel query
        composeTestRule.onNodeWithTag("directory_search_input").performTextInput("Alice")
        assertEquals("Alice", vm.searchQuery)
        composeTestRule.onNodeWithTag("clear_search_button").assertIsDisplayed()

        // Clearing search empties query again
        composeTestRule.onNodeWithTag("clear_search_button").performClick()
        assertEquals("", vm.searchQuery)

        // Opening side drawer closes soft keyboard & displays drawer header and top actions
        composeTestRule.onNodeWithTag("open_drawer_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("No Active SIP Line").assertIsDisplayed()
        composeTestRule.onNodeWithTag("drawer_settings").assertIsDisplayed()
    }

    @Test
    fun googleSignOutPreservesEntitlementForReLoginAndRendersProManagementCard() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("aerosip_settings_prefs", 0).edit().clear().commit()
        app.getSharedPreferences("aerosip_billing_prefs", 0).edit().clear().commit()

        val vm = createManagedViewModel(app)
        val nowMs = System.currentTimeMillis()
        vm.billingManager.saveGoogleSignIn("pro.user@gmail.com", nowMs = nowMs)
        vm.billingManager.recordVerifiedSubscription(
            email = "pro.user@gmail.com",
            productId = BillingManager.SKU_ANNUAL,
            purchaseTimeMs = nowMs - (15L * BillingManager.MS_PER_DAY),
            isAutoRenewing = true,
            orderId = "GPA.9999-0001",
            nowMs = nowMs
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                when (vm.currentScreen) {
                    "GoogleSignIn" -> GoogleSignInScreen(viewModel = vm)
                    else -> PremiumCenterScreen(viewModel = vm)
                }
            }
        }
        vm.currentScreen = "PremiumCenter"
        composeTestRule.waitUntil(3_000L) { vm.isPremiumActive }
        composeTestRule.waitForIdle()

        // Active Pro shows Management Card and hides Paywall/Evaluation card
        composeTestRule.onNodeWithTag("active_pro_management_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("manage_play_subscription_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("premium_signout_button").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("subscribe_pro_button").fetchSemanticsNodes().size)

        // Signing out navigates to GoogleSignIn and clears active email without erasing saved receipt
        composeTestRule.onNodeWithTag("premium_signout_button").performClick()
        composeTestRule.waitUntil(3_000L) { !vm.isPremiumActive && vm.googleEmail == null }
        composeTestRule.waitForIdle()
        assertEquals("GoogleSignIn", vm.currentScreen)
        assertNull(vm.googleEmail)
        assertFalse(vm.isPremiumActive)

        // Re-signing in via billing manager restores Pro entitlement
        vm.billingManager.saveGoogleSignIn("pro.user@gmail.com", nowMs = nowMs)
        composeTestRule.waitUntil(3_000L) { vm.isPremiumActive }
        composeTestRule.waitForIdle()
        assertTrue(vm.isPremiumActive)
        composeTestRule.onNodeWithTag("signed_in_account_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_signout_button").performScrollTo().assertIsDisplayed()

        vm.billingManager.updatePremiumStatus(false)
        vm.billingManager.signOut()
    }

    @Test
    fun pbxImportDialogSupportsAllThreeFormatsAndSafeQuotaPrecheck() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("aerosip_settings_prefs", 0).edit().clear().commit()
        val vm = createManagedViewModel(app)

        assertTrue(vm.hasRemainingPbxImportQuota())
        composeTestRule.setContent {
            MyApplicationTheme {
                PbxImportDialog(viewModel = vm, onDismiss = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PJSIP INI").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sofia XML").assertIsDisplayed()
        composeTestRule.onNodeWithText("Tenant XML").assertIsDisplayed()

        // Switch to Tenant XML and parse FusionPBX sample
        composeTestRule.onNodeWithText("Tenant XML").performClick()
        composeTestRule.onNodeWithText("Parse & Validate").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Discovered Endpoints (2) - FusionPBX Multi-Tenant").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun standaloneSettingsScreenRendersBackHeaderAndGuestSignInFlowWorks() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("aerosip_settings_prefs", 0).edit().clear().commit()
        app.getSharedPreferences("aerosip_billing_prefs", 0).edit().clear().commit()
        val vm = createManagedViewModel(app)
        vm.currentScreen = "Main"
        vm.navigateToScreen("Settings")

        composeTestRule.setContent {
            MyApplicationTheme {
                when (vm.currentScreen) {
                    "Settings" -> SettingsScreen(viewModel = vm)
                    "GoogleSignIn" -> GoogleSignInScreen(viewModel = vm)
                    else -> Unit
                }
            }
        }
        composeTestRule.waitForIdle()

        // Standalone Settings shows header + back button
        composeTestRule.onNodeWithTag("settings_back_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Settings & Accounts").assertIsDisplayed()

        // Clicking back returns to Main
        composeTestRule.onNodeWithTag("settings_back_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("Main", vm.currentScreen)

        // Switching to GoogleSignIn and entering Guest Mode sets guest flag and navigates to Main
        vm.navigateToScreen("GoogleSignIn")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("continue_guest_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertTrue(vm.isGuestMode)
        assertEquals("Main", vm.currentScreen)
    }

    @Test
    fun authoritativeEmptyPlaySyncRevokesCanceledAutoRenewingSubscription() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("aerosip_billing_prefs", 0).edit().clear().commit()
        val billing = BillingManager(app)
        val nowMs = System.currentTimeMillis()
        val expiredStart = nowMs - (45L * BillingManager.MS_PER_DAY)

        billing.saveGoogleSignIn("lapsed.user@gmail.com", nowMs = nowMs)
        billing.recordVerifiedSubscription(
            email = "lapsed.user@gmail.com",
            productId = BillingManager.SKU_MONTHLY,
            purchaseTimeMs = expiredStart,
            isAutoRenewing = true,
            orderId = "GPA.OLD-1234",
            nowMs = nowMs
        )
        assertTrue("Cached auto-renew entitlement starts active", billing.isPremium.value)

        // Non-authoritative partial update keeps cached entitlement
        billing.applyMerchantPurchases(
            currentEmail = "lapsed.user@gmail.com",
            purchases = emptyList(),
            notifyUserIfEmpty = false,
            isAuthoritativeSnapshot = false
        )
        assertTrue("Partial update must not wipe cached entitlement", billing.isPremium.value)

        // Authoritative empty snapshot from queryPurchasesAsync MUST revoke Pro and clear cache
        billing.applyMerchantPurchases(
            currentEmail = "lapsed.user@gmail.com",
            purchases = emptyList(),
            notifyUserIfEmpty = true,
            isAuthoritativeSnapshot = true
        )
        assertFalse("Authoritative empty Play sync must revoke Pro", billing.isPremium.value)
        assertFalse(billing.entitlement.value.isActive)
        assertEquals(0, billing.entitlement.value.remainingDays)

        // Re-signing in must not resurrect the canceled subscription
        billing.saveGoogleSignIn("lapsed.user@gmail.com", nowMs = nowMs)
        assertFalse("Revoked subscription must stay cleared across sign-in", billing.isPremium.value)
    }

    @Test
    fun wavHeaderDurationOverridesMisleadingQualityTagInFileName() {
        val tempWav = File.createTempFile("call_hd48k_test", ".wav")
        try {
            // 8 kHz mono 16-bit PCM = 16,000 bytes/sec, 5 seconds = 80,000 bytes of PCM data
            val byteRate = 16_000
            val dataSize = 80_000
            val buf = java.nio.ByteBuffer.allocate(44 + dataSize).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray(Charsets.US_ASCII))
            buf.putInt(36 + dataSize)
            buf.put("WAVE".toByteArray(Charsets.US_ASCII))
            buf.put("fmt ".toByteArray(Charsets.US_ASCII))
            buf.putInt(16) // PCM fmt chunk size
            buf.putShort(1) // PCM format
            buf.putShort(1) // mono
            buf.putInt(8000) // sample rate
            buf.putInt(byteRate)
            buf.putShort(2) // block align
            buf.putShort(16) // bits per sample
            buf.put("data".toByteArray(Charsets.US_ASCII))
            buf.putInt(dataSize)
            tempWav.writeBytes(buf.array())

            assertEquals(5, RecordingRetentionManager.readWavDurationSeconds(tempWav))
        } finally {
            tempWav.delete()
        }
    }
}
