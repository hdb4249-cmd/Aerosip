package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SipAccount
import com.example.ui.MainViewModel

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    // Keep state of which sub-category is actively clicked, keyed on ViewModel setting deep links
    var selectedCategory by remember(viewModel.settingsCategory) { mutableStateOf(viewModel.settingsCategory) }

    if (selectedCategory != null) {
        BackHandler {
            selectedCategory = null
            viewModel.settingsCategory = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Render sub-header ONLY when inside a child subcategory
        if (selectedCategory != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { 
                        selectedCategory = null
                        viewModel.settingsCategory = null
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to categories",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Text(
                    text = selectedCategory ?: "",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Display lists based on category state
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
                    // Render Category Rows (direct replica from first screenshot)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp)
                    ) {
                        item {
                            SettingsCategoryItem(Icons.Default.AccountCircle, "Accounts", "Manage primary or secondary professional SIP nodes") {
                                selectedCategory = "Accounts"
                            }
                            SettingsCategoryItem(Icons.Default.Phone, "Audio", "Echo filters, codecs audio gain and latency options") {
                                selectedCategory = "Audio"
                            }
                            SettingsCategoryItem(Icons.Default.PlayArrow, "Video", "Configure resolution, camera facing angles and frame levels") {
                                selectedCategory = "Video"
                            }
                            SettingsCategoryItem(Icons.Default.Refresh, "Connectivity", "Configure TCP/UDP persistence timers & keep-alive options") {
                                selectedCategory = "Connectivity"
                            }
                            SettingsCategoryItem(Icons.Default.Edit, "Customize", "Toggle UI visual themes and primary accent shades") {
                                selectedCategory = "Customize"
                            }
                            SettingsCategoryItem(Icons.Default.Person, "Contacts", "Access profile directories and sync contacts logs") {
                                selectedCategory = "Contacts"
                            }
                            SettingsCategoryItem(Icons.Default.Call, "Calls", "Auto answer rules, call waiting and DTMF delivery codes") {
                                selectedCategory = "Calls"
                            }
                            SettingsCategoryItem(Icons.Default.Settings, "Advanced", "Diagnostical outputs logs & custom SIP user agent headers") {
                                selectedCategory = "Advanced"
                            }
                            SettingsCategoryItem(Icons.Default.Share, "Bluetooth", "Headset audio routing parameters & automatic hooks") {
                                selectedCategory = "Bluetooth"
                            }
                        }
                    }
                }
                "Accounts" -> {
                    AccountSettingsPanel(viewModel)
                }
                "Audio" -> {
                    AudioSettingsPanel(viewModel)
                }
                "Video" -> {
                    VideoSettingsPanel(viewModel)
                }
                "Connectivity" -> {
                    ConnectivityPanel(viewModel)
                }
                "Customize" -> {
                    CustomizePanel(viewModel)
                }
                "Contacts" -> {
                    ContactsPanel(viewModel)
                }
                "Calls" -> {
                    CallsSettingsPanel(viewModel)
                }
                "Advanced" -> {
                    AdvancedPanel(viewModel)
                }
                "Bluetooth" -> {
                    BluetoothPanel(viewModel)
                }
            }
        }
    }
}

// Subcomponent: Settings Category navigation item row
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
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 20.dp),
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
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(16.dp)
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f), modifier = Modifier.padding(start = 74.dp))
        }
    }
}

