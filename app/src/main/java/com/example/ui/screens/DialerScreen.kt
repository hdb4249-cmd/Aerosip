package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SipAccount
import com.example.ui.MainViewModel
import com.example.ui.theme.AeroMonoFontFamily
import com.example.ui.theme.emeraldAccentColor
import com.example.voip.T9DialerMatcher
import com.example.voip.VoipNetworkDiagnostics

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SlidingDialerSheet(
    viewModel: MainViewModel,
    isVisible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isVisible) {
        BackHandler {
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top App Bar / Header with explicit Back Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .testTag("dismiss_dialer_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = "Phone Dialer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Account Selection line to place call from
                val accountsList by viewModel.accounts.collectAsStateWithLifecycle()
                val registeredLines = remember(accountsList) {
                    accountsList.filter { it.status == "Registered" }
                }

                var selectedAccount by remember { mutableStateOf<SipAccount?>(null) }
                var diagnosticAccountForShow by remember { mutableStateOf<SipAccount?>(null) }
                var isVideoMode by remember(viewModel.videoEnabled, isVisible) { mutableStateOf(viewModel.videoEnabled) }
                val context = LocalContext.current
                var pendingDialAfterPermission by remember { mutableStateOf(false) }
                var permissionNotice by remember(isVisible) { mutableStateOf<String?>(null) }

                val callPermissionsLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.refreshMissingPermissions(context)
                    if (pendingDialAfterPermission && viewModel.dialInput.isNotBlank()) {
                        pendingDialAfterPermission = false
                        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (!micGranted) {
                            permissionNotice = "Microphone permission is required to place VoIP calls."
                        } else {
                            permissionNotice = null
                            val camGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            viewModel.placeCall(
                                number = viewModel.dialInput,
                                accountId = selectedAccount?.id ?: registeredLines.firstOrNull()?.id,
                                isVideo = isVideoMode && camGranted
                            )
                            onDismiss()
                        }
                    }
                }

                // Auto-select preferred outbound registered account if available
                LaunchedEffect(registeredLines, viewModel.defaultOutboundAccountId) {
                    if (selectedAccount == null || !registeredLines.any { it.id == selectedAccount?.id }) {
                        selectedAccount = viewModel.getPreferredOutboundAccount() ?: registeredLines.firstOrNull()
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = "SELECT REGISTERED DEVICE (SCROLL TO CHOOSE):",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    if (registeredLines.isEmpty()) {
                        Card(
                            onClick = {
                                onDismiss()
                                viewModel.navigateToTab(0)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .testTag("dialer_register_device_cta"),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                            ),
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "No registered devices. Please register a device in Hub.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Tap to open Hub & activate a SIP line",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(registeredLines, key = { it.id }) { account ->
                                val isSelected = selectedAccount?.id == account.id
                                Card(
                                    modifier = Modifier
                                        .width(185.dp)
                                        .clickable { selectedAccount = account },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        }
                                    ),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                        }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFF4CAF50))
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = account.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            
                                            // Diagnostic button icon
                                            IconButton(
                                                onClick = { diagnosticAccountForShow = account },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Info,
                                                    contentDescription = "Device variables / diagnostic info",
                                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${account.username}@${account.domain}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Show diagnostic inspector popup if requested
                diagnosticAccountForShow?.let { diagnosticAcc ->
                    SipConnectionDiagnosticDialog(
                        account = diagnosticAcc,
                        stunServer = viewModel.stunServer,
                        verifyTls = viewModel.verifyTlsCertificates,
                        mediaEncryption = viewModel.mediaEncryption,
                        onDismiss = { diagnosticAccountForShow = null }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Dial Display Panel
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .height(72.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = viewModel.dialInput,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = if (viewModel.dialInput.length > 12) 26.sp else 36.sp
                        ),
                        fontFamily = AeroMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (viewModel.dialInput.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                .combinedClickable(
                                    onClick = { viewModel.dialInput = viewModel.dialInput.dropLast(1) },
                                    onLongClick = { viewModel.dialInput = "" }
                                )
                                .testTag("dialer_backspace_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "Backspace (hold to clear)",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Live Dialplan Target URI Preview
                val dialPreviewUri = remember(
                    viewModel.dialInput,
                    selectedAccount,
                    viewModel.dialplanCountryCode,
                    viewModel.dialplanOutboundPrefix,
                    viewModel.dialplanStripDigits,
                    viewModel.dialplanStripLeadingPlus,
                    viewModel.dialplanNormalizeFormatting
                ) {
                    if (viewModel.dialInput.isNotBlank() && selectedAccount != null) {
                        viewModel.formatDialPreview(viewModel.dialInput, selectedAccount)
                    } else ""
                }
                if (dialPreviewUri.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(0.95f)
                    ) {
                        Text(
                            text = "Target: $dialPreviewUri",
                            fontSize = 11.sp,
                            fontFamily = AeroMonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth(0.95f)
                )

                // Quick matching contacts (true T9 + digit search)
                val contactsList by viewModel.contacts.collectAsStateWithLifecycle()
                val matchingContacts = remember(contactsList, viewModel.dialInput) {
                    T9DialerMatcher.filterContacts(contactsList, viewModel.dialInput, limit = 4)
                }

                if (matchingContacts.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(matchingContacts, key = { it.id }) { contact ->
                            SuggestionChip(
                                onClick = {
                                    viewModel.dialInput = contact.phone
                                },
                                label = {
                                    Text(
                                        text = "${contact.name} (${contact.phone})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Keypad grid
                val rows = listOf(
                    listOf(DialerKeySpec("1", ""), DialerKeySpec("2", "A B C"), DialerKeySpec("3", "D E F")),
                    listOf(DialerKeySpec("4", "G H I"), DialerKeySpec("5", "J K L"), DialerKeySpec("6", "M N O")),
                    listOf(DialerKeySpec("7", "P Q R S"), DialerKeySpec("8", "T U V"), DialerKeySpec("9", "W X Y Z")),
                    listOf(DialerKeySpec("*", ""), DialerKeySpec("0", "+"), DialerKeySpec("#", ""))
                )

                Column(
                    modifier = Modifier.fillMaxWidth(0.95f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rows.forEach { rowSpec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                        ) {
                            rowSpec.forEach { keySpec ->
                                KeypadButton(
                                    spec = keySpec,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (viewModel.dialInput.length < 64) {
                                            viewModel.dialInput += keySpec.digit
                                        }
                                    },
                                    onLongClick = if (keySpec.digit == "0") {
                                        {
                                            if (viewModel.dialInput.length < 64) {
                                                viewModel.dialInput += "+"
                                            }
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Call Mode selector: Voice vs HD Video
                Row(
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !isVideoMode,
                        onClick = {
                            isVideoMode = false
                            viewModel.videoEnabled = false
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = "Voice Call Mode",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = "Voice Call",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("dial_mode_voice")
                    )

                    FilterChip(
                        selected = isVideoMode,
                        onClick = {
                            isVideoMode = true
                            viewModel.videoEnabled = true
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                                try {
                                    callPermissionsLauncher.launch(
                                        buildList {
                                            add(Manifest.permission.CAMERA)
                                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                                add(Manifest.permission.RECORD_AUDIO)
                                            }
                                        }.toTypedArray()
                                    )
                                } catch (_: Exception) {}
                            }
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = "HD Video Call Mode",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = "HD Video",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("dial_mode_video")
                    )
                }

                permissionNotice?.let { notice ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth(0.95f)
                            .padding(bottom = 10.dp)
                            .testTag("dialer_permission_notice")
                    ) {
                        Text(
                            text = notice,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Primary Call Action Button
                val dialContentColor = if (isVideoMode) Color.White else MaterialTheme.colorScheme.onPrimary
                Button(
                    onClick = {
                        if (viewModel.dialInput.isNotBlank()) {
                            permissionNotice = null
                            val missingMedia = buildList {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                                    add(Manifest.permission.RECORD_AUDIO)
                                }
                                if (isVideoMode && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                                    add(Manifest.permission.CAMERA)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            if (missingMedia.isNotEmpty() &&
                                (missingMedia.contains(Manifest.permission.RECORD_AUDIO) || missingMedia.contains(Manifest.permission.CAMERA))) {
                                try {
                                    pendingDialAfterPermission = true
                                    callPermissionsLauncher.launch(missingMedia.toTypedArray())
                                } catch (_: Exception) {
                                    pendingDialAfterPermission = false
                                    viewModel.placeCall(
                                        number = viewModel.dialInput,
                                        accountId = selectedAccount?.id ?: registeredLines.firstOrNull()?.id,
                                        isVideo = isVideoMode
                                    )
                                    onDismiss()
                                }
                            } else {
                                viewModel.placeCall(
                                    number = viewModel.dialInput,
                                    accountId = selectedAccount?.id ?: registeredLines.firstOrNull()?.id,
                                    isVideo = isVideoMode
                                )
                                onDismiss()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isVideoMode) Color(0xFF0284C7) else MaterialTheme.colorScheme.primary,
                        contentColor = dialContentColor
                    ),
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .height(56.dp)
                        .testTag("dial_button"),
                    shape = RoundedCornerShape(28.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isVideoMode) Icons.Default.Videocam else Icons.Default.Call,
                            contentDescription = if (isVideoMode) "Place Video Call" else "Place Call",
                            tint = dialContentColor
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isVideoMode) "VIDEO CALL" else "DIAL",
                            color = dialContentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 0.8.sp,
                            maxLines = 1
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

data class DialerKeySpec(val digit: String, val alph: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeypadButton(
    spec: DialerKeySpec,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = modifier
            .sizeIn(maxWidth = 72.dp, maxHeight = 72.dp)
            .aspectRatio(1f)
            .clip(CircleShape)
            .combinedClickable(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = onLongClick?.let { longAction ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longAction()
                    }
                }
            ),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = spec.digit,
                fontSize = 26.sp,
                fontFamily = AeroMonoFontFamily,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (spec.alph.isNotEmpty()) {
                Text(
                    text = spec.alph,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
fun SipConnectionDiagnosticDialog(
    account: SipAccount,
    stunServer: String = "stun.l.google.com:19302",
    verifyTls: Boolean = true,
    mediaEncryption: String = "optional",
    onDismiss: () -> Unit
) {
    var selectedProtocol by remember { mutableStateOf(account.transport.uppercase().ifBlank { "UDP" }) }
    var pingInProgress by remember { mutableStateOf(false) }
    var pingLatency by remember { mutableStateOf<Long?>(null) }
    var natSummary by remember { mutableStateOf("Probing STUN...") }
    var diagnosticLog by remember { mutableStateOf<List<String>>(emptyList()) }

    val probePort = remember(selectedProtocol, account.port) {
        when (selectedProtocol) {
            "TLS" -> if (account.port == "5060" || account.port.isBlank()) 5061 else account.port.toIntOrNull() ?: 5061
            "WSS" -> if (account.port == "5060" || account.port == "5061" || account.port.isBlank()) 443 else account.port.toIntOrNull() ?: 443
            else -> account.port.toIntOrNull() ?: 5060
        }
    }

    LaunchedEffect(selectedProtocol) {
        pingInProgress = true
        pingLatency = null
        natSummary = "Querying STUN..."
        val logs = mutableListOf<String>()
        logs.add("[INFO] Resolving domain: ${account.domain} ($selectedProtocol:$probePort)")
        diagnosticLog = logs.toList()

        val probeResult = VoipNetworkDiagnostics.probeServerConnectivity(
            host = account.domain,
            port = probePort,
            transport = selectedProtocol,
            verifyTls = verifyTls
        )
        logs.add(
            if (probeResult.resolvedIp != null) "[DNS] Resolved ${account.domain} -> ${probeResult.resolvedIp}"
            else "[DNS] Failed to resolve ${account.domain}"
        )
        logs.add("[$selectedProtocol] ${probeResult.detailMessage}")
        pingLatency = if (probeResult.reachable) probeResult.latencyMs else null

        val stunResult = VoipNetworkDiagnostics.probeStunBinding(stunServer)
        natSummary = if (stunResult.success && stunResult.mappedPublicAddress != null) {
            stunResult.mappedPublicAddress
        } else {
            stunResult.detailMessage
        }
        logs.add("[STUN] ${stunResult.detailMessage} (${stunResult.rttMs}ms)")

        diagnosticLog = logs
        pingInProgress = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("diagnostic_close_button")
            ) {
                Text("Close", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = "SIP Connection Diagnostics",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Profile: ${account.name}",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "${account.username}@${account.domain}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Transport Protocol Check:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("UDP", "TCP", "TLS", "WSS").forEach { proto ->
                        val isSel = selectedProtocol == proto
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedProtocol = proto },
                            color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    text = proto,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Target Port:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = when (selectedProtocol) {
                                    "TLS" -> "$probePort (TLS Secure)"
                                    "WSS" -> "$probePort (WSS Secure)"
                                    else -> "$probePort ($selectedProtocol)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("STUN Mapped IP:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = natSummary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Media Security:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val isWss = selectedProtocol == "WSS"
                            val (mediaLabel, isSecureMedia) = when {
                                isWss -> "DTLS-SRTP (WebRTC)" to true
                                mediaEncryption == "mandatory" -> "SRTP Mandatory" to true
                                mediaEncryption == "off" -> "RTP (Unencrypted)" to false
                                else -> "SRTP Optional (SDES)" to true
                            }
                            Text(
                                mediaLabel,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isSecureMedia) emeraldAccentColor() else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Probe Latency:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (pingInProgress) {
                                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.dp)
                            } else {
                                Text(
                                    text = if (pingLatency != null) "${pingLatency} ms" else "Unreachable / Timeout",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pingLatency != null) emeraldAccentColor() else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val clipboardManager = LocalClipboardManager.current
                var traceCopied by remember(selectedProtocol) { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Probe Trace:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(
                        onClick = {
                            if (diagnosticLog.isNotEmpty()) {
                                clipboardManager.setText(AnnotatedString(diagnosticLog.joinToString("\n")))
                                traceCopied = true
                            }
                        },
                        enabled = diagnosticLog.isNotEmpty(),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("copy_probe_trace_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy trace",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (traceCopied) "Copied" else "Copy Trace",
                            fontSize = 11.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 180.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                        .padding(8.dp)
                ) {
                    androidx.compose.foundation.lazy.LazyColumn {
                        items(diagnosticLog) { logLine ->
                            Text(
                                text = logLine,
                                color = when {
                                    logLine.contains("Failed", true) || logLine.contains("Unreachable", true) -> Color(0xFFEF4444)
                                    logLine.contains("[TLS]") || logLine.contains("[WSS]") -> Color(0xFF00B4D8)
                                    else -> Color(0xFF81C784)
                                },
                                fontFamily = AeroMonoFontFamily,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    )
}
