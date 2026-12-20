package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AdBannerBar
import com.example.ui.dialogs.PbxImportDialog
import com.example.ui.screens.*
import kotlinx.coroutines.launch

@Composable
fun AeroSipApp(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshMissingPermissions(context)
    }

    val isDialerVisible = viewModel.showDialerSheet

    if (viewModel.currentScreen != "Main" || viewModel.activeTab != 0 || isDialerVisible || viewModel.settingsCategory != null) {
        BackHandler {
            viewModel.navigateBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AnimatedContent(
            targetState = viewModel.currentScreen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "ScreenRouting"
        ) { screen ->
            when (screen) {
                "Splash" -> {
                    SplashScreen(
                        onAnimationFinished = {
                            viewModel.currentScreen = "Main"
                            viewModel.billingManager.queryPurchasesAsync()
                            viewModel.refreshMissingPermissions(context)
                        }
                    )
                }
                "GoogleSignIn" -> {
                    GoogleSignInScreen(viewModel = viewModel)
                }
                "Main" -> {
                    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                    val scope = rememberCoroutineScope()
                    val focusManager = LocalFocusManager.current
                    val keyboardController = LocalSoftwareKeyboardController.current

                    LaunchedEffect(drawerState.currentValue, drawerState.targetValue, drawerState.isOpen) {
                        if (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                        }
                    }

                    LaunchedEffect(viewModel.activeTab, viewModel.currentScreen, isDialerVisible) {
                        if (viewModel.activeTab != 1 || viewModel.currentScreen != "Main" || isDialerVisible) {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                        }
                    }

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
                                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                                )
                                            )
                                        )
                                        .statusBarsPadding()
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                            shape = RoundedCornerShape(0.dp)
                                        )
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    val topBarAccounts by viewModel.accounts.collectAsStateWithLifecycle()
                                    val activeRegisteredCount = remember(topBarAccounts) {
                                        topBarAccounts.count { it.status == "Registered" }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            IconButton(
                                                onClick = {
                                                    focusManager.clearFocus(force = true)
                                                    keyboardController?.hide()
                                                    scope.launch { drawerState.open() }
                                                },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("open_drawer_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Menu,
                                                    contentDescription = "Open navigation menu",
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                            AeroSipLogo(
                                                modifier = Modifier.size(30.dp),
                                                isAnimated = false
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "AeroSIP Softphone",
                                                modifier = Modifier.weight(1f, fill = false),
                                                fontWeight = FontWeight.Black,
                                                fontSize = 18.sp,
                                                letterSpacing = (-0.4).sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val isLightSurface = MaterialTheme.colorScheme.background.luminance() > 0.5f
                                            val onlineGreen = if (isLightSurface) Color(0xFF047857) else Color(0xFF10B981)
                                            Surface(
                                                onClick = {
                                                    viewModel.activeTab = 4
                                                    viewModel.settingsCategory = "Accounts"
                                                },
                                                shape = RoundedCornerShape(20.dp),
                                                color = if (activeRegisteredCount > 0) {
                                                    onlineGreen.copy(alpha = 0.14f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                                },
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (activeRegisteredCount > 0) onlineGreen.copy(alpha = 0.45f)
                                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                                ),
                                                modifier = Modifier.testTag("topbar_sip_status_pill")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .clip(CircleShape)
                                                            .background(
                                                                if (activeRegisteredCount > 0) onlineGreen
                                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                            )
                                                    )
                                                    Text(
                                                        text = if (activeRegisteredCount > 0) "$activeRegisteredCount Live" else "Standby",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (activeRegisteredCount > 0) onlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Permission readiness banner if Microphone, Camera (when video enabled), or Notification permission is pending
                                    val needsMediaOrNotifPermission = remember(viewModel.missingCallPermissions, viewModel.videoEnabled) {
                                        viewModel.missingCallPermissions.contains(Manifest.permission.RECORD_AUDIO) ||
                                            (viewModel.videoEnabled && viewModel.missingCallPermissions.contains(Manifest.permission.CAMERA)) ||
                                            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                viewModel.missingCallPermissions.contains(Manifest.permission.POST_NOTIFICATIONS))
                                    }
                                    if (needsMediaOrNotifPermission) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.MicOff,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "Microphone${if (viewModel.videoEnabled) ", camera" else ""}, & notifications needed for background VoIP calls",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                TextButton(
                                                    onClick = {
                                                        permissionLauncher.launch(viewModel.requiredCallPermissions().toTypedArray())
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                    modifier = Modifier
                                                        .defaultMinSize(minHeight = 48.dp)
                                                        .testTag("grant_permissions_button")
                                                ) {
                                                    Text(
                                                        text = "Enable",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (viewModel.activeTab == 1) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 52.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                                .border(
                                                    width = 1.dp,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                                                    shape = RoundedCornerShape(14.dp)
                                                )
                                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = "Search directory",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(vertical = 4.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                if (viewModel.searchQuery.isEmpty()) {
                                                    Text(
                                                        text = "Search VoIP directory...",
                                                        style = MaterialTheme.typography.bodyMedium.copy(
                                                            fontSize = 15.sp,
                                                            lineHeight = 20.sp
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                BasicTextField(
                                                    value = viewModel.searchQuery,
                                                    onValueChange = { viewModel.searchQuery = it },
                                                    singleLine = true,
                                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontSize = 15.sp,
                                                        lineHeight = 20.sp
                                                    ),
                                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                    keyboardActions = KeyboardActions(
                                                        onSearch = {
                                                            focusManager.clearFocus(force = true)
                                                            keyboardController?.hide()
                                                        }
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("directory_search_input")
                                                )
                                            }
                                            if (viewModel.searchQuery.isNotEmpty()) {
                                                IconButton(
                                                    onClick = { viewModel.searchQuery = "" },
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("clear_search_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = "Clear Search",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            bottomBar = {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                ) {
                                    if (!viewModel.isPremiumActive) {
                                        AdBannerBar(
                                            isPremiumActive = viewModel.isPremiumActive,
                                            isVisible = viewModel.activeCall.state == "Idle" && !drawerState.isOpen && !isDialerVisible,
                                            onUpgradeClick = { viewModel.navigateToScreen("PremiumCenter") },
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(24.dp))
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                                shape = RoundedCornerShape(24.dp)
                                            )
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceAround,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        GlassyTabItem(
                                            icon = Icons.Default.Home,
                                            label = "Hub",
                                            isSelected = viewModel.activeTab == 0,
                                            tag = "tab_hub",
                                            onClick = {
                                                viewModel.settingsCategory = null
                                                viewModel.activeTab = 0
                                            }
                                        )
                                        GlassyTabItem(
                                            icon = Icons.Default.Person,
                                            label = "Contacts",
                                            isSelected = viewModel.activeTab == 1,
                                            tag = "tab_contacts",
                                            onClick = {
                                                viewModel.settingsCategory = null
                                                viewModel.activeTab = 1
                                            }
                                        )
                                        GlassyTabItem(
                                            icon = Icons.Default.History,
                                            label = "Logs",
                                            isSelected = viewModel.activeTab == 2,
                                            tag = "tab_logs",
                                            onClick = {
                                                viewModel.settingsCategory = null
                                                viewModel.activeTab = 2
                                            }
                                        )
                                        GlassyTabItem(
                                            icon = Icons.Default.AutoAwesome,
                                            label = "Labs",
                                            isSelected = viewModel.activeTab == 3,
                                            tag = "tab_coming_soon",
                                            onClick = {
                                                viewModel.settingsCategory = null
                                                viewModel.activeTab = 3
                                            }
                                        )
                                        GlassyTabItem(
                                            icon = Icons.Default.Settings,
                                            label = "Settings",
                                            isSelected = viewModel.activeTab == 4,
                                            tag = "tab_settings",
                                            onClick = {
                                                if (viewModel.activeTab == 4) {
                                                    viewModel.settingsCategory = null
                                                }
                                                viewModel.activeTab = 4
                                            }
                                        )
                                    }
                                }
                            }
                        },
                            floatingActionButton = {
                                if (viewModel.activeTab in 0..2 && !isDialerVisible) {
                                    FloatingActionButton(
                                        onClick = {
                                            focusManager.clearFocus(force = true)
                                            keyboardController?.hide()
                                            viewModel.showDialerSheet = true
                                        },
                                        modifier = Modifier
                                            .size(56.dp)
                                            .testTag("open_dialer_fab"),
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        shape = CircleShape,
                                        elevation = FloatingActionButtonDefaults.elevation(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Phone,
                                            contentDescription = "Open Phone Dialer",
                                            modifier = Modifier.size(24.dp)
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
                                    3 -> ComingSoonScreen(viewModel)
                                    4 -> SettingsScreen(viewModel)
                                }
                            }
                        }
                    }
                }
                "Settings" -> SettingsScreen(viewModel)
                "PremiumCenter" -> PremiumCenterScreen(viewModel)
                "About" -> AboutScreen(viewModel)
                "SipDiagnostics" -> SipDiagnosticsScreen(
                    viewModel = viewModel,
                    onBack = { viewModel.navigateBack() }
                )
                "TestConsole" -> TestConsoleScreen(viewModel)
                "AcdWallboard" -> AcdQueueScreen(viewModel)
                "RepoHub" -> TelephonyRepoHubScreen(viewModel)
                "ChatsPreview" -> ChatsScreen(viewModel)
            }
        }

        if (viewModel.showPbxImportDialog) {
            PbxImportDialog(
                viewModel = viewModel,
                onDismiss = { viewModel.showPbxImportDialog = false }
            )
        }

        if (viewModel.showIctPbxDialog) {
            IctPbxProvisioningDialog(
                viewModel = viewModel,
                onDismiss = { viewModel.showIctPbxDialog = false }
            )
        }

        SlidingDialerSheet(
            viewModel = viewModel,
            isVisible = isDialerVisible,
            onDismiss = {
                viewModel.showDialerSheet = false
            }
        )

        CallOverlayScreen(viewModel = viewModel)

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
                        Text("Multi-Line Evaluation", fontWeight = FontWeight.ExtraBold)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Start a 45-minute multi-line session to test up to 10 concurrent SIP and WSS lines, or upgrade in the Licensing Center for permanent access.",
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
                                    text = "Lines 4–10 remain active for 45 minutes during each evaluation session.",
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
                            viewModel.activateEvaluationPass()
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("start_evaluation_pass_button")
                    ) {
                        Text(
                            text = "Start 45m Pass",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                viewModel.showUnlockPromptDialog = false
                                viewModel.navigateToScreen("PremiumCenter")
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Go Pro", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        TextButton(
                            onClick = { viewModel.showUnlockPromptDialog = false },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Cancel", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                },
                shape = RoundedCornerShape(20.dp)
            )
        }

        if (viewModel.showPrivacyDialog) {
            PrivacyPolicyAndTermsDialog(onDismiss = { viewModel.showPrivacyDialog = false })
        }
    }
}

@Composable
fun GlassyTabItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    tag: String = "",
    onClick: () -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .let { if (tag.isNotEmpty()) it.testTag(tag) else it }
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isSelected) activeColor.copy(alpha = 0.1f) else Color.Transparent)
                .padding(5.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isSelected) activeColor else inactiveColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = if (isSelected) activeColor else inactiveColor
        )
    }
}

@Composable
fun PrivacyPolicyAndTermsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Privacy & Terms", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Local Data & Credentials",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "AeroSIP Softphone stores your SIP/WSS account profiles, call history, audio/video preferences, and recordings exclusively on your device. Signaling credentials are transmitted only to the SIP, TLS, or WebSocket server you explicitly configure.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Hardware Permissions",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Microphone, Bluetooth, Camera (when video calling is enabled), and Notification permissions are used solely to place, receive, and manage active VoIP calls.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Subscriptions",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Pro subscriptions are processed and managed directly through Google Play Billing.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("privacy_close_button")
            ) {
                Text("Close", maxLines = 1)
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}
