package com.example.ui.components

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.R

/**
 * Runtime policy governing when to initialize the WebView-backed Google Mobile Ads SDK.
 *
 * On Android emulators (Goldfish, Ranchu, Cuttlefish, etc.) and in debug builds still configured
 * with Google's sample test AdMob IDs, initializing Android System WebView through MobileAds
 * triggers Chromium's `variations_seed_loader.cc(37): Seed missing signature.` error because the
 * emulator's WebView seed is unsigned. Deferring live SDK initialization in those environments
 * allows [AdBannerBar] to render its native Compose Free-Plan banner cleanly while keeping full
 * live AdMob rendering enabled on physical Android devices in production.
 */
object AdSdkRuntimePolicy {
    private const val GOOGLE_SAMPLE_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544"

    fun isRunningOnEmulator(): Boolean = isEmulatorDevice(
        fingerprint = Build.FINGERPRINT.orEmpty(),
        model = Build.MODEL.orEmpty(),
        manufacturer = Build.MANUFACTURER.orEmpty(),
        brand = Build.BRAND.orEmpty(),
        device = Build.DEVICE.orEmpty(),
        product = Build.PRODUCT.orEmpty(),
        hardware = Build.HARDWARE.orEmpty(),
        board = Build.BOARD.orEmpty()
    )

    internal fun isEmulatorDevice(
        fingerprint: String,
        model: String,
        manufacturer: String,
        brand: String,
        device: String,
        product: String,
        hardware: String,
        board: String
    ): Boolean {
        val fp = fingerprint.lowercase()
        val mdl = model.lowercase()
        val mfg = manufacturer.lowercase()
        val brd = brand.lowercase()
        val dev = device.lowercase()
        val prod = product.lowercase()
        val hw = hardware.lowercase()
        val brdHw = board.lowercase()

        if (fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            fp.contains("emulator") ||
            fp.contains("vbox") ||
            fp.contains("ranchu") ||
            fp.contains("goldfish") ||
            fp.contains("cuttlefish") ||
            fp.contains("cutf") ||
            fp.contains("vsoc") ||
            fp.contains("sdk_gphone") ||
            fp.contains("aosp_cf")
        ) {
            return true
        }
        if (mdl.contains("google_sdk") ||
            mdl.contains("emulator") ||
            mdl.contains("android sdk built for") ||
            mdl.contains("sdk_gphone") ||
            mdl.contains("cuttlefish") ||
            mdl.contains("vsoc") ||
            mdl.contains("droid4x")
        ) {
            return true
        }
        if (mfg.contains("genymotion") || mfg == "unknown") {
            return true
        }
        if (hw.contains("goldfish") ||
            hw.contains("ranchu") ||
            hw.contains("cutf") ||
            hw.contains("cuttlefish") ||
            hw.contains("vbox") ||
            hw.contains("nox") ||
            hw.contains("ttvm")
        ) {
            return true
        }
        if (prod.contains("sdk_gphone") ||
            prod.contains("google_sdk") ||
            prod.contains("emulator") ||
            prod.contains("simulator") ||
            prod.contains("vbox") ||
            prod.contains("aosp_cf") ||
            prod.contains("cf_x86") ||
            prod.contains("cf_arm") ||
            prod.contains("sdk_x86") ||
            prod.contains("sdk_google") ||
            prod.contains("cuttlefish")
        ) {
            return true
        }
        if (dev.contains("emu64") ||
            dev.contains("vsoc") ||
            dev.contains("emulator") ||
            dev.contains("cuttlefish") ||
            dev.contains("vbox") ||
            (brd.startsWith("generic") && dev.startsWith("generic"))
        ) {
            return true
        }
        if (brdHw.contains("goldfish") ||
            brdHw.contains("ranchu") ||
            brdHw.contains("cutf") ||
            brdHw.contains("vbox")
        ) {
            return true
        }
        return false
    }

    internal fun isSampleAdId(adId: String?): Boolean {
        val normalized = adId?.trim().orEmpty()
        return normalized.isEmpty() || normalized.startsWith(GOOGLE_SAMPLE_PUBLISHER_PREFIX)
    }

    internal fun shouldEnableLiveAdSdk(
        isEmulator: Boolean,
        isDebugBuild: Boolean,
        appId: String?,
        bannerUnitId: String?
    ): Boolean {
        if (isEmulator) return false
        val normalizedAppId = appId?.trim().orEmpty()
        val normalizedBannerId = bannerUnitId?.trim().orEmpty()
        if (normalizedAppId.isEmpty() || normalizedBannerId.isEmpty()) return false
        if (isSampleAdId(normalizedAppId) || isSampleAdId(normalizedBannerId)) {
            return false
        }
        return true
    }

    fun shouldEnableLiveAdSdk(context: Context): Boolean {
        val appId = runCatching { context.getString(R.string.admob_app_id) }.getOrNull()
        val bannerId = runCatching { context.getString(R.string.admob_banner_unit_id) }.getOrNull()
        return shouldEnableLiveAdSdk(
            isEmulator = isRunningOnEmulator(),
            isDebugBuild = BuildConfig.DEBUG,
            appId = appId,
            bannerUnitId = bannerId
        )
    }

    /**
     * Manual unauthenticated Google email entry is restricted strictly to debug or emulator
     * environments. Production builds on physical devices require verified Google Sign-In.
     */
    fun isManualEmailEntryAllowed(
        isDebugBuild: Boolean = BuildConfig.DEBUG,
        isEmulator: Boolean = isRunningOnEmulator()
    ): Boolean = isDebugBuild || isEmulator
}
