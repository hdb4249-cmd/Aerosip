package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel

@Composable
fun DrawerContent(
    viewModel: MainViewModel,
    onCloseDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accountsList by viewModel.accounts.collectAsState()
    val activeLine = accountsList.firstOrNull { it.status == "Registered" }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        // AeroSIP Drawer Header Panel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0F172A)) // High-fidelity deep cyber slate theme
                .padding(20.dp)
        ) {
            Column {
                // Header Promo Banner: "Upgrade to PREMIUM now!"
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF10B981), shape = RoundedCornerShape(4.dp)) // Emerald accent
                        .padding(vertical = 4.dp, horizontal = 8.dp)
                        .clickable {
                            viewModel.currentScreen = "PremiumCenter"
                            onCloseDrawer()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Upgrade to PREMIUM now!",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Universal custom AeroSipLogo
                    AeroSipLogo(
                        modifier = Modifier.size(54.dp),
                        primaryColor = Color(0xFF38BDF8),   // Vibrant Cyber Sky Blue
                        secondaryColor = Color(0xFF818CF8), // Deep Indigo Blue
                        isAnimated = true
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column {
                        Text(
                            text = if (activeLine != null) "${activeLine.username}@${activeLine.domain}" else "No Line Configured",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (activeLine != null) Color(0xFF10B981) else Color.Gray)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (activeLine != null) "Account is ready" else "Offline / No Registered Link",
                                fontSize = 12.sp,
                                color = if (activeLine != null) Color(0xFF10B981) else Color.LightGray
                            )
                        }
                    }
                }
            }
        }

        // Drawer Menu Links List
        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DrawerMenuItem(
                icon = Icons.Default.Settings,
                label = "Settings",
                onClick = {
                    viewModel.currentScreen = "Main"
                    viewModel.activeTab = 4
                    viewModel.settingsCategory = null
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.BugReport,
                label = "SIP Packet Inspector",
                badgeText = "Live",
                onClick = {
                    viewModel.currentScreen = "SipDiagnostics"
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Science,
                label = "VoIP Test Automation Suite",
                badgeText = "Auto",
                onClick = {
                    viewModel.currentScreen = "TestConsole"
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Hub,
                label = "Telephony Repositories Hub",
                badgeText = "4 Modules",
                onClick = {
                    viewModel.currentScreen = "RepoHub"
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.HeadsetMic,
                label = "Call Center ACD & Wallboard",
                badgeText = "Live",
                onClick = {
                    viewModel.currentScreen = "AcdWallboard"
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.CloudSync,
                label = "Ingest PBX Config Repo",
                badgeText = "PJSIP",
                onClick = {
                    viewModel.showPbxImportDialog = true
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.CloudDownload,
                label = "ICTPBX Auto-Provision",
                badgeText = "MCP",
                onClick = {
                    viewModel.showIctPbxDialog = true
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Star,
                label = "Premium evaluation",
                badgeText = if (viewModel.isEvaluationActive) "Active" else "Watch Ad",
                onClick = {
                    if (viewModel.isEvaluationActive) {
                        viewModel.currentScreen = "PremiumCenter"
                    } else {
                        viewModel.showUnlockPromptDialog = true
                    }
                    onCloseDrawer()
                }
            )

            val errorsCount = accountsList.count { it.status == "Registration Failed" }
            DrawerMenuItem(
                icon = Icons.Default.Warning,
                label = "Network Warnings",
                badgeText = if (errorsCount > 0) "$errorsCount alert" else null,
                onClick = {
                    viewModel.currentScreen = "Main"
                    viewModel.activeTab = 4
                    viewModel.settingsCategory = "Accounts"
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Phone,
                label = "Upcoming releases",
                badgeText = "Soon",
                onClick = {
                    viewModel.currentScreen = "PremiumCenter"
                    onCloseDrawer()
                }
            )

            DrawerMenuItem(
                icon = Icons.Default.Info,
                label = "About applet info",
                onClick = {
                    viewModel.currentScreen = "About"
                    onCloseDrawer()
                }
            )
        }

        // Drawer Footer with Google Sign-In Account Info & Sign Out
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(12.dp))

            if (viewModel.googleEmail != null) {
                val email = viewModel.googleEmail!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Google Account",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Google Account",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                            Text(
                                text = email,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            viewModel.billingManager.saveGoogleSignIn(null)
                            viewModel.currentScreen = "GoogleSignIn"
                            onCloseDrawer()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Sign Out",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Guest Account",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Account Mode",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                            Text(
                                text = "Guest User (Basic Level)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.currentScreen = "GoogleSignIn"
                            onCloseDrawer()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("Sign In", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text(
                text = "AeroSIP Companion v1.0.4",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            Text(
                text = "For professional evaluation & QA validation",
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
fun DrawerMenuItem(
    icon: ImageVector,
    label: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .background(
                            if (badgeText == "Active") Color(0xFF4CAF50).copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (badgeText == "Active") Color(0xFF43A047) else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
