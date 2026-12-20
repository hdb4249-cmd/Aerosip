package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.billing.BillingManager
import com.example.billing.FeatureTier
import com.example.billing.FeatureTierCatalog
import com.example.billing.MonetizedFeatureSpec
import com.example.ui.MainViewModel
import com.example.ui.theme.amberAccentColor
import com.example.ui.theme.emeraldAccentColor

@Composable
fun PremiumCenterScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler { viewModel.navigateBack() }

    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
                            )
                        )
                    )
                    .statusBarsPadding()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(0.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.navigateBack() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .testTag("premium_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Plans, Billing & Feature Tiers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Quota / Feature Gate Notification Banner
                viewModel.quotaLimitMessage?.let { quotaMsg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = quotaMsg,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.clearQuotaLimitMessage() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Billing Status Notification Banner
                viewModel.billingStatusMessage?.let { statusMsg ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = statusMsg,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { viewModel.billingManager.clearStatusMessage() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                LicenseHeroBlock(viewModel)

                GoogleAccountStatusAndValidityCard(viewModel)

                if (viewModel.isPremiumActive) {
                    ActiveProManagementCard(viewModel)
                } else {
                    PremiumPaywallBlock(viewModel)
                    FreeTierQuotaOverviewCard(viewModel)
                    EvaluationPassCard(viewModel)
                }

                FeatureTierClassificationSection(isPremiumActive = viewModel.isPremiumActive)
            }
        }
    }
}

@Composable
fun LicenseHeroBlock(viewModel: MainViewModel) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val isPremium = viewModel.isPremiumActive
    val ent = viewModel.subscriptionEntitlement

    val gradientBrush = remember(primaryColor, secondaryColor, isPremium) {
        if (isPremium) {
            Brush.horizontalGradient(colors = listOf(secondaryColor, primaryColor))
        } else {
            Brush.horizontalGradient(colors = listOf(primaryColor, secondaryColor))
        }
    }

    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    Card(shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradientBrush)
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPremium) ent.planName.uppercase() else "FREE AD-SUPPORTED TIER",
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = onPrimaryColor,
                    letterSpacing = 1.sp
                )
                Icon(
                    imageVector = if (isPremium) Icons.Default.Verified else Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = onPrimaryColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (isPremium) "Pro Unlocked • Ad-Free (${ent.remainingDays}d Left)" else "Up to 3 SIP Lines + Banner Ads",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
                color = onPrimaryColor
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isPremium) {
                    "Valid through ${ent.formattedExpiryDate} for ${ent.email.ifBlank { "Google Play account" }}. All 10 concurrent SIP lines, Studio HD recording & unlimited diagnostics unlocked."
                } else {
                    "Sign in with Google and subscribe via Google Play Merchant Checkout to unlock 10 lines, HD auto-recording, unlimited probes & ad-free calling."
                },
                fontSize = 12.sp,
                color = onPrimaryColor.copy(alpha = 0.92f)
            )
        }
    }
}

