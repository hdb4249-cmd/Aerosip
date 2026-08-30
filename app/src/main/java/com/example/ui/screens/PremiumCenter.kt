package com.example.ui.screens

import androidx.compose.animation.*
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel

@Composable
fun PremiumCenterScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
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
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .statusBarsPadding()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(0.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.currentScreen = "Main" },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = "Licensing & Premium Center",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Section 1: Hero license status card
                LicenseHeroBlock(viewModel)

                // Premium Paywall Block if plan not active
                if (!viewModel.isPremiumActive) {
                    PremiumPaywallBlock(viewModel)
                }

                // Section 2: Ad unlock item
                AdEvaluationBlock(viewModel)

                // Section 3: Premium Upcoming features
                Text("Upcoming Releases & Specs", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)

                UpcomingFeaturePromoCard(
                    icon = Icons.Default.Star,
                    title = "Limitless Premium SIP License",
                    description = "Activate unlimited high-reliability simultaneous SIP registers on 10+ devices, priority low-latency audio packet routing, encrypted cloud voice recording, and native workspace tenant controls. No evaluation ads required.",
                    comingSoonBadge = "Coming Soon"
                )

                UpcomingFeaturePromoCard(
                    icon = Icons.Default.Lock,
                    title = "TLS & SRTP Secure Tunneling",
                    description = "End-to-end mathematical encryption of all active media packets. Keeps calls totally confidential.",
                    comingSoonBadge = "v1.2 Release"
                )

                UpcomingFeaturePromoCard(
                    icon = Icons.Default.Star,
                    title = "Desktop Companion PC Clients",
                    description = "Native Windows, macOS and Debian client integrations. Synchronize accounts and dial logs with dynamic QR scans.",
                    comingSoonBadge = "Q4 Coming Soon"
                )

                UpcomingFeaturePromoCard(
                    icon = Icons.Default.Refresh,
                    title = "WSS Premium WebRTC Handshakes",
                    description = "Add secure WebSocket endpoints immediately to connect browser terminals and corporate Asterisk platforms seamlessly.",
                    comingSoonBadge = "WSS Premium"
                )
            }
        }

        // Section 4: Overlay ad mockup player dialog
        if (viewModel.showRewardedAdDialog) {
            GoogleAdMobSimulationOverlay(viewModel)
        }
    }
}

