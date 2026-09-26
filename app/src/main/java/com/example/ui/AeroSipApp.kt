package com.example.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import android.annotation.SuppressLint
import com.example.ui.screens.*
import com.example.ui.dialogs.PbxImportDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AeroSipApp(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var showDialerSheet by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Main Dynamic Router Shell
        AnimatedContent(
            targetState = viewModel.currentScreen,
            transitionSpec = {
                fadeIn() togetherWith fadeOut()
            },
            label = "ScreenRouting"
        ) { screen ->
            when (screen) {
                "Splash" -> {
                    SplashScreen(
                        onAnimationFinished = {
                            if (viewModel.googleEmail == null && !viewModel.isGuestMode) {
                                viewModel.currentScreen = "GoogleSignIn"
                            } else {
                                viewModel.currentScreen = "Main"
                                viewModel.billingManager.queryPurchasesAsync()
                            }
                        }
                    )
                }
                "GoogleSignIn" -> {
                    com.example.ui.screens.GoogleSignInScreen(viewModel = viewModel)
                }
                "Main" -> {
                    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                    val scope = rememberCoroutineScope()

                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            DrawerContent(
                                viewModel = viewModel,
                                onCloseDrawer = { scope.launch { drawerState.close() } }
                            )
                        }
                    ) {
                        Scaffold(
                            topBar = {
                                Column(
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
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        // Header Brand with Custom Icon
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { scope.launch { drawerState.open() } },
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Menu,
                                                    contentDescription = "Open App Menu",
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            AeroSipLogo(
                                                modifier = Modifier.size(34.dp),
                                                isAnimated = false
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "AeroSIP Companion",
                                                fontWeight = FontWeight.Black,
                                                fontSize = 20.sp,
                                                letterSpacing = (-0.5).sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                    // Quick Dialer sheet activator at top right
                                    IconButton(
                                        onClick = { showDialerSheet = true },
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Phone,
                                            contentDescription = "Open Dialer",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                // Interactive Contextual element underneath header depending on selected tab
                                if (viewModel.activeTab == 1) { // Contacts Tab
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = "Search",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedTextField(
                                            value = viewModel.searchQuery,
                                            onValueChange = { viewModel.searchQuery = it },
                                            placeholder = {
                                                Text(
                                                    "Search VoIP directory...",
                                                    color = Color.Gray,
                                                    fontSize = 14.sp
                                                )
                                            },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                unfocusedBorderColor = Color.Transparent,
                                                focusedBorderColor = Color.Transparent
                                            )
                                        )
                                        if (viewModel.searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { viewModel.searchQuery = "" }) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Clear Search",
                                                    tint = Color.Gray,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        bottomBar = {
                            // Beautiful Floating Glassmorphic Bottom Navigation Capsule
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                            shape = RoundedCornerShape(24.dp)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceAround,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GlassyTabItem(
                                        icon = Icons.Default.Home,
                                        label = "Hub",
                                        isSelected = viewModel.activeTab == 0,
                                        onClick = { viewModel.activeTab = 0 }
                                    )
                                    GlassyTabItem(
                                        icon = Icons.Default.Person,
                                        label = "Directory",
                                        isSelected = viewModel.activeTab == 1,
                                        onClick = { viewModel.activeTab = 1 }
                                    )
                                    GlassyTabItem(
                                        icon = Icons.Default.Refresh,
                                        label = "Logs",
                                        isSelected = viewModel.activeTab == 2,
                                        onClick = { viewModel.activeTab = 2 }
                                    )
                                    GlassyTabItem(
                                        icon = Icons.Default.Email,
                                        label = "Chats",
                                        isSelected = viewModel.activeTab == 3,
                                        onClick = { viewModel.activeTab = 3 }
                                    )
                                    GlassyTabItem(
                                        icon = Icons.Default.Settings,
                                        label = "Control",
                                        isSelected = viewModel.activeTab == 4,
                                        onClick = { viewModel.activeTab = 4 }
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (viewModel.activeTab) {
                                0 -> DashboardScreen(viewModel)
                                1 -> ContactsScreen(viewModel)
                                2 -> HistoryScreen(viewModel)
                                3 -> ChatsScreen(viewModel)
                                4 -> SettingsScreen(viewModel)
                            }
                        }
                    }
                }
            }
                "Settings" -> {
                    SettingsScreen(viewModel)
                }
                "PremiumCenter" -> {
                    PremiumCenterScreen(viewModel)
                }
                "About" -> {
                    AboutScreen(viewModel)
                }
                "SipDiagnostics" -> {
                    SipDiagnosticsScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.currentScreen = "Main" }
                    )
                }
                "TestConsole" -> {
                    TestConsoleScreen(viewModel)
                }
                "AcdWallboard" -> {
                    AcdQueueScreen(viewModel)
                }
                "RepoHub" -> {
                    TelephonyRepoHubScreen(viewModel)
                }
            }
        }

        // PBX Config File & Repository Import Dialog
        if (viewModel.showPbxImportDialog) {
            PbxImportDialog(
                viewModel = viewModel,
                onDismiss = { viewModel.showPbxImportDialog = false }
            )
        }

        // ICTPBX Auto-Provisioning Dialog
        if (viewModel.showIctPbxDialog) {
            IctPbxProvisioningDialog(
                viewModel = viewModel,
                onDismiss = { viewModel.showIctPbxDialog = false }
            )
        }

        // Retractable sliding input panel layout (stays global)
        SlidingDialerSheet(
            viewModel = viewModel,
            isVisible = showDialerSheet,
            onDismiss = { showDialerSheet = false }
        )

        // Overlap Incoming/Outgoing VoIP Simulators Screen
        CallOverlayScreen(viewModel = viewModel)

        // Alert: Evaluation window has finished
        if (viewModel.showExpiredAlert) {
            AlertDialog(
                onDismissRequest = { viewModel.showExpiredAlert = false },
                confirmButton = {
                    TextButton(onClick = { viewModel.showExpiredAlert = false }) {
                        Text("OK", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                },
                title = {
                    Text("45-Minute Trial Expired", fontWeight = FontWeight.Bold)
                },
                text = {
                    Text("Your professional testing accounts 4 to 10 have been automatically unregistered as the evaluation period has concluded. Standard primary devices 1 to 3 remain fully active.")
                }
            )
        }

        // Premium Features Video Unlock Confirmation Prompt
        if (viewModel.showUnlockPromptDialog) {
            AlertDialog(
                onDismissRequest = { viewModel.showUnlockPromptDialog = false },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock Professional Specs", fontWeight = FontWeight.ExtraBold)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Enable all 10 high-performance SIP, IAX, and XMPP registered devices simultaneously for 45 minutes by watching a quick sponsor video.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Timer resets back to 45 minutes upon completion of the sponsor video stream.",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.showUnlockPromptDialog = false
                            viewModel.startAdMockSequence()
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Watch Video", fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.showUnlockPromptDialog = false }) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                },
                shape = RoundedCornerShape(20.dp)
            )
        }

        // Strict Ad-Blocker/Proxy Detection Dialog
        if (viewModel.showAdBlockerWarning) {
            var verifyingAdBlock by remember { mutableStateOf(false) }
            var verificationFailedMsg by remember { mutableStateOf<String?>(null) }
            val coroutineScope = rememberCoroutineScope()

            AlertDialog(
                onDismissRequest = {}, // strict policy - force interaction
                confirmButton = {
                    Button(
                        onClick = {
                            verifyingAdBlock = true
                            verificationFailedMsg = null
                            coroutineScope.launch {
                                delay(1200) // Simulated secure host verification
                                val verified = viewModel.verifyAdBlockerDisabled()
                                verifyingAdBlock = false
                                if (!verified) {
                                    verificationFailedMsg = "Host verification failed! One or more critical endpoints are still unreachable. Please disable your adblocker/firewall or use local DNS servers."
                                }
                            }
                        },
                        enabled = !verifyingAdBlock,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        if (verifyingAdBlock) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verifying...")
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry DNS Diagnostic", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            viewModel.showAdBlockerWarning = false
                        }
                    ) {
                        Text("Bypass (Demo Mode)", color = MaterialTheme.colorScheme.error.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold)
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f), shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = "Adblocker Detected",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Sponsor Shield Warning",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "Secure DNS Network Verification",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "To offer robust SIP registers 100% free of licensing fees, AeroSIP loads decentralized sponsor frames. We detected a custom DNS or active adblocker filter blocking these endpoints:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        // Diagnostics Card
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "INTELLIGENT DIAGNOSTIC METRICS",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    letterSpacing = 0.8.sp
                                )

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                                // AdMob row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Column {
                                            Text(
                                                text = "AdMob Service",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "pagead2.googlesyndication.com",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(
                                                    color = if (viewModel.isAdMobBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50),
                                                    shape = CircleShape
                                                )
                                        )
                                        Text(
                                            text = if (viewModel.isAdMobBlocked) "BLOCKED" else "ONLINE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (viewModel.isAdMobBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
                                        )
                                    }
                                }

                                // Adsterra row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.Refresh, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                        Column {
                                            Text(
                                                text = "Adsterra Backup",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "adsterra.com",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(
                                                    color = if (viewModel.isAdsterraBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50),
                                                    shape = CircleShape
                                                )
                                        )
                                        Text(
                                            text = if (viewModel.isAdsterraBlocked) "BLOCKED" else "ONLINE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (viewModel.isAdsterraBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
                                        )
                                    }
                                }

                                // A-Ads row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.Share, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(16.dp))
                                        Column {
                                            Text(
                                                text = "A-Ads Network",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "a-ads.com",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(
                                                    color = if (viewModel.isAAdsBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50),
                                                    shape = CircleShape
                                                )
                                        )
                                        Text(
                                            text = if (viewModel.isAAdsBlocked) "BLOCKED" else "ONLINE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (viewModel.isAAdsBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
                                        )
                                    }
                                }

                                // Bowlsharp row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.Settings, null, tint = Color(0xFF9C27B0), modifier = Modifier.size(16.dp))
                                        Column {
                                            Text(
                                                text = "Bowlsharp Shield",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "bowlsharp.com",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(
                                                    color = if (viewModel.isBowlsharpBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50),
                                                    shape = CircleShape
                                                )
                                        )
                                        Text(
                                            text = if (viewModel.isBowlsharpBlocked) "BLOCKED" else "ONLINE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (viewModel.isBowlsharpBlocked) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "💡 Network Info: Whitelisting pagead2.googlesyndication.com, adsterra.com, a-ads.com, and bowlsharp.com in your AdGuard, Pi-hole, or local firewall allows full secure VoIP registers instantly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        verificationFailedMsg?.let { msg ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                },
                shape = RoundedCornerShape(24.dp)
            )
        }
    }
}

