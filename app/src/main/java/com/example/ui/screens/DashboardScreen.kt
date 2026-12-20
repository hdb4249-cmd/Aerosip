package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SipAccount
import com.example.ui.MainViewModel
import com.example.ui.theme.AeroMonoFontFamily
import com.example.ui.theme.amberAccentColor
import com.example.ui.theme.emeraldAccentColor
import com.example.ui.theme.violetAccentColor
import java.util.Locale

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val accountsList by viewModel.accounts.collectAsStateWithLifecycle()
    val activeCallLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val safePlaceCall = com.example.ui.components.rememberSafeCallLauncher(viewModel)
    
    val activeRegistrations = remember(accountsList) { accountsList.filter { it.status == "Registered" } }
    val primaryAccounts = remember(accountsList) { accountsList.filter { it.isPrimary } }
    val evaluationAccounts = remember(accountsList) { accountsList.filter { !it.isPrimary } }

    var showAddAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<SipAccount?>(null) }
    var newAccountIsPrimary by remember { mutableStateOf(true) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Glassy System Connectivity Summary Widget
            SystemStatusWidget(viewModel, activeRegistrations.firstOrNull())

            // Quick Working Telephony & Alert Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 68.dp)
                        .testTag("dashboard_cloud_provision_card")
                        .clickable { viewModel.showIctPbxDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudDownload,
                                contentDescription = "Cloud Provision",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Cloud Provision",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Auto-discover PBX",
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 68.dp)
                        .testTag("dashboard_sip_packets_card")
                        .clickable { viewModel.openSipDiagnosticsWithQuota() },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.BugReport,
                                contentDescription = "SIP Packets",
                                tint = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "SIP Packets",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = if (viewModel.isPremiumActive) "Unlimited trace" else "${viewModel.remainingFreeInspectorToday()}/${com.example.billing.FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT} free today",
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // Row 2: SIP Config Import & Ringtone/Alerts shortcut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 68.dp)
                        .testTag("dashboard_import_config_card")
                        .clickable { viewModel.showPbxImportDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF6366F1)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudSync,
                                contentDescription = "Import Config",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Import Config",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "INI / XML import",
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 68.dp)
                        .testTag("dashboard_ringtone_alerts_card")
                        .clickable {
                            viewModel.settingsCategory = "Ringtones"
                            viewModel.navigateToTab(4)
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF047857)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = "Ringtones & Alerts",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Ringtones",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = viewModel.callNotificationMode,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Quick Multi-Device Controls Bar
            if (accountsList.isNotEmpty()) {
                val activeOutbound = viewModel.getPreferredOutboundAccount()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "OUTBOUND DEVICE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = activeOutbound?.name ?: "None Online",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = { viewModel.registerAllEligibleAccounts() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("dashboard_register_all_button")
                        ) {
                            Text("Online All", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { viewModel.unregisterAllAccounts() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("dashboard_unregister_all_button")
                        ) {
                            Text("Offline All", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

        // Section 2: Quick Register Controller & Primary slots
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Primary Registers (Slots 1-3)",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${primaryAccounts.size}/3 Registered Devices",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (primaryAccounts.isNotEmpty() && primaryAccounts.size < 3) {
                FilledTonalButton(
                    onClick = {
                        newAccountIsPrimary = true
                        showAddAccountDialog = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("add_primary_account_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Add Line",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        SipSlotsListView(
            viewModel = viewModel,
            accounts = primaryAccounts,
            isPrimary = true,
            onEditAccountClick = { editingAccount = it },
            onRegisterNewClick = {
                newAccountIsPrimary = true
                showAddAccountDialog = true
            }
        )

        // Section 3: Extended Multi-Line Slots (4-10)
        val isExtendedUnlocked = viewModel.isEvaluationActive || viewModel.isPremiumActive
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Extended Lines (Slots 4-10)",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${evaluationAccounts.size}/7 Enterprise Extensions",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (viewModel.isEvaluationActive) {
                    val minutes = viewModel.evaluationTimeLeftSecs / 60
                    val seconds = viewModel.evaluationTimeLeftSecs % 60
                    val timerString = String.format(Locale.US, "%02d:%02d", minutes, seconds)
                    
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = timerString,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else if (!viewModel.isPremiumActive) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("unlock_extended_pass_chip")
                            .clickable { viewModel.showUnlockPromptDialog = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = "Unlock 45m Pass",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "45m Pass",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }

                if (isExtendedUnlocked && evaluationAccounts.isNotEmpty() && evaluationAccounts.size < 7) {
                    FilledTonalButton(
                        onClick = {
                            newAccountIsPrimary = false
                            showAddAccountDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("add_extended_account_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add Line",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        SipSlotsListView(
            viewModel = viewModel,
            accounts = evaluationAccounts,
            isPrimary = false,
            onEditAccountClick = { editingAccount = it },
            onRegisterNewClick = {
                if (!viewModel.isEvaluationActive && !viewModel.isPremiumActive) {
                    viewModel.showUnlockPromptDialog = true
                } else {
                    newAccountIsPrimary = false
                    showAddAccountDialog = true
                }
            }
        )

        // Section 4: Live VoIP Diagnostic Utilities
        LiveDiagnosticsWidget(viewModel)

        // Section 5: Recent Call Log overview
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent Connection History",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            TextButton(
                onClick = {
                    viewModel.activeTab = 2 // Move directly to Call Logs tab
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("dashboard_view_all_history")
            ) {
                Text(
                    text = "View All",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (activeCallLogs.isEmpty()) {
            GlassyCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Phone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No recent VoIP call activities detected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                activeCallLogs.take(3).forEach { log ->
                    GlassyCard(
                        onClick = {
                            viewModel.dialInput = log.phoneNumber
                            viewModel.showDialerSheet = true
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (log.callType == "Missed") MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when(log.callType) {
                                            "Incoming" -> Icons.AutoMirrored.Filled.ArrowBack
                                            "Outgoing" -> Icons.AutoMirrored.Filled.ArrowForward
                                            else -> Icons.Default.Warning
                                        },
                                        contentDescription = null,
                                        tint = if (log.callType == "Missed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.contactName?.takeIf { it.isNotBlank() } ?: log.phoneNumber,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (log.durationSeconds > 0) "${log.durationSeconds}s duration" else "No answer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { safePlaceCall(log.phoneNumber) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Phone,
                                    contentDescription = "Redial",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(76.dp))
    } // closes main Column
} // closes Box

    if (showAddAccountDialog) {
        AccountWizardDialog(
            accountToEdit = null,
            onDismiss = { showAddAccountDialog = false },
            onSave = { id, name, user, pass, dom, prt, trans, disp, isPri, accType ->
                viewModel.saveAccount(id, name, user, pass, dom, prt, trans, disp, newAccountIsPrimary, accType)
                showAddAccountDialog = false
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
fun SystemStatusWidget(viewModel: MainViewModel, activeAccount: SipAccount?) {
    val activeLineCount = viewModel.accounts.collectAsStateWithLifecycle().value.count { it.status == "Registered" }

    val stateLabel = when {
        activeLineCount > 0 -> "AEROSIP SECURE: ACTIVE"
        else -> "COMPANION SYSTEM: STANDBY"
    }

    val emerald = emeraldAccentColor()
    val glowColor = if (activeLineCount > 0) {
        emerald
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    }

    GlassyCard(
        borderAlpha = if (activeLineCount > 0) 0.3f else 0.16f,
        onClick = if (activeLineCount == 0) {
            {
                viewModel.activeTab = 4
                viewModel.settingsCategory = "Accounts"
            }
        } else null
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(glowColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stateLabel,
                        fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.labelSmall,
                        color = glowColor
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (activeAccount != null) {
                        "${activeAccount.username}@${activeAccount.domain}"
                    } else {
                        "No active SIP line yet"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    fontFamily = AeroMonoFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = if (activeAccount != null) {
                        "Active on Port ${activeAccount.port} (${activeAccount.transport}) • Background Keep-Alive Active"
                    } else {
                        "Tap to configure or toggle a SIP line below to go live"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(glowColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (activeLineCount > 0) Icons.Default.VerifiedUser else Icons.Default.PowerSettingsNew,
                    contentDescription = if (activeLineCount > 0) "SIP Line Active" else "SIP Standby",
                    tint = glowColor,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
fun SipSlotsListView(
    viewModel: MainViewModel,
    accounts: List<SipAccount>,
    isPrimary: Boolean,
    onEditAccountClick: (SipAccount) -> Unit,
    onRegisterNewClick: () -> Unit
) {
    if (accounts.isEmpty()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag(if (isPrimary) "add_primary_account_button" else "add_extended_account_button")
                .clickable { onRegisterNewClick() },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
            ),
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isPrimary) "Add Primary SIP Line" else "Add Extended Line",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isPrimary)
                            "Tap to add and bind primary extension"
                        else "Tap to configure extension line",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    } else {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            accounts.forEach { account ->
                SipDeviceListItemCard(
                    viewModel = viewModel,
                    account = account,
                    onEditClick = { onEditAccountClick(account) }
                )
            }
        }
    }
}

@Composable
fun SipDeviceListItemCard(
    viewModel: MainViewModel,
    account: SipAccount,
    onEditClick: () -> Unit
) {
    val isEvaluationRestricted = !account.isPrimary && !viewModel.isEvaluationActive && !viewModel.isPremiumActive

    val emerald = emeraldAccentColor()
    val amber = amberAccentColor()
    val statusColor = when (account.status) {
        "Registered" -> emerald
        "Registering..." -> amber
        "Registration Failed" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
    }

    val typeBadgeColor = when {
        account.accountType.contains("TLS", ignoreCase = true) -> violetAccentColor()
        account.accountType.contains("WSS", ignoreCase = true) || account.accountType.contains("WebRTC", ignoreCase = true) -> Color(0xFF06B6D4)
        account.accountType.contains("IAX", ignoreCase = true) -> Color(0xFFF97316)
        account.accountType.contains("XMPP", ignoreCase = true) -> emeraldAccentColor()
        else -> MaterialTheme.colorScheme.primary
    }

    val shortProtocolTag = when {
        account.accountType.contains("TLS", ignoreCase = true) -> "TLS"
        account.accountType.contains("WSS", ignoreCase = true) || account.accountType.contains("WebRTC", ignoreCase = true) -> "WSS"
        account.accountType.contains("IAX", ignoreCase = true) -> "IAX2"
        account.accountType.contains("XMPP", ignoreCase = true) -> "XMPP"
        else -> "SIP"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(14.dp)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isEvaluationRestricted) Icons.Default.Lock else Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        tint = if (isEvaluationRestricted) MaterialTheme.colorScheme.error else statusColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isEvaluationRestricted) "LOCKED SLOT ${account.id}" else account.name,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = if (isEvaluationRestricted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Surface(
                            color = typeBadgeColor.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = shortProtocolTag,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = typeBadgeColor,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isEvaluationRestricted) "Extended slot" else "${account.username}@${account.domain}",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = AeroMonoFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isEvaluationRestricted) MaterialTheme.colorScheme.onSurfaceVariant else statusColor)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (isEvaluationRestricted) "Locked" else when (account.status) {
                                "Registered" -> "Online"
                                "Registering..." -> "Connecting"
                                "Registration Failed" -> "Failed"
                                else -> "Ready"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isEvaluationRestricted) MaterialTheme.colorScheme.onSurfaceVariant else statusColor,
                            maxLines = 1
                        )
                    }

                    if (!isEvaluationRestricted && account.status == "Registration Failed" && account.errorMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = account.errorMessage,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            if (isEvaluationRestricted) {
                Button(
                    onClick = { viewModel.showUnlockPromptDialog = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LockOpen, null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Unlock", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isDefaultOutbound = viewModel.defaultOutboundAccountId == account.id
                    var showMenu by remember(account.id) { mutableStateOf(false) }
                    var showDeleteConfirm by remember(account.id) { mutableStateOf(false) }

                    Switch(
                        checked = account.isActiveRegistration,
                        onCheckedChange = { checked ->
                            viewModel.toggleAccountRegistration(account.id, checked)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.scale(0.8f)
                    )

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dashboard_line_menu_${account.id}")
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
                                    Text(if (isDefaultOutbound) "Default Outbound (Active)" else "Set as Default Outbound")
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isDefaultOutbound) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isDefaultOutbound) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    viewModel.setDefaultOutboundAccount(account.id)
                                },
                                modifier = Modifier.testTag("dashboard_set_default_line_${account.id}")
                            )
                            DropdownMenuItem(
                                text = { Text("Edit Device") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onEditClick()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete Device", color = MaterialTheme.colorScheme.error) },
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
                                Text("Delete '${account.name}' (${account.username}@${account.domain})? Any active registration for this line will be disconnected.")
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showDeleteConfirm = false
                                        viewModel.deleteAccount(account.id)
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
}

@Composable
fun LiveDiagnosticsWidget(viewModel: MainViewModel) {
    val netProbe = viewModel.lastNetworkProbe
    val stunProbe = viewModel.lastStunProbe
    val checkInProgress = viewModel.isProbingNetwork
    val stunInProgress = viewModel.isProbingStun

    GlassyCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LIVE VoIP NETWORK UTILITIES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (!viewModel.isPremiumActive) {
                Text(
                    text = "${viewModel.remainingFreeProbesToday()}/${com.example.billing.FeatureTierCatalog.FREE_DAILY_PROBES_LIMIT} daily probes left",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live Server Connectivity & Latency Probe
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Latency Test",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = when {
                            checkInProgress -> "Probing..."
                            netProbe == null -> "Not tested"
                            netProbe.reachable -> "${netProbe.latencyMs} ms"
                            else -> "Unreachable"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = when {
                            netProbe?.reachable == true -> emeraldAccentColor()
                            netProbe?.reachable == false -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = netProbe?.detailMessage ?: "SIP server RTT check",
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.runLiveLatencyProbe() },
                        enabled = !checkInProgress,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("measure_latency_button")
                    ) {
                        Text(
                            text = if (checkInProgress) "Probing..." else "Measure",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Live STUN NAT Traversal Probe
            Card(
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Settings, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "STUN Lookup",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = when {
                            stunInProgress -> "Resolving..."
                            stunProbe == null -> "Pending Query"
                            stunProbe.success -> "NAT: OK (${stunProbe.rttMs}ms)"
                            else -> "STUN Failed"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = when {
                            stunProbe?.success == true -> emeraldAccentColor()
                            stunProbe?.success == false -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = if (stunProbe?.success == true && stunProbe.mappedPublicAddress != null) {
                            stunProbe.mappedPublicAddress
                        } else {
                            stunProbe?.detailMessage ?: viewModel.stunServer
                        },
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.runLiveStunProbe() },
                        enabled = !stunInProgress,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("query_nat_button")
                    ) {
                        Text(
                            text = if (stunInProgress) "Querying..." else "Query NAT",
                            fontSize = 12.sp,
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

@Composable
fun GlassyCard(
    modifier: Modifier = Modifier,
    borderAlpha: Float = 0.12f,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
    val borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = borderAlpha)
    
    if (onClick != null) {
        Card(
            modifier = modifier,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, borderColor),
            onClick = onClick
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    } else {
        Card(
            modifier = modifier,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}
