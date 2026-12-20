package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SipAccount
import com.example.ui.MainViewModel
import com.example.voip.CallAlertManager
import com.example.voip.DialplanEngine
import com.example.ui.theme.amberAccentColor
import com.example.ui.theme.emeraldAccentColor
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val selectedCategory = viewModel.settingsCategory

    if (selectedCategory != null) {
        BackHandler {
            viewModel.settingsCategory = null
        }
    }

    val isStandalone = viewModel.currentScreen == "Settings"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (isStandalone) Modifier.navigationBarsPadding().imePadding() else Modifier)
    ) {
        if (isStandalone || selectedCategory != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                    .then(if (isStandalone) Modifier.statusBarsPadding() else Modifier)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (selectedCategory != null) {
                            viewModel.settingsCategory = null
                        } else {
                            viewModel.navigateBack()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (selectedCategory != null) "Back to categories" else "Back",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Text(
                    text = selectedCategory ?: "Settings & Accounts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedContent(
            targetState = selectedCategory,
            transitionSpec = {
                slideInHorizontally { if (it > 0) it else -it } + fadeIn() togetherWith
                    slideOutHorizontally { if (it > 0) -it else it } + fadeOut()
            },
            label = "SettingsAnim"
        ) { targetCat ->
            when (targetCat) {
                null -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp)
                    ) {
                        item {
                            SettingsCategoryItem(Icons.Default.AccountCircle, "Devices & Lines", "Manage registered SIP / WSS accounts & active outbound line") {
                                viewModel.settingsCategory = "Accounts"
                            }
                            SettingsCategoryItem(Icons.Default.NotificationsActive, "Ringtones & Alerts", "System default or personal ringtone & notification mode") {
                                viewModel.settingsCategory = "Ringtones"
                            }
                            SettingsCategoryItem(Icons.Default.Mic, "Call Recordings & Purge", "Recording quality (8–48 kHz), auto-record & 30-day auto-purge") {
                                viewModel.settingsCategory = "Recordings"
                            }
                            SettingsCategoryItem(Icons.Default.Phone, "Audio & Codecs", "Echo cancellation, codecs, and microphone gain") {
                                viewModel.settingsCategory = "Audio"
                            }
                            SettingsCategoryItem(Icons.Default.Call, "Calls & Forwarding", "Auto-answer, call waiting, forwarding, and DTMF") {
                                viewModel.settingsCategory = "Calls"
                            }
                            SettingsCategoryItem(Icons.Default.Dialpad, "Dialplan Rules", "Country code, outbound prefix, and number rewriting") {
                                viewModel.settingsCategory = "Dialplan"
                            }
                            SettingsCategoryItem(Icons.Default.Refresh, "Connectivity & NAT", "STUN/NAT traversal, TLS certificates, and keep-alives") {
                                viewModel.settingsCategory = "Connectivity"
                            }
                            SettingsCategoryItem(Icons.Default.Bluetooth, "Bluetooth Audio", "Headset SCO/BLE call audio routing") {
                                viewModel.settingsCategory = "Bluetooth"
                            }
                            SettingsCategoryItem(Icons.Default.Person, "Contacts & Caller ID", "Directory matching and caller resolution") {
                                viewModel.settingsCategory = "Contacts"
                            }
                            SettingsCategoryItem(Icons.Default.Videocam, "Voice & HD Video Call Settings", "Resolution, framerate & outbound HD video calling") {
                                viewModel.settingsCategory = "Video"
                            }
                            SettingsCategoryItem(Icons.Default.Palette, "Theme & Appearance", "Light/dark theme mode and dynamic accents") {
                                viewModel.settingsCategory = "Customize"
                            }
                            SettingsCategoryItem(Icons.Default.Settings, "Advanced & Diagnostics", "User-Agent header, SIP Packet Inspector & self-check") {
                                viewModel.settingsCategory = "Advanced"
                            }
                        }
                    }
                }
                "Accounts", "Devices & Lines" -> AccountSettingsPanel(viewModel)
                "Ringtones", "Ringtones & Alerts" -> RingtonesSettingsPanel(viewModel)
                "Recordings" -> CallRecordingsSettingsPanel(viewModel)
                "Audio", "Audio & Codecs" -> AudioSettingsPanel(viewModel)
                "Video" -> VideoSettingsPanel(viewModel)
                "Connectivity" -> ConnectivityPanel(viewModel)
                "Customize" -> CustomizePanel(viewModel)
                "Contacts" -> ContactsPanel(viewModel)
                "Calls" -> CallsSettingsPanel(viewModel)
                "Dialplan" -> DialplanPanel(viewModel)
                "Bluetooth" -> BluetoothPanel(viewModel)
                "Advanced" -> AdvancedPanel(viewModel)
            }
        }
    }
}