@Composable
fun GoogleAccountStatusAndValidityCard(viewModel: MainViewModel) {
    val email = viewModel.googleEmail
    val isNew = viewModel.isNewGoogleAccount
    val ent = viewModel.subscriptionEntitlement

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("google_account_validity_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "Google Account",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (email != null) email else "Not Signed In to Google",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (email != null) {
                                if (isNew) "New Account detected on this device" else "Returning Google Account synced"
                            } else if (viewModel.isGuestMode) {
                                "Guest Free Mode active • Sign in to sync Play subscriptions"
                            } else {
                                "Sign in to link & restore Play subscriptions across logins"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (email != null) {
                    val returningGreen = emeraldAccentColor()
                    Surface(
                        color = if (isNew) Color(0xFF3B82F6).copy(alpha = 0.14f) else returningGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (isNew) "NEW ACCOUNT" else "RETURNING",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = if (isNew) Color(0xFF2563EB) else returningGreen,
                            modifier = Modifier
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                .testTag("account_recognition_badge")
                        )
                    }
                } else if (viewModel.isGuestMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "GUEST MODE",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (email != null && ent.isActive) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("VALID UNTIL", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(ent.formattedExpiryDate, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("REMAINING", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${ent.remainingDays} days",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = emeraldAccentColor(),
                            modifier = Modifier.testTag("subscription_remaining_days_text")
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("RENEWAL", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (ent.isAutoRenewing) "Auto-Renew" else "Expires",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (email != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.navigateToScreen("GoogleSignIn") },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("premium_signin_button")
                    ) {
                        Icon(Icons.Default.AccountBox, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Switch Account",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.billingManager.signOut()
                            viewModel.navigateToScreen("GoogleSignIn")
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("premium_signout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign Out", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sign Out", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { viewModel.navigateToScreen("GoogleSignIn") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("premium_signin_button")
                ) {
                    Icon(Icons.Default.AccountBox, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign In with Google",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActiveProManagementCard(viewModel: MainViewModel) {
    val context = LocalContext.current
    val activity = context as? Activity
    val ent = viewModel.subscriptionEntitlement

    val activeGreen = emeraldAccentColor()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, activeGreen.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_pro_management_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = "Pro Plan Active",
                    tint = activeGreen,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GOOGLE PLAY SUBSCRIPTION ACTIVE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = activeGreen,
                        letterSpacing = 0.8.sp
                    )
                    if (ent.orderId.isNotBlank()) {
                        Text(
                            text = "Receipt ID: ${ent.orderId}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "Ad-Free Experience",
                    "10 SIP/WSS Lines",
                    "48 kHz HD Recording",
                    "Unlimited Probes & PBX"
                ).forEach { benefit ->
                    Surface(
                        color = activeGreen.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = activeGreen, modifier = Modifier.size(12.dp))
                            Text(benefit, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.billingManager.queryPurchasesAsync(notifyUserIfEmpty = true) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("restore_purchases_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync Receipt", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Button(
                    onClick = { viewModel.billingManager.openPlaySubscriptionManagement(activity) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("manage_play_subscription_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play Store", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun PremiumPaywallBlock(viewModel: MainViewModel) {
    val context = LocalContext.current
    var selectedPlan by remember { mutableStateOf("monthly") }
    val isSignedIn = !viewModel.googleEmail.isNullOrBlank()

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "GOOGLE PLAY MERCHANT SUBSCRIPTION",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedPlan == "monthly") MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (selectedPlan == "monthly") 2.dp else 1.dp,
                        color = if (selectedPlan == "monthly") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedPlan = "monthly" }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Monthly Pro", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(viewModel.monthlyPriceLabel, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                        Text("Billed monthly", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedPlan == "annual") MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (selectedPlan == "annual") 2.dp else 1.dp,
                        color = if (selectedPlan == "annual") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedPlan = "annual" }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Annual Pro", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                            Box(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.secondary, shape = RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Best Value",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(viewModel.yearlyPriceLabel, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                        Text("Billed annually", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = {
                    if (!isSignedIn) {
                        viewModel.navigateToScreen("GoogleSignIn")
                    } else {
                        val act = context as? Activity
                        if (act != null) {
                            val productId = if (selectedPlan == "monthly") BillingManager.SKU_MONTHLY else BillingManager.SKU_ANNUAL
                            viewModel.billingManager.launchBillingFlow(act, productId)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("subscribe_pro_button")
            ) {
                Icon(imageVector = Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (!isSignedIn) {
                        "Sign In with Google to Subscribe"
                    } else if (selectedPlan == "monthly") {
                        "Subscribe via Play (${viewModel.monthlyPriceLabel})"
                    } else {
                        "Subscribe via Play (${viewModel.yearlyPriceLabel})"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { viewModel.billingManager.queryPurchasesAsync(notifyUserIfEmpty = true) },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("restore_purchases_button")
            ) {
                Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Sync & Restore Validity from Google",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun FreeTierQuotaOverviewCard(viewModel: MainViewModel) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "FREE MODE DAILY & MODULE QUOTAS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            QuotaMeterRow("Latency & STUN Probes (Today)", viewModel.remainingFreeProbesToday(), FeatureTierCatalog.FREE_DAILY_PROBES_LIMIT)
            QuotaMeterRow("SIP Packet Inspector Sessions (Today)", viewModel.remainingFreeInspectorToday(), FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT)
            QuotaMeterRow("PBX Provisions & Config Imports", viewModel.remainingFreePbxImports(), FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT)
        }
    }
}

@Composable
private fun QuotaMeterRow(label: String, remaining: Int, total: Int) {
    val progress = if (total > 0) (remaining.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$remaining / $total left",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (remaining > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            color = if (remaining > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
fun FeatureTierClassificationSection(isPremiumActive: Boolean) {
    val freeFeatures = remember { FeatureTierCatalog.features.filter { it.tier == FeatureTier.FREE_UNLIMITED } }
    val limitedFeatures = remember { FeatureTierCatalog.features.filter { it.tier == FeatureTier.FREE_LIMITED } }
    val proFeatures = remember { FeatureTierCatalog.features.filter { it.tier == FeatureTier.PRO_ONLY } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Free vs. Limited vs. Pro Feature Matrix",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        TierGroupHeader("FREE TIER (UNLIMITED • AD-SUPPORTED)", emeraldAccentColor())
        freeFeatures.forEach { FeatureSpecCard(it, isPremiumActive) }

        TierGroupHeader("MAJOR MODULES (LIMITED IN FREE MODE)", amberAccentColor())
        limitedFeatures.forEach { FeatureSpecCard(it, isPremiumActive) }

        TierGroupHeader("PRO SUBSCRIPTION EXCLUSIVES (AD-FREE)", MaterialTheme.colorScheme.primary)
        proFeatures.forEach { FeatureSpecCard(it, isPremiumActive) }
    }
}

@Composable
private fun TierGroupHeader(title: String, tint: Color) {
    Text(
        text = title,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        color = tint,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun FeatureSpecCard(spec: MonetizedFeatureSpec, isPremiumActive: Boolean) {
    val freeUnlimitedColor = emeraldAccentColor()
    val freeLimitedColor = amberAccentColor()
    val badgeColor = when (spec.tier) {
        FeatureTier.FREE_UNLIMITED -> freeUnlimitedColor
        FeatureTier.FREE_LIMITED -> freeLimitedColor
        FeatureTier.PRO_ONLY -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = spec.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(badgeColor.copy(alpha = 0.14f), shape = RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = spec.tier.badgeLabel,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = badgeColor,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (isPremiumActive) "Your Pro Plan: ${spec.proRule}" else "Free: ${spec.freeRule}  •  Pro: ${spec.proRule}",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isPremiumActive) freeUnlimitedColor else MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun EvaluationPassCard(viewModel: MainViewModel) {
    val isActive = viewModel.isEvaluationActive

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        ),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Default.CheckCircle else Icons.Default.Timer,
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        contentDescription = "Evaluation Pass"
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "45-Min Multi-Line Evaluation",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (isActive) {
                        val minutes = viewModel.evaluationTimeLeftSecs / 60
                        val seconds = viewModel.evaluationTimeLeftSecs % 60
                        Text(
                            text = String.format(Locale.US, "ACTIVE: %02d:%02d remaining", minutes, seconds),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        Text(
                            text = if (viewModel.isPremiumActive) "Unlocked permanently with Pro" else "Standard 3-line limit active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!isActive && !viewModel.isPremiumActive) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Need temporary access to all 10 SIP/WSS endpoints for multi-trunk testing? Start a 45-minute evaluation session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.activateEvaluationPass() },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("activate_evaluation_button")
                ) {
                    Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Activate 45-Min 10-Line Pass",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