@Composable
fun GlassyTabItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isSelected) activeColor.copy(alpha = 0.08f) else Color.Transparent)
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) activeColor else inactiveColor,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) activeColor else inactiveColor
        )
    }
}

enum class AdProvider {
    AdMob,
    Adsterra,
    AAds,
    Blocked
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdScriptLoaderWebView(adId: String, provider: String, onBlockDetected: () -> Unit) {
    val coroutineScope = rememberCoroutineScope()
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                visibility = android.view.View.GONE
                
                addJavascriptInterface(object {
                    @android.webkit.JavascriptInterface
                    fun onAdBlockDetected() {
                        coroutineScope.launch {
                            onBlockDetected()
                        }
                    }
                }, "AndroidInterface")
                
                val htmlContent = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <!-- Anti-adblock script from user -->
                        <script src="https://bowlsharp.com/16/00/f1/1600f1d88d665eca28ecf5490bf664e2.js" onerror="if(window.AndroidInterface){window.AndroidInterface.onAdBlockDetected();}"></script>
                        
                        <!-- Standard AdMob anti-adblock / recovery scripts -->
                        <script src="https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js" onerror="if(window.AndroidInterface){window.AndroidInterface.onAdBlockDetected();}"></script>
                        
                        <script>
                            window.onAdBlockError = function() {
                                console.log("Adblocker detected on script load error!");
                                if (window.AndroidInterface) {
                                    window.AndroidInterface.onAdBlockDetected();
                                }
                            };
                            
                            (function() {
                                var testAd = document.createElement('div');
                                testAd.innerHTML = '&nbsp;';
                                testAd.className = 'adsbygoogle ad-placement banner-ads';
                                testAd.style.position = 'absolute';
                                testAd.style.left = '-999px';
                                testAd.style.height = '1px';
                                document.body.appendChild(testAd);
                                window.setTimeout(function() {
                                    if (testAd.offsetHeight === 0) {
                                        if (window.AndroidInterface) {
                                            window.AndroidInterface.onAdBlockDetected();
                                        }
                                    }
                                    testAd.remove();
                                }, 300);
                            })();
                        </script>
                    </head>
                    <body>
                        <div id="ad-unit-$adId">Loaded ${'$'}provider active sponsor node.</div>
                    </body>
                    </html>
                """.trimIndent()
                
                loadDataWithBaseURL("https://pagead2.googlesyndication.com", htmlContent, "text/html", "UTF-8", null)
            }
        },
        modifier = Modifier.size(1.dp)
    )
}

@Composable
fun StripAd(adId: String, viewModel: MainViewModel, modifier: Modifier = Modifier) {
    // Determine the active provider in the requested backup order:
    // 1. AdMob (if not blocked)
    // 2. Adsterra (if AdMob is blocked but Adsterra is not)
    // 3. AAds (if both are blocked but AAds is not)
    // 4. Blocked (if all are blocked)
    val activeProvider = when {
        !viewModel.isAdMobBlocked -> AdProvider.AdMob
        !viewModel.isAdsterraBlocked -> AdProvider.Adsterra
        !viewModel.isAAdsBlocked -> AdProvider.AAds
        else -> AdProvider.Blocked
    }

    val sponsorName = when (activeProvider) {
        AdProvider.AdMob -> {
            when (adId) {
                "ad_dialer" -> "Google Cloud VoIP Trunks [AdMob]"
                "ad_dashboard" -> "Gemini Voice Summarizer [AdMob]"
                else -> "AeroSIP Premium Encryption [AdMob]"
            }
        }
        AdProvider.Adsterra -> {
            when (adId) {
                "ad_dialer" -> "Adsterra Direct Premium Traffic [Adsterra Backup]"
                "ad_dashboard" -> "Mega VPN & Shield Tunnel [Adsterra Backup]"
                else -> "AeroSIP Encryption Plus [Adsterra Backup]"
            }
        }
        AdProvider.AAds -> {
            when (adId) {
                "ad_dialer" -> "A-Ads Bitcoin Decentralized VoIP [A-Ads Backup]"
                "ad_dashboard" -> "Satoshi Anonymous Routing [A-Ads Backup]"
                else -> "Ledger Nano Key Vault [A-Ads Backup]"
            }
        }
        AdProvider.Blocked -> "Sponsor Connection Blocked!"
    }

    val sponsorText = when (activeProvider) {
        AdProvider.AdMob -> {
            when (adId) {
                "ad_dialer" -> "Deploy high-quality SIP trunks globally with Google Cloud."
                "ad_dashboard" -> "Instantly summarize voice records using Gemini models."
                else -> "Secure communications via TLS/SRTP proxy. Tap to upgrade!"
            }
        }
        AdProvider.Adsterra -> {
            when (adId) {
                "ad_dialer" -> "Monetize and boost SIP traffic with worldwide Adsterra CPM banners."
                "ad_dashboard" -> "Encrypt your network requests and bypass local ISP throttles."
                else -> "High-speed voice pipelines with custom TLS handshakes."
            }
        }
        AdProvider.AAds -> {
            when (adId) {
                "ad_dialer" -> "Privacy-first network ads serving decentralized Web3 nodes."
                "ad_dashboard" -> "Securely route calls anonymously. Support open source!"
                else -> "Secure your SIP registration credentials in a cold hardware vault."
            }
        }
        AdProvider.Blocked -> "A local firewall or adblocker was detected. Whitelist AeroSIP to restore SIP connectivity."
    }

    // Always load the background WebView with anti-adblock scripts to run the JS checks
    AdScriptLoaderWebView(
        adId = adId,
        provider = activeProvider.name,
        onBlockDetected = {
            viewModel.showAdBlockerWarning = true
        }
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (activeProvider == AdProvider.Blocked) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.22f)
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (activeProvider == AdProvider.Blocked) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // "Ad" badge
            Surface(
                color = if (activeProvider == AdProvider.Blocked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Text(
                    text = when (activeProvider) {
                        AdProvider.AdMob -> "SPONSOR (ADMOB)"
                        AdProvider.Adsterra -> "SPONSOR (ADSTERRA)"
                        AdProvider.AAds -> "SPONSOR (A-ADS)"
                        AdProvider.Blocked -> "BLOCKED"
                    },
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sponsorName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (activeProvider == AdProvider.Blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    fontSize = 11.sp
                )
                Text(
                    text = sponsorText,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }
    }
}