@Composable
fun SettingsCategoryItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        color = Color.Transparent
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(16.dp)
                )
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f),
                modifier = Modifier.padding(start = 74.dp)
            )
        }
    }
}

@Composable
fun AccountSettingsPanel(viewModel: MainViewModel) {
    val accountsList by viewModel.accounts.collectAsStateWithLifecycle()
    var isCreatingNew by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccount?>(null) }

    val primaryAccounts = remember(accountsList) { accountsList.filter { it.isPrimary } }
    val extendedAccounts = remember(accountsList) { accountsList.filter { !it.isPrimary } }
    val activeOutbound = viewModel.getPreferredOutboundAccount()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            val isUnlockedStatus = viewModel.isEvaluationActive || viewModel.isPremiumActive
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isUnlockedStatus) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    }
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                viewModel.isPremiumActive -> "PRO LICENSE ACTIVE"
                                viewModel.isEvaluationActive -> "45-MIN MULTI-LINE PASS ACTIVE"
                                else -> "STANDARD MODE (3 PRIMARY LINES)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isUnlockedStatus) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (isUnlockedStatus) Icons.Default.LockOpen else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isUnlockedStatus) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (viewModel.isPremiumActive) {
                        Text(
                            text = "Enterprise license active. All 10 SIP and WSS lines operate concurrently with no time limit.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else if (viewModel.isEvaluationActive) {
                        val minutes = viewModel.evaluationTimeLeftSecs / 60
                        val seconds = viewModel.evaluationTimeLeftSecs % 60
                        val tickerStr = String.format(Locale.US, "%02d:%02d", minutes, seconds)

                        Text(
                            text = "Extended lines 4–10 are active for this session. Remaining time: $tickerStr.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Column {
                            Text(
                                text = "Standard mode includes 3 concurrent primary SIP lines. Start a 45-minute pass or upgrade to Pro to enable lines 4–10.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { viewModel.showUnlockPromptDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_unlock_lines_button")
                            ) {
                                Icon(Icons.Default.LockOpen, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Start 45m Pass",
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
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Active Outbound Line",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = activeOutbound?.let { "${it.name} (${it.username}@${it.domain})" }
                                    ?: "No device registered yet",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.registerAllEligibleAccounts() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("settings_register_all_button")
                        ) {
                            Text("Register All", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { viewModel.unregisterAllAccounts() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("settings_unregister_all_button")
                        ) {
                            Text("Go Offline", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Primary Lines (${primaryAccounts.size}/3)",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        items(primaryAccounts, key = { it.id }) { acc ->
            SipAccountSettingsRow(acc = acc, viewModel = viewModel, onEditClick = { editingAccount = acc })
        }

        item {
            val isUnlocked = viewModel.isEvaluationActive || viewModel.isPremiumActive
            Text(
                text = "Extended Lines (${extendedAccounts.size}/7)",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = if (isUnlocked) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(extendedAccounts, key = { it.id }) { acc ->
            val isUnlocked = viewModel.isEvaluationActive || viewModel.isPremiumActive
            SipAccountSettingsRow(
                acc = acc,
                viewModel = viewModel,
                isEvaluationLocked = !isUnlocked,
                onEditClick = { editingAccount = acc }
            )
        }

        item {
            OutlinedButton(
                onClick = { isCreatingNew = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(top = 6.dp)
                    .testTag("settings_add_account_button"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Add Account",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (isCreatingNew) {
        AccountWizardDialog(
            accountToEdit = null,
            onDismiss = { isCreatingNew = false },
            onSave = { id, name, user, pass, dom, prt, trans, disp, isPri, accType ->
                viewModel.saveAccount(id, name, user, pass, dom, prt, trans, disp, isPri, accType)
                isCreatingNew = false
            },
            primaryAccountsCount = primaryAccounts.size
        )
    }

    if (editingAccount != null) {
        AccountWizardDialog(
            accountToEdit = editingAccount,
            onDismiss = { editingAccount = null },
            onSave = { id, name, user, pass, dom, prt, trans, disp, isPri, accType ->
                viewModel.saveAccount(id, name, user, pass, dom, prt, trans, disp, isPri, accType)
                editingAccount = null
            },
            primaryAccountsCount = primaryAccounts.size
        )
    }
}

@Composable
fun SipAccountSettingsRow(
    acc: SipAccount,
    viewModel: MainViewModel,
    isEvaluationLocked: Boolean = false,
    onEditClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        border = if (isEvaluationLocked) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.15f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isEvaluationLocked) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.1f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked Line",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                val statusColor = when (acc.status) {
                    "Registered" -> emeraldAccentColor()
                    "Registering..." -> amberAccentColor()
                    "Registration Failed" -> MaterialTheme.colorScheme.error
                    else -> Color(0xFF9E9E9E)
                }

                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isEvaluationLocked) "Extended Line Slot" else acc.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        color = if (isEvaluationLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val badgeColor = when {
                        acc.accountType.contains("TLS", true) -> Color(0xFF8B5CF6)
                        acc.accountType.contains("WSS", true) || acc.accountType.contains("WebRTC", true) -> Color(0xFF06B6D4)
                        acc.accountType.contains("IAX", true) -> Color(0xFFFF9800)
                        acc.accountType.contains("XMPP", true) -> Color(0xFF4CAF50)
                        else -> Color(0xFF2196F3)
                    }
                    val shortType = when {
                        acc.accountType.contains("TLS", true) -> "TLS"
                        acc.accountType.contains("WSS", true) || acc.accountType.contains("WebRTC", true) -> "WSS"
                        acc.accountType.contains("IAX", true) -> "IAX2"
                        acc.accountType.contains("XMPP", true) -> "XMPP"
                        else -> "SIP"
                    }
                    Box(
                        modifier = Modifier
                            .background(badgeColor.copy(alpha = 0.15f), shape = RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = shortType,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = badgeColor,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = if (isEvaluationLocked) "Unlock extended access to configure" else "${acc.username}@${acc.domain}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!isEvaluationLocked) {
                    if (acc.errorMessage.isNotBlank() && (acc.status == "Registration Failed" || acc.isActiveRegistration)) {
                        Text(
                            text = "Error: ${acc.errorMessage}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = acc.status,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (acc.status) {
                                "Registered" -> emeraldAccentColor()
                                "Registering..." -> amberAccentColor()
                                "Registration Failed" -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            if (isEvaluationLocked) {
                Button(
                    onClick = { viewModel.showUnlockPromptDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.LockOpen, null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Unlock", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            } else {
                val isPreferredOutbound = viewModel.defaultOutboundAccountId == acc.id
                var showMenu by remember(acc.id) { mutableStateOf(false) }
                var showDeleteConfirm by remember(acc.id) { mutableStateOf(false) }

                Switch(
                    checked = acc.isActiveRegistration,
                    onCheckedChange = { toggleChecked ->
                        viewModel.toggleAccountRegistration(acc.id, toggleChecked)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_line_menu_${acc.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More line actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(if (isPreferredOutbound) "Default Outbound (Active)" else "Set as Default Outbound")
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isPreferredOutbound) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (isPreferredOutbound) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            onClick = {
                                showMenu = false
                                viewModel.setDefaultOutboundAccount(acc.id)
                            },
                            modifier = Modifier.testTag("set_default_line_${acc.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Account") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onEditClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Account", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                showMenu = false
                                showDeleteConfirm = true
                            }
                        )
                    }
                }

                if (showDeleteConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteConfirm = false },
                        title = { Text("Remove SIP Line?", fontWeight = FontWeight.Bold) },
                        text = {
                            Text("Delete '${acc.name}' (${acc.username}@${acc.domain})? Any active registration for this line will be disconnected.")
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showDeleteConfirm = false
                                    viewModel.deleteAccount(acc.id)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Remove", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { showDeleteConfirm = false },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Cancel")
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountWizardDialog(
    accountToEdit: SipAccount? = null,
    onDismiss: () -> Unit,
    onSave: (id: Int?, name: String, user: String, pass: String, dom: String, prt: String, trans: String, disp: String, isPri: Boolean, accType: String) -> Unit,
    primaryAccountsCount: Int
) {
    var accountType by remember {
        mutableStateOf(
            when (accountToEdit?.accountType) {
                "SIP", "SIP (UDP/TCP)" -> "SIP (UDP/TCP)"
                "SIP (TLS)" -> "SIP (TLS)"
                "WSS (WebRTC/SIP-over-WS)", "WSS" -> "WSS (WebRTC/SIP-over-WS)"
                "IAX", "IAX2" -> "IAX2"
                "XMPP" -> "XMPP"
                else -> "SIP (UDP/TCP)"
            }
        )
    }
    var name by remember { mutableStateOf(accountToEdit?.name ?: "") }
    var username by remember { mutableStateOf(accountToEdit?.username ?: "") }
    var password by remember { mutableStateOf(accountToEdit?.password ?: "") }
    var passwordVisible by remember { mutableStateOf(false) }
    var domain by remember { mutableStateOf(accountToEdit?.domain ?: "") }
    var port by remember { mutableStateOf(accountToEdit?.port ?: "5060") }
    var transport by remember { mutableStateOf(accountToEdit?.transport ?: "UDP") }
    var displayName by remember { mutableStateOf(accountToEdit?.displayName ?: "") }

    val standardPorts = remember { setOf("", "5060", "5061", "443", "4569", "5222") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (accountToEdit == null) "Add Line Profile" else "Edit Line Profile",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "Protocol Type",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    val protocolOptions = listOf(
                        "SIP (UDP/TCP)" to "SIP (UDP/TCP)",
                        "SIP (TLS)" to "SIP (TLS)",
                        "WSS (WebRTC/SIP-over-WS)" to "WSS (SIP-over-WS)"
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        protocolOptions.forEach { (typeKey, shortLabel) ->
                            val isSelected = accountType == typeKey
                            FilterChip(
                                selected = isSelected,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                onClick = {
                                    accountType = typeKey
                                    when (typeKey) {
                                        "SIP (TLS)" -> {
                                            transport = "TLS"
                                            if (port in standardPorts) port = "5061"
                                        }
                                        "WSS (WebRTC/SIP-over-WS)" -> {
                                            transport = "WSS"
                                            if (port in standardPorts) port = "443"
                                        }
                                        else -> {
                                            if (transport !in listOf("UDP", "TCP")) transport = "UDP"
                                            if (port in standardPorts) port = "5060"
                                        }
                                    }
                                },
                                label = {
                                    Text(
                                        text = shortLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                item {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Line Label") },
                            placeholder = { Text("e.g. Office Line 1") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        OutlinedTextField(
                            value = domain,
                            onValueChange = { domain = it },
                            label = { Text("Domain / Server Host") },
                            placeholder = { Text("e.g. sip.company.com") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Port") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        if (accountType == "SIP (UDP/TCP)") {
                            Text(
                                text = "Transport",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("UDP", "TCP").forEach { proto ->
                                    FilterChip(
                                        selected = transport.equals(proto, ignoreCase = true),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                        onClick = {
                                            transport = proto
                                            if (port in standardPorts) {
                                                port = "5060"
                                            }
                                        },
                                        label = { Text(proto, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display Name (Caller ID)") },
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        if (name.isBlank() || username.isBlank() || domain.isBlank()) {
                            Text(
                                text = "Line Label, Username, and Server Domain are required to save.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && username.isNotBlank() && domain.isNotBlank()) {
                        val nextIsPrimary = accountToEdit?.isPrimary ?: (primaryAccountsCount < 3)
                        val defaultPort = when {
                            transport.equals("TLS", ignoreCase = true) || accountType == "SIP (TLS)" -> "5061"
                            transport.equals("WSS", ignoreCase = true) || accountType == "WSS (WebRTC/SIP-over-WS)" -> "443"
                            else -> "5060"
                        }
                        onSave(
                            accountToEdit?.id,
                            name,
                            username,
                            password,
                            domain,
                            port.ifBlank { defaultPort },
                            transport,
                            displayName,
                            nextIsPrimary,
                            accountType
                        )
                    }
                },
                enabled = name.isNotBlank() && username.isNotBlank() && domain.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("save_account_button")
            ) {
                Text("Save Line", fontWeight = FontWeight.Bold, maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun AudioSettingsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Audio Codec & Voice Profiles", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Echo Cancellation (AEC)", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.echoCancellation, onCheckedChange = { viewModel.echoCancellation = it })
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text("Microphone Software Gain")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = viewModel.audioGain,
                        onValueChange = { viewModel.audioGain = it },
                        valueRange = 1.0f..5.0f,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = String.format(Locale.US, "%.1fx", viewModel.audioGain), fontWeight = FontWeight.Bold)
                }
            }
        }

        Text("SIP Audio Codec Priorities", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)

        Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp) {
            Column {
                viewModel.selectedCodecs.forEachIndexed { idx, codec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable {
                                val current = viewModel.selectedCodecs.toMutableList()
                                current[idx] = codec.first to !codec.second
                                viewModel.selectedCodecs = current
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(codec.first, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Checkbox(
                            checked = codec.second,
                            onCheckedChange = {
                                val current = viewModel.selectedCodecs.toMutableList()
                                current[idx] = codec.first to it
                                viewModel.selectedCodecs = current
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoSettingsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Video Channel Configuration", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Outbound Video Calls", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.videoEnabled, onCheckedChange = { viewModel.videoEnabled = it })
                }

                HorizontalDivider()

                Column {
                    Text("Outbound Capture Resolution", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("1080p", "720p (HD)", "480p", "CIF").forEach { resVal ->
                            val isSelected = viewModel.resolution.contains(resVal)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.resolution = resVal },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                label = { Text(resVal, fontSize = 12.sp, maxLines = 1) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Column {
                    Text("Target Frame Rate", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(15, 30, 60).forEach { fr ->
                            val isSelected = viewModel.framerate == fr
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.framerate = fr },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                label = { Text("$fr FPS", fontSize = 12.sp, maxLines = 1) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Column {
                    Text("Default Camera Facing", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Front", "Back").forEach { facing ->
                            val isSelected = viewModel.cameraFacing.equals(facing, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.cameraFacing = facing },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                label = { Text("$facing Camera", fontSize = 12.sp, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectivityPanel(viewModel: MainViewModel) {
    var expiryText by remember(viewModel.refreshInterval) { mutableStateOf(viewModel.refreshInterval.toString()) }
    val accountsList by viewModel.accounts.collectAsStateWithLifecycle()
    val isAnyRegistering = remember(accountsList) { accountsList.any { it.status == "Registering..." } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Connectivity & NAT Traversal", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("UDP Keep-Alives (SIP ping)", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.keepAliveUDP, onCheckedChange = { viewModel.keepAliveUDP = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("TCP Keep-Alives (Persistent session)", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.keepAliveTCP, onCheckedChange = { viewModel.keepAliveTCP = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable STUN NAT Traversal", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.stunEnabled, onCheckedChange = { viewModel.stunEnabled = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Verify TLS Server Certificates")
                        if (isAnyRegistering) {
                            Text(
                                text = "Unavailable while registration is in progress",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = viewModel.verifyTlsCertificates,
                        enabled = !isAnyRegistering,
                        onCheckedChange = { viewModel.verifyTlsCertificates = it },
                        modifier = Modifier.testTag("verify_tls_switch")
                    )
                }

                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Media Encryption (SRTP)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    val encOptions = listOf(
                        "optional" to "Optional SRTP",
                        "mandatory" to "Mandatory",
                        "off" to "Off (RTP)"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        encOptions.forEach { (value, label) ->
                            val selected = viewModel.mediaEncryption == value
                            FilterChip(
                                selected = selected,
                                enabled = !isAnyRegistering,
                                onClick = { viewModel.mediaEncryption = value },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("media_enc_$value")
                            )
                        }
                    }
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = viewModel.stunServer,
                    onValueChange = { viewModel.stunServer = it },
                    label = { Text("STUN Server Host:Port") },
                    placeholder = { Text("stun.l.google.com:19302") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = expiryText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        expiryText = digits
                        digits.toIntOrNull()?.coerceIn(30, 3600)?.let { viewModel.refreshInterval = it }
                    },
                    label = { Text("REGISTER Expiry (seconds)") },
                    placeholder = { Text("300") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }
    }
}

@Composable
fun CustomizePanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Display Style & Themes",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "THEME MODE PREFERENCE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))

                val modes = listOf(
                    "System" to "System Default (Auto)",
                    "Light" to "Slate Light Mode",
                    "Dark" to "Neon Dark Mode"
                )

                modes.forEach { (modeKey, modeDisplay) ->
                    val isSel = viewModel.darkThemePreference == modeKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { viewModel.darkThemePreference = modeKey }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSel,
                            onClick = { viewModel.darkThemePreference = modeKey }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = modeDisplay,
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "DYNAMIC COLOR ACCENT",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))

                val accents = listOf(
                    "Cyber Neon" to "Cyber Neon (Cyan & Violet)",
                    "Teal Breeze" to "Teal Breeze (Ocean Shades)",
                    "Indigo Night" to "Indigo Night (Midnight Violet)"
                )

                accents.forEach { (accentKey, accentDisplay) ->
                    val isSel = viewModel.selectedThemeAccent == accentKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { viewModel.selectedThemeAccent = accentKey }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSel,
                            onClick = { viewModel.selectedThemeAccent = accentKey }
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = accentDisplay,
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ContactsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Contacts Directory Profile", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Match Caller ID with Directory", fontWeight = FontWeight.Medium)
                        Text(
                            "Automatically resolve inbound SIP caller names against saved contacts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = viewModel.contactsSyncEnabled,
                        onCheckedChange = { viewModel.contactsSyncEnabled = it }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallsSettingsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Call Routing Options", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto Answer Incoming Invites", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.autoAnswer, onCheckedChange = { viewModel.autoAnswer = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Call Waiting Notification", modifier = Modifier.weight(1f))
                    Switch(checked = viewModel.callWaiting, onCheckedChange = { viewModel.callWaiting = it })
                }

                HorizontalDivider()

                Column {
                    Text("DTMF Signaling Standard", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("RFC2833", "SIP INFO", "Inband").forEach { dtStr ->
                            FilterChip(
                                selected = viewModel.dtmfType == dtStr,
                                onClick = { viewModel.dtmfType = dtStr },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                label = { Text(dtStr, fontSize = 12.sp, maxLines = 1) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text("Forward Calls Outbound", modifier = Modifier.weight(1f, fill = false))
                        if (!viewModel.isPremiumActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    "PRO",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Switch(
                        checked = viewModel.callForwardingEnabled && viewModel.isPremiumActive,
                        onCheckedChange = { viewModel.setCallForwardingEnabledSafely(it) }
                    )
                }

                if (viewModel.callForwardingEnabled && viewModel.isPremiumActive) {
                    OutlinedTextField(
                        value = viewModel.callForwardingNumber,
                        onValueChange = { viewModel.callForwardingNumber = it },
                        label = { Text("Forwarding Target Number or SIP URI") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DialplanPanel(viewModel: MainViewModel) {
    var sampleNumber by remember { mutableStateOf("(415) 555-0199") }
    val previewUri = remember(
        sampleNumber,
        viewModel.dialplanCountryCode,
        viewModel.dialplanOutboundPrefix,
        viewModel.dialplanStripDigits,
        viewModel.dialplanStripLeadingPlus,
        viewModel.dialplanNormalizeFormatting
    ) {
        DialplanEngine.buildTargetUri(
            rawInput = sampleNumber,
            domain = "sip.company.com",
            port = "5060",
            transport = "UDP",
            config = viewModel.getCurrentDialplanConfig()
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Dialplan & Number Rewriting", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = viewModel.dialplanCountryCode,
                    onValueChange = { viewModel.dialplanCountryCode = it.trim() },
                    label = { Text("Default Country Code (for 10-digit numbers)") },
                    placeholder = { Text("+1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = viewModel.dialplanOutboundPrefix,
                    onValueChange = { viewModel.dialplanOutboundPrefix = it.trim() },
                    label = { Text("Outbound Trunk Prefix (Optional)") },
                    placeholder = { Text("e.g. 9") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Strip Leading Digits", fontWeight = FontWeight.Medium)
                        Text(
                            "Removes leading digits before adding prefix",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.dialplanStripDigits = (viewModel.dialplanStripDigits - 1).coerceAtLeast(0) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Decrease strip digits")
                        }
                        Text(
                            text = viewModel.dialplanStripDigits.toString(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = { viewModel.dialplanStripDigits = (viewModel.dialplanStripDigits + 1).coerceAtMost(6) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Increase strip digits")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Strip Leading '+' Sign", modifier = Modifier.weight(1f))
                    Switch(
                        checked = viewModel.dialplanStripLeadingPlus,
                        onCheckedChange = { viewModel.dialplanStripLeadingPlus = it }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Normalize Spaces, Dashes & Parentheses", modifier = Modifier.weight(1f))
                    Switch(
                        checked = viewModel.dialplanNormalizeFormatting,
                        onCheckedChange = { viewModel.dialplanNormalizeFormatting = it }
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "LIVE DIALPLAN TESTER",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = sampleNumber,
                    onValueChange = { sampleNumber = it },
                    label = { Text("Sample Dialed Input") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Text(
                    text = "Resulting URI: $previewUri",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
fun BluetoothPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Bluetooth Audio Routing", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Route Audio to Bluetooth Headset", fontWeight = FontWeight.Medium)
                        Text(
                            "Automatically switch active call audio to connected SCO/BLE headsets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = viewModel.bluetoothAutoRoute,
                        onCheckedChange = { viewModel.bluetoothAutoRoute = it }
                    )
                }
            }
        }
    }
}

@Composable
fun AdvancedPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Advanced SIP Signaling", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Custom SIP User-Agent Header",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (!viewModel.isPremiumActive) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.clickable { viewModel.navigateToScreen("PremiumCenter") }
                        ) {
                            Text(
                                "PRO ONLY",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = viewModel.customUserAgent,
                    onValueChange = {
                        if (viewModel.isPremiumActive) viewModel.customUserAgent = it
                    },
                    enabled = viewModel.isPremiumActive,
                    label = { Text("Custom User-Agent Header") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (viewModel.isPremiumActive) {
                        "Identifies AeroSIP Softphone in SIP REGISTER and INVITE headers for enterprise PBX interoperability."
                    } else {
                        "Free plan uses standard User-Agent headers. Upgrade to Pro for custom PBX branding."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Diagnostics & Verification Tools", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    if (!viewModel.isPremiumActive) {
                        Text(
                            text = "${viewModel.remainingFreeInspectorToday()}/${com.example.billing.FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT} left today",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Button(
                    onClick = { viewModel.openSipDiagnosticsWithQuota() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("advanced_open_sip_inspector"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open SIP Packet Inspector", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = { viewModel.navigateToScreen("TestConsole") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("advanced_open_self_check"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Connection Self-Check", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RingtonesSettingsPanel(viewModel: MainViewModel) {
    val context = LocalContext.current

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopRingtonePreview()
        }
    }

    val systemDefaultTitle = remember(context) {
        val defaultUri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        CallAlertManager.getRingtoneDisplayTitle(context, defaultUri)
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            @Suppress("DEPRECATION")
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }

            if (pickedUri == null || pickedUri == Uri.EMPTY) {
                viewModel.callNotificationMode = "Silent"
                viewModel.stopRingtonePreview()
            } else {
                val title = CallAlertManager.getRingtoneDisplayTitle(context, pickedUri)
                viewModel.updateCustomRingtone(pickedUri.toString(), title)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Ringtones & Call Notification Mode",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "INCOMING CALL ALERT MODE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                val alertModes = listOf(
                    "Ring + Vibrate" to "Play ringtone & vibrate",
                    "Ring Only" to "Play ringtone without vibration",
                    "Vibrate Only" to "Silent audio, vibrate on incoming call",
                    "Silent" to "Suppress ringtone & vibration (banner only)"
                )

                alertModes.forEach { (modeKey, modeDesc) ->
                    val isSelected = viewModel.callNotificationMode == modeKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.callNotificationMode = modeKey }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                            .testTag("notification_mode_${modeKey.lowercase().replace(" ", "_").replace("+", "and")}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { viewModel.callNotificationMode = modeKey }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(modeKey, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                text = modeDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "APP RINGTONE SOURCE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                val isDefaultSelected = viewModel.ringtoneMode != "Custom" || viewModel.customRingtoneUri.isBlank()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { viewModel.resetDefaultRingtone() }
                        .padding(vertical = 4.dp)
                        .testTag("ringtone_source_default"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isDefaultSelected,
                        onClick = { viewModel.resetDefaultRingtone() }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use Device Default Ringtone", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            text = "Current system tone: $systemDefaultTitle",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val openRingtonePicker = {
                    val existingUri = if (viewModel.customRingtoneUri.isNotBlank()) {
                        runCatching { Uri.parse(viewModel.customRingtoneUri) }.getOrNull()
                    } else {
                        RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                    }
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select AeroSIP Ringtone")
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
                    }
                    ringtonePickerLauncher.launch(intent)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (viewModel.customRingtoneUri.isNotBlank()) {
                                viewModel.ringtoneMode = "Custom"
                            } else {
                                openRingtonePicker()
                            }
                        }
                        .padding(vertical = 4.dp)
                        .testTag("ringtone_source_custom"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = !isDefaultSelected,
                        onClick = {
                            if (viewModel.customRingtoneUri.isNotBlank()) {
                                viewModel.ringtoneMode = "Custom"
                            } else {
                                openRingtonePicker()
                            }
                        }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Personal App Ringtone", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            text = if (viewModel.customRingtoneUri.isNotBlank()) viewModel.customRingtoneTitle else "Tap to select a custom ringtone",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider()

                Button(
                    onClick = openRingtonePicker,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("choose_personal_ringtone_button")
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Choose Personal Ringtone",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.toggleRingtonePreview() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("preview_ringtone_button")
                ) {
                    Icon(
                        imageVector = if (viewModel.isPreviewingRingtone) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (viewModel.isPreviewingRingtone) "Stop Preview" else "Test Sound",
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
fun CallRecordingsSettingsPanel(viewModel: MainViewModel) {
    val recordings = viewModel.callRecordings
    val totalKb = remember(recordings) { recordings.sumOf { it.sizeBytes } / 1024L }
    val effectiveQuality = viewModel.getEffectiveRecordingQuality()
    val effectiveRetention = viewModel.getEffectiveRetentionDays()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Call Recording & Retention Policy",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )

        viewModel.lastPurgeStatusMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Call Recording", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Allow saving local call audio during connected VoIP calls",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = viewModel.callRecordingEnabled,
                        onCheckedChange = { viewModel.callRecordingEnabled = it },
                        modifier = Modifier.testTag("rec_enabled_switch")
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Auto-Record All Calls", fontWeight = FontWeight.SemiBold)
                            if (!viewModel.isPremiumActive) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "PRO",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            "Automatically begin recording once a call connects",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = viewModel.callRecordingAutoStart && viewModel.isPremiumActive,
                        onCheckedChange = { viewModel.setCallRecordingAutoStartSafely(it) },
                        modifier = Modifier.testTag("rec_auto_start_switch")
                    )
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "RECORDING AUDIO QUALITY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Choose sample rate & clarity. Higher quality uses more disk space.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.example.data.RecordingRetentionManager.QUALITY_OPTIONS.forEach { quality ->
                        val isProQuality = quality == com.example.data.RecordingRetentionManager.QUALITY_STUDIO_HD_48K
                        val isSelected = effectiveQuality == quality
                        val chipText = if (isProQuality && !viewModel.isPremiumActive) {
                            "$quality [PRO]"
                        } else {
                            quality
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.selectRecordingQuality(quality) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("rec_quality_${com.example.data.RecordingRetentionManager.qualityTag(quality)}"),
                            label = {
                                Text(
                                    text = chipText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "AUTO-PURGE RETENTION POLICY",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Automatically remove call recordings older than the selected window (default: 30 Days).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.example.data.RecordingRetentionManager.RETENTION_OPTIONS_DAYS.forEach { days ->
                        val isProForever = days <= 0
                        val isSelected = effectiveRetention == days
                        val labelText = buildString {
                            append(com.example.data.RecordingRetentionManager.formatRetentionLabel(days))
                            if (isProForever && !viewModel.isPremiumActive) append(" [PRO]")
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.selectRecordingRetentionDays(days) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("rec_retention_$days"),
                            label = {
                                Text(
                                    text = labelText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Local Recordings Storage", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            text = "${recordings.size} files • $totalKb KB used",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.purgeExpiredRecordings(notifyUser = true) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("purge_expired_recordings_button")
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Purge Now", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}


