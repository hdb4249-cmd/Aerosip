package com.example.ui.dialogs

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.amberAccentColor
import com.example.ui.theme.emeraldAccentColor
import com.example.voip.pbx.PbxConfigParser
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PbxImportDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(0) } // 0: Asterisk PJSIP, 1: FreeSWITCH XML, 2: Multi-Tenant XML
    var serverHost by remember { mutableStateOf("pbx.enterprise.local") }
    var configText by remember { mutableStateOf(PbxConfigParser.getSampleAsteriskPjsipConfig()) }
    var parseResult by remember { mutableStateOf<PbxConfigParser.ParsedPbxResult?>(null) }

    fun parseCurrentConfig(): PbxConfigParser.ParsedPbxResult {
        return when (selectedTab) {
            0 -> PbxConfigParser.parseAsteriskPjsipConf(configText, serverHost)
            1 -> PbxConfigParser.parseFreeSwitchDirectoryXml(configText, serverHost)
            else -> PbxConfigParser.parseFusionPbxXml(configText, serverHost)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Ingest PBX Config Repo", fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Import INI-style PJSIP, FreeSWITCH Directory XML, or Multi-Tenant Domain XML directly into AeroSIP lines.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selectedTab == 0) {
                    Text(
                        text = "Tip: Quote passwords containing ';' in PJSIP INI files (e.g. password = \"my;pass\").",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
                if (!viewModel.isPremiumActive) {
                    Text(
                        text = "Free Tier: ${viewModel.remainingFreePbxImports()}/${com.example.billing.FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT} PBX imports remaining (Pro: Unlimited)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Tab Selector (All 3 PBX Formats)
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            configText = PbxConfigParser.getSampleAsteriskPjsipConfig()
                            parseResult = null
                        },
                        text = { Text("PJSIP INI", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            configText = PbxConfigParser.getSampleFreeSwitchXml()
                            parseResult = null
                        },
                        text = { Text("Sofia XML", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = {
                            selectedTab = 2
                            configText = PbxConfigParser.getSampleFusionPbxXml()
                            parseResult = null
                        },
                        text = { Text("Tenant XML", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }

                OutlinedTextField(
                    value = serverHost,
                    onValueChange = { serverHost = it },
                    label = { Text("PBX Host / FQDN") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = configText,
                    onValueChange = {
                        configText = it
                        parseResult = null
                    },
                    label = { Text("Configuration Payload") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    shape = RoundedCornerShape(10.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                )

                // Parse & Preview Action Button
                Button(
                    onClick = {
                        parseResult = parseCurrentConfig()
                        Toast.makeText(context, "Parsed ${parseResult?.accounts?.size ?: 0} extensions", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.FindInPage, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Parse & Validate",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Parsed Preview List
                parseResult?.let { result ->
                    Text(
                        text = "Discovered Endpoints (${result.accounts.size}) - ${result.pbxType}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        result.accounts.forEach { acc ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = acc.name,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Ext: ${acc.username} • ${acc.transport}:${acc.port}",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val hasPassword = acc.password.isNotBlank()
                                    val badgeColor = if (hasPassword) emeraldAccentColor() else amberAccentColor()
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = badgeColor.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = if (hasPassword) "Valid" else "Password Req.",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = badgeColor,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = parseResult ?: parseCurrentConfig()

                    if (result.accounts.isNotEmpty()) {
                        if (!viewModel.consumePbxImportQuota()) {
                            onDismiss()
                            return@Button
                        }
                        viewModel.addSipAccounts(result.accounts)
                        Toast.makeText(context, "Successfully imported ${result.accounts.size} PBX accounts!", Toast.LENGTH_LONG).show()
                        onDismiss()
                    } else {
                        Toast.makeText(context, "No valid accounts parsed", Toast.LENGTH_SHORT).show()
                    }
                },
                enabled = parseResult != null && parseResult!!.accounts.isNotEmpty() || configText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF047857)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text(
                    text = "Import Lines",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel", maxLines = 1)
            }
        }
    )
}