// SUBPANELS: ACCOUNTS CONFIGURATION (THE CORE OF LESSON RULES)
@Composable
fun AccountSettingsPanel(viewModel: MainViewModel) {
    val accountsList by viewModel.accounts.collectAsState()
    var isCreatingNew by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccount?>(null) }

    // Group accounts
    val primaryAccounts = remember(accountsList) { accountsList.filter { it.isPrimary } }
    val testingAccounts = remember(accountsList) { accountsList.filter { !it.isPrimary } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top License/Ad Status Banner
        item {
            val isUnlockedStatus = viewModel.isEvaluationActive || viewModel.isPremiumActive
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isUnlockedStatus) Color(0xFFE8F5E9) else Color(0xFFFFF3E0)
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
                            text = if (viewModel.isPremiumActive) "PRIMARY & TESTING FULL LOCK OPEN" else "PROFESSIONAL EVALUATION CHANNELS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isUnlockedStatus) Color(0xFF388E3C) else Color(0xFFEF6C00)
                        )
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isUnlockedStatus) Color(0xFF388E3C) else Color(0xFFEF6C00),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (viewModel.isPremiumActive) {
                        Text(
                            text = "Professional premium licenses are activated. All 10 registers can be operated simultaneously with no timers.",
                            fontSize = 13.sp,
                            color = Color.Black
                        )
                    } else if (viewModel.isEvaluationActive) {
                        val minutes = viewModel.evaluationTimeLeftSecs / 60
                        val seconds = viewModel.evaluationTimeLeftSecs % 60
                        val tickerStr = String.format("%02d:%02d", minutes, seconds)
                        
                        Text(
                            text = "Rewarding active. You can register slots 4 to 10 for evaluation. Auto unregistered in $tickerStr.",
                            fontSize = 13.sp,
                            color = Color(0xFF2E7D32),
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Column {
                            Text(
                                text = "Standard mode supports maximum 3 primary devices. Unlock 10 SIP/IAX/XMPP accounts simultaneously for evaluation purposes by watching a rewarded ad.",
                                fontSize = 12.sp,
                                color = Color.DarkGray
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { viewModel.showUnlockPromptDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.PlayArrow, null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("WATCH REWARDED AD (UNLOCK 45 MINS EVAL)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section: Primary accounts
        item {
            Text(
                text = "Primary Accounts (${primaryAccounts.size}/3)",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        items(primaryAccounts) { acc ->
            SipAccountSettingsRow(acc = acc, viewModel = viewModel, onEditClick = { editingAccount = acc })
        }

        // Section: Testing accounts
        item {
            val isUnlocked = viewModel.isEvaluationActive || viewModel.isPremiumActive
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Testing / Evaluation Accounts (${testingAccounts.size}/7)",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isUnlocked) MaterialTheme.colorScheme.onBackground else Color.Gray
                )
                if (!isUnlocked) {
                    Button(
                        onClick = { viewModel.showUnlockPromptDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Watch Video to Unlock (45 mins)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        items(testingAccounts) { acc ->
            val isUnlocked = viewModel.isEvaluationActive || viewModel.isPremiumActive
            SipAccountSettingsRow(
                acc = acc,
                viewModel = viewModel,
                isEvaluationLocked = !isUnlocked,
                onEditClick = { editingAccount = acc }
            )
        }

        // Add account button
        item {
            OutlinedButton(
                onClick = { isCreatingNew = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Add, null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ADD ACCOUNT CONFIG (SIP/IAX/XMPP)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Account Wizards overlay dialogs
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
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isEvaluationLocked) {
                viewModel.showUnlockPromptDialog = true
            },
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        border = if (isEvaluationLocked) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.12f)) else null
    ) {
        Column {
            Row(
                modifier = Modifier.padding(14.dp),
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
                            contentDescription = "Locked Feature",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    // Color status dot
                    val statusColor = when (acc.status) {
                        "Registered" -> Color(0xFF4CAF50)
                        "Registering..." -> Color(0xFFFFB300)
                        "Registration Failed" -> Color(0xFFF44336)
                        else -> Color(0xFF9E9E9E)
                    }

                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isEvaluationLocked) "Locked Evaluation Slot" else acc.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = if (isEvaluationLocked) Color.Gray else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val badgeColor = when (acc.accountType) {
                            "SIP" -> Color(0xFF2196F3)
                            "IAX" -> Color(0xFFFF9800)
                            else -> Color(0xFF4CAF50)
                        }
                        Box(
                            modifier = Modifier
                                .background(badgeColor.copy(alpha = 0.15f), shape = RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = acc.accountType,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = badgeColor
                            )
                        }
                    }
                    Text(
                        text = if (isEvaluationLocked) "Unlock to configure ${acc.accountType} register" else "${acc.username}@${acc.domain}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    if (!isEvaluationLocked) {
                        if (acc.errorMessage.isNotEmpty() && acc.isActiveRegistration) {
                            Text(
                                text = "Error: " + acc.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(
                                text = acc.status,
                                style = MaterialTheme.typography.labelSmall,
                                color = when (acc.status) {
                                    "Registered" -> Color(0xFF4CAF50)
                                    "Registering..." -> Color(0xFFFFB300)
                                    "Registration Failed" -> Color(0xFFF44336)
                                    else -> Color(0xFF9E9E9E)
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
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text("Unlock", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    // Switch registration register toggle
                    Switch(
                        checked = acc.isActiveRegistration,
                        onCheckedChange = { toggleChecked ->
                            viewModel.toggleAccountRegistration(acc.id, toggleChecked)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    // Edit account button
                    IconButton(onClick = onEditClick) {
                        Icon(Icons.Default.Edit, "Edit account", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }

                    // Delete node trash icon
                    IconButton(onClick = { viewModel.deleteAccount(acc.id) }) {
                        Icon(Icons.Default.Delete, "Delete account", tint = Color.Gray.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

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
    var domain by remember { mutableStateOf(accountToEdit?.domain ?: "") }
    var port by remember { mutableStateOf(accountToEdit?.port ?: "5060") }
    var transport by remember { mutableStateOf(accountToEdit?.transport ?: "UDP") }
    var displayName by remember { mutableStateOf(accountToEdit?.displayName ?: "") }

    // When accountType changes, set smart default port and transport
    LaunchedEffect(accountType) {
        if (accountToEdit == null) {
            when (accountType) {
                "SIP (UDP/TCP)" -> {
                    port = "5060"
                    transport = "UDP"
                }
                "SIP (TLS)" -> {
                    port = "5061"
                    transport = "TLS"
                }
                "WSS (WebRTC/SIP-over-WS)" -> {
                    port = "443"
                    transport = "WSS"
                }
                "IAX2" -> {
                    port = "4569"
                    transport = "UDP"
                }
                "XMPP" -> {
                    port = "5222"
                    transport = "TCP"
                }
                else -> {
                    port = "5060"
                    transport = "UDP"
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (accountToEdit == null) "Account wizard" else "Edit Account Details",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Account Type selection
                item {
                    Text(
                        text = "Account type",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("SIP (UDP/TCP)", "SIP (TLS)", "WSS (WebRTC/SIP-over-WS)", "IAX2", "XMPP").forEach { type ->
                            val isSelected = accountType == type
                            val typeColor = when {
                                type.contains("SIP") || type.contains("WSS") -> Color(0xFF2196F3)
                                type == "IAX2" -> Color(0xFFFF9800)
                                else -> Color(0xFF4CAF50)
                            }
                            Surface(
                                onClick = { accountType = type },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) typeColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                ),
                                color = if (isSelected) typeColor.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Text(
                                            text = when {
                                                type.contains("UDP/TCP") -> "SIP (UDP)"
                                                type.contains("TLS") -> "SIP (TLS)"
                                                type.contains("WSS") -> "WSS (WebRTC)"
                                                else -> type
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = if (isSelected) typeColor else MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = when {
                                                type.contains("SIP") || type.contains("WSS") -> "Protocol"
                                                type == "IAX2" -> "Trunk"
                                                else -> "Chat Node"
                                            },
                                            fontSize = 9.sp,
                                            color = if (isSelected) typeColor.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f), modifier = Modifier.padding(vertical = 4.dp))
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Account Identifier Name") },
                            placeholder = { Text("e.g. Office Line 1") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password") },
                                modifier = Modifier.weight(1f),
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                        }

                        OutlinedTextField(
                            value = domain,
                            onValueChange = { domain = it },
                            label = { Text("Domain / Server IP") },
                            placeholder = { Text("e.g. sip.myserver.com") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = port,
                                onValueChange = { port = it },
                                label = { Text("Port") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                            OutlinedTextField(
                                value = transport,
                                onValueChange = { transport = it },
                                label = { Text("Transport") },
                                placeholder = { Text("UDP, TCP, TLS") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                        }

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = { Text("Display Name (Caller ID)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && username.isNotBlank() && domain.isNotBlank()) {
                        val nextIsPrimary = accountToEdit?.isPrimary ?: (primaryAccountsCount < 3)
                        onSave(
                            accountToEdit?.id,
                            name,
                            username,
                            password,
                            domain,
                            port,
                            transport,
                            displayName,
                            nextIsPrimary,
                            accountType
                        )
                    }
                },
                enabled = name.isNotBlank() && username.isNotBlank() && domain.isNotBlank(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("NEXT ->", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", fontWeight = FontWeight.SemiBold)
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

// REST OF THE SETTINGS PANELS (AUDIO, VIDEO, CONNECTIVITY, CUSTOMIZE, CONTACTS, CALLS, ADVANCED, BLUETOOTH)

@Composable
fun AudioSettingsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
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
                    Text("Echo Cancellation Hook (AEC)")
                    Switch(checked = viewModel.echoCancellation, onCheckedChange = { viewModel.echoCancellation = it })
                }
                
                Spacer(modifier = Modifier.height(14.dp))
                
                Text("Microphone Software Audio Gain Boost")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = viewModel.audioGain,
                        onValueChange = { viewModel.audioGain = it },
                        valueRange = 1.0f..5.0f,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = String.format("%.1fx", viewModel.audioGain), fontWeight = FontWeight.Bold)
                }
            }
        }

        Text("Registered SIP Codec priorities", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)

        Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp) {
            Column {
                viewModel.selectedCodecs.forEachIndexed { idx, codec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val current = viewModel.selectedCodecs.toMutableList()
                                current[idx] = codec.first to !codec.second
                                viewModel.selectedCodecs = current
                            }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(codec.first, fontWeight = FontWeight.SemiBold)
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

@Composable
fun VideoSettingsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Video Channel Configurations", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Support Outbound Video calls")
                    Switch(checked = viewModel.videoEnabled, onCheckedChange = { viewModel.videoEnabled = it })
                }

                HorizontalDivider()

                Column {
                    Text("Outbound Capture Resolution", style = MaterialTheme.typography.labelSmall)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1080p", "720p (HD)", "480p", "CIF").forEach { resVal ->
                            val isSelected = viewModel.resolution.contains(resVal)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { viewModel.resolution = resVal }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(resVal, fontSize = 11.sp, color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                HorizontalDivider()

                Column {
                    Text("Target Framerate", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60).forEach { fr ->
                            val isSelected = viewModel.framerate == fr
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { viewModel.framerate = fr }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("$fr FPS", fontSize = 11.sp, color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectivityPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Connectivity & SIP Keep-Alives", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("UDP Keep-Alives (SIP ping)")
                    Switch(checked = viewModel.keepAliveUDP, onCheckedChange = { viewModel.keepAliveUDP = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("TCP Keep-Alives (Persistent session)")
                    Switch(checked = viewModel.keepAliveTCP, onCheckedChange = { viewModel.keepAliveTCP = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Support STUN Server helper")
                    Switch(checked = viewModel.stunEnabled, onCheckedChange = { viewModel.stunEnabled = it })
                }
            }
        }
    }
}

@Composable
fun CustomizePanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Display Style & Themes",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // CARD 1: Theme Mode Selection
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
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
                    "Light" to "Slate Light Mode (Calming)",
                    "Dark" to "Neon Dark Mode (Futuristic Cyber Glow)"
                )
                
                modes.forEach { (modeKey, modeDisplay) ->
                    val isSel = viewModel.darkThemePreference == modeKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.darkThemePreference = modeKey }
                            .padding(vertical = 10.dp),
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

        // CARD 2: Accent Selection
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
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
                    "Teal Breeze" to "Teal Breeze (Calming Ocean Shades)",
                    "Indigo Night" to "Indigo Night (Midnight Violet & Rose)"
                )
                
                accents.forEach { (accentKey, accentDisplay) ->
                    val isSel = viewModel.selectedThemeAccent == accentKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectedThemeAccent = accentKey }
                            .padding(vertical = 10.dp),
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
    var syncOn by remember { mutableStateOf(true) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Contacts Sync Profile", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto sync local phone numbers")
                    Switch(checked = syncOn, onCheckedChange = { syncOn = it })
                }
            }
        }
    }
}

@Composable
fun CallsSettingsPanel(viewModel: MainViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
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
                    Text("Auto Answer Incoming Invites")
                    Switch(checked = viewModel.autoAnswer, onCheckedChange = { viewModel.autoAnswer = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Call Waiting Notification")
                    Switch(checked = viewModel.callWaiting, onCheckedChange = { viewModel.callWaiting = it })
                }

                HorizontalDivider()

                Column {
                    Text("DTMF Delivery Carrier Standard", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("RFC2833", "SIP INFO", "Inband").forEach { dtStr ->
                            val isSel = viewModel.dtmfType == dtStr
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { viewModel.dtmfType = dtStr }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(dtStr, fontSize = 11.sp, color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Forward Calls Outbound")
                    Switch(checked = viewModel.callForwardingEnabled, onCheckedChange = { viewModel.callForwardingEnabled = it })
                }

                if (viewModel.callForwardingEnabled) {
                    OutlinedTextField(
                        value = viewModel.callForwardingNumber,
                        onValueChange = { viewModel.callForwardingNumber = it },
                        label = { Text("Forwarding URI Target Number") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }
        }
    }
}

@Composable
fun AdvancedPanel(viewModel: MainViewModel) {
    var agentInput by remember { mutableStateOf("AeroSIP-Android-v1.0.4") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Advanced SIP Packet Header", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = agentInput,
                    onValueChange = { agentInput = it },
                    label = { Text("Custom User Agent String") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "A professional user agent string ensures proper identification with proprietary Asterisk/FreePBX softswitches.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BluetoothPanel(viewModel: MainViewModel) {
    var btOn by remember { mutableStateOf(true) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Bluetooth Companion Settings", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Route Outgoing Audio to BT")
                    Switch(checked = btOn, onCheckedChange = { btOn = it })
                }
            }
        }
    }
}