@Composable
fun LicenseHeroBlock(viewModel: MainViewModel) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    
    val isPremium = viewModel.isPremiumActive
    
    val gradientBrush = remember(primaryColor, secondaryColor, isPremium) {
        if (isPremium) {
            Brush.horizontalGradient(
                colors = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)) // Royal Violet to Bright Pink
            )
        } else {
            Brush.horizontalGradient(
                colors = listOf(primaryColor, secondaryColor)
            )
        }
    }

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
                    text = if (isPremium) "👑 LIMITLESS PREMIUM LICENSE" else "BASIC EVALUATION LICENSE",
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = Color.White,
                    letterSpacing = 1.sp
                )
                Icon(
                    imageVector = if (isPremium) Icons.Default.Star else Icons.Default.Lock,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (isPremium) "Professional Unlimited Allocation" else "Standard 3-Device Max Allocation",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isPremium) {
                    "Your subscription is verified and active for Google Account ${viewModel.googleEmail ?: "linked device account"}. All 10 simultaneous SIP registers are fully operational, prioritizing ultra-low latency."
                } else {
                    "Currently locked to maximum 3 simultaneous SIP registrations. Please use the subscription plans or ad-unlock module below to evaluate up to 10 concurrent lines for professional development."
                },
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.9f)
            )

            if (isPremium) {
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        viewModel.billingManager.revokePremiumStatus()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.25f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Unsubscribe (Sandbox Revocation)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun PremiumPaywallBlock(viewModel: MainViewModel) {
    val context = LocalContext.current
    var selectedPlan by remember { mutableStateOf("monthly") } // monthly, annual
    
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "ACTIVATE PROFESSIONAL SUBSCRIPTION",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            
            // Plan Selectors
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Monthly Plan
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedPlan == "monthly") MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (selectedPlan == "monthly") 2.dp else 1.dp,
                        color = if (selectedPlan == "monthly") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedPlan = "monthly" }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Monthly Pro", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("$4.99/mo", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                        Text("Billed monthly", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                
                // Annual Plan
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedPlan == "annual") MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (selectedPlan == "annual") 2.dp else 1.dp,
                        color = if (selectedPlan == "annual") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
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
                            Text("Annual Pro", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Box(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.secondary, shape = RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text("SAVE 33%", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("$39.99/yr", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                        Text("Equivalent to $3.33/mo", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Button(
                onClick = {
                    val act = context as? android.app.Activity
                    if (act != null) {
                        val productId = if (selectedPlan == "monthly") "premium_sip_monthly" else "premium_sip_annual"
                        viewModel.billingManager.launchBillingFlow(act, productId)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.ShoppingCart, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (selectedPlan == "monthly") "SUBSCRIBE FOR $4.99/MONTH" else "SUBSCRIBE FOR $39.99/YEAR",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Educational Rule block
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("3-Day Play Store Grace Rule Enabled", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Transactions are immediately processed via secure Local Play Billing and automatically acknowledged on-device to prevent automatic refunds/cancellations.",
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AdEvaluationBlock(viewModel: MainViewModel) {
    val isActive = viewModel.isEvaluationActive

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        ),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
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
                        imageVector = if (isActive) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        contentDescription = "Evaluation"
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "45-Min Temporary 10-Device evaluation",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    if (isActive) {
                        val minutes = viewModel.evaluationTimeLeftSecs / 60
                        val seconds = viewModel.evaluationTimeLeftSecs % 60
                        val countdown = String.format("%02d:%02d", minutes, seconds)
                        Text(
                            text = "ACTIVE EVALUATION: $countdown left",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        Text(
                            text = "Status: DEACTIVATED (Max 3 lines restricted)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                }
            }
 
            Spacer(modifier = Modifier.height(14.dp))
 
            if (!isActive && !viewModel.isPremiumActive) {
                Text(
                    text = "Need 10 active endpoints simultaneously for validation or QA testing? Watch continuous sponsored material to unlock 10 devices instantly for 45 minutes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.showUnlockPromptDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("WATCH PRIZED GOOGLE SPONSOR AD (GET 45 MINS)", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
            } else if (isActive) {
                Text(
                    text = "You have unlocked evaluation! Your test accounts 4 to 10 are fully responsive in settings. After 45 minutes, they will automatically fall back to unregistered statuses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Limitless Premium License is active. Evaluation is unnecessary since all 10 device registers are unlocked permanently.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun UpcomingFeaturePromoCard(
    icon: ImageVector,
    title: String,
    description: String,
    comingSoonBadge: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Box(
                        modifier = Modifier
                            .background(Color.Gray.copy(alpha = 0.12f), shape = RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(text = comingSoonBadge, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun GoogleAdMobSimulationOverlay(viewModel: MainViewModel) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.95f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🏆 GOOGLE SPONSOR AD",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.LightGray,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                IconButton(onClick = { viewModel.dismissAd() }) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close Ad", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Mock video player drawing
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1E1E1E))
                    .border(1.dp, Color.Gray.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Video playing",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Secure SIP Trunking & PBX Gateway Solutions",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "www.telco-carrier-exchange.net",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            LinearProgressIndicator(
                progress = { viewModel.adPlayProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.DarkGray
            )

            Spacer(modifier = Modifier.height(12.dp))

            val secondsLeft = ((1.0f - viewModel.adPlayProgress) * 5).toInt()
            Text(
                text = if (secondsLeft > 0) "Completing review stream... $secondsLeft seconds remaining" else "Sponsor review completed. Awarding reward!",
                color = Color.White,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(36.dp))

            ElevatedButton(
                onClick = { viewModel.dismissAd() },
                colors = ButtonDefaults.elevatedButtonColors(containerColor = Color.DarkGray, contentColor = Color.White)
            ) {
                Text("Dismiss Video (Loss of reward)")
            }
        }
    }
}
