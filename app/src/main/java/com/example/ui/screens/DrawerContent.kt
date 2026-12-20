package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.emeraldAccentColor

@Composable
fun DrawerContent(
    viewModel: MainViewModel,
    onCloseDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accountsList by viewModel.accounts.collectAsStateWithLifecycle()
    val activeLine = accountsList.firstOrNull { it.status == "Registered" }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Drawer Header Panel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0F172A))
                .padding(20.dp)
        ) {
            Column {
                if (viewModel.isPremiumActive) {
                    Surface(
                        color = Color(0xFF10B981).copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                viewModel.navigateToScreen("PremiumCenter")
                                onCloseDrawer()
                            }
                            .testTag("drawer_pro_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = "AeroSIP Pro Active",
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "AeroSIP PRO • Ad-Free (${viewModel.subscriptionEntitlement.remainingDays}d)",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF6EE7B7),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF047857))
                            .clickable {
                                viewModel.navigateToScreen("PremiumCenter")
                                onCloseDrawer()
                            }
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Upgrade to AeroSIP Pro",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    AeroSipLogo(
                        modifier = Modifier.size(52.dp),
                        primaryColor = Color(0xFF38BDF8),
                        secondaryColor = Color(0xFF818CF8),
                        isAnimated = false
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column {
                        Text(
                            text = if (activeLine != null) "${activeLine.username}@${activeLine.domain}" else "No Active SIP Line",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (activeLine != null) Color(0xFF10B981) else Color(0xFF94A3B8))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (activeLine != null) "Line Ready" else "Standby",
                                fontSize = 12.sp,
                                color = if (activeLine != null) Color(0xFF10B981) else Color(0xFFCBD5E1)
                            )
                        }
                    }
                }
            }
        }

        // Scrollable Drawer Menu Links (de-duplicated & aligned with production tabs)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            DrawerMenuItem(
                icon = Icons.Default.Settings,
                label = "Settings",
                tag = "drawer_settings",
                onClick = {
                    viewModel.navigateToTab(4)
                    viewModel.settingsCategory = null
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.NotificationsActive,
                label = "Ringtones & Alerts",
                badgeText = viewModel.callNotificationMode,
                tag = "drawer_ringtones",
                onClick = {
                    viewModel.settingsCategory = "Ringtones"
                    viewModel.navigateToTab(4)
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.BugReport,
                label = "SIP Packet Inspector",
                badgeText = if (viewModel.isPremiumActive) "Pro" else "${viewModel.remainingFreeInspectorToday()}/${com.example.billing.FeatureTierCatalog.FREE_DAILY_INSPECTOR_LIMIT}",
                tag = "drawer_sip_inspector",
                onClick = {
                    viewModel.openSipDiagnosticsWithQuota()
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Verified,
                label = "Connection Self-Check",
                badgeText = "Suite",
                tag = "drawer_self_check",
                onClick = {
                    viewModel.navigateToScreen("TestConsole")
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.CloudSync,
                label = "Import SIP Config",
                badgeText = "Config",
                tag = "drawer_import_config",
                onClick = {
                    viewModel.showPbxImportDialog = true
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.CloudDownload,
                label = "Auto-Provision PBX",
                badgeText = "Cloud",
                tag = "drawer_auto_provision",
                onClick = {
                    viewModel.showIctPbxDialog = true
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Info,
                label = "About & Privacy",
                tag = "drawer_about",
                onClick = {
                    viewModel.navigateToScreen("About")
                    onCloseDrawer()
                }
            )
        }

        // Drawer Footer with Account Mode
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(10.dp))

            if (viewModel.googleEmail != null) {
                val email = viewModel.googleEmail!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Signed-in account",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            val accountTag = if (viewModel.isNewGoogleAccount) "New Account" else "Returning Account"
                            val validitySummary = if (viewModel.isPremiumActive) {
                                "${viewModel.subscriptionEntitlement.remainingDays}d Pro left"
                            } else {
                                accountTag
                            }
                            Text(
                                text = validitySummary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (viewModel.isPremiumActive) emeraldAccentColor() else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = email,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            viewModel.billingManager.signOut()
                            viewModel.navigateToScreen("GoogleSignIn")
                            onCloseDrawer()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("drawer_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Sign Out",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Account mode",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Profile Mode",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                            Text(
                                text = if (viewModel.isGuestMode) "Free Guest Mode" else "Signed Out",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.navigateToScreen("GoogleSignIn")
                            onCloseDrawer()
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("drawer_sign_in_button")
                    ) {
                        Text("Sign In", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Text(
                text = "AeroSIP Softphone v${com.example.BuildConfig.VERSION_NAME}",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            )
        }
    }
}

@Composable
fun DrawerMenuItem(
    icon: ImageVector,
    label: String,
    badgeText: String? = null,
    tag: String = "",
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .let { if (tag.isNotEmpty()) it.testTag(tag) else it },
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (badgeText != null) {
                val badgeGreen = emeraldAccentColor()
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(
                            if (badgeText == "Active" || badgeText == "Pro") badgeGreen.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        color = if (badgeText == "Active" || badgeText == "Pro") badgeGreen else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
