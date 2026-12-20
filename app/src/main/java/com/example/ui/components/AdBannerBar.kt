package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

const val AD_REFRESH_INTERVAL_MS = 45_000L

/**
 * Unobtrusive Free-Mode Banner Ad container powered by Google Mobile Ads SDK (AdView)
 * with 45-second active-screen rotation and graceful fallback strip when ads are unavailable.
 * Automatically pauses when hidden/backgrounded and destroys cleanly when Pro becomes active.
 */
@Composable
fun AdBannerBar(
    isPremiumActive: Boolean,
    onUpgradeClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    refreshIntervalMs: Long = AD_REFRESH_INTERVAL_MS,
    onAdRefreshRequested: (() -> Unit)? = null
) {
    if (isPremiumActive) return

    val isPreview = LocalInspectionMode.current
    val context = LocalContext.current
    val liveAdSdkEnabled = remember(isPreview, context) {
        !isPreview && AdSdkRuntimePolicy.shouldEnableLiveAdSdk(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var liveAdLoaded by remember { mutableStateOf(false) }
    var sdkRenderFailed by remember { mutableStateOf(false) }
    var adViewRef by remember { mutableStateOf<AdView?>(null) }
    var refreshCycle by remember { mutableIntStateOf(0) }
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner, adViewRef) {
        val currentAdView = adViewRef
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                    currentAdView?.resume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isResumed = false
                    currentAdView?.pause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(
        isPremiumActive,
        liveAdSdkEnabled,
        sdkRenderFailed,
        isResumed,
        isVisible,
        refreshIntervalMs,
        adViewRef
    ) {
        if (isPremiumActive || !isResumed || !isVisible || refreshIntervalMs <= 0L) {
            return@LaunchedEffect
        }
        while (isActive && isVisible && isResumed && !isPremiumActive) {
            delay(refreshIntervalMs)
            if (!isActive || !isVisible || !isResumed || isPremiumActive) break
            refreshCycle += 1
            onAdRefreshRequested?.invoke()
            if (liveAdSdkEnabled && !sdkRenderFailed) {
                try {
                    adViewRef?.loadAd(AdRequest.Builder().build())
                } catch (_: Throwable) {
                    sdkRenderFailed = true
                }
            }
        }
    }

    val promoMessages = remember {
        listOf(
            "Upgrade to Pro for ad-free calling & 10 SIP lines",
            "Unlock HD 48 kHz call recording & unlimited probes",
            "Restore your Google Play Pro license on any device"
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("free_tier_banner_ad"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
            contentAlignment = Alignment.Center
        ) {
            if (liveAdSdkEnabled && !sdkRenderFailed) {
                AndroidView(
                    modifier = Modifier
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .height(50.dp)
                        .alpha(if (liveAdLoaded) 1f else 0f),
                    factory = { ctx ->
                        try {
                            AdView(ctx).apply {
                                setAdSize(AdSize.BANNER)
                                adUnitId = ctx.getString(R.string.admob_banner_unit_id)
                                adListener = object : AdListener() {
                                    override fun onAdLoaded() {
                                        liveAdLoaded = true
                                    }

                                    override fun onAdFailedToLoad(error: LoadAdError) {
                                        liveAdLoaded = false
                                    }
                                }
                                adViewRef = this
                                loadAd(AdRequest.Builder().build())
                            }
                        } catch (_: Throwable) {
                            sdkRenderFailed = true
                            android.widget.FrameLayout(ctx)
                        }
                    },
                    onRelease = { view ->
                        (view as? AdView)?.destroy()
                        if (adViewRef === view) {
                            adViewRef = null
                        }
                    }
                )
            }

            if (!liveAdLoaded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "AD",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Free Plan • Ad-Supported Mode",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = promoMessages[refreshCycle % promoMessages.size],
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    FilledTonalButton(
                        onClick = onUpgradeClick,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("banner_ad_upgrade_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = "Upgrade to Pro",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Go Pro",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
