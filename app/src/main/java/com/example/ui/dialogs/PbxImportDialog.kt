package com.example.ui.dialogs

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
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

    var selectedTab by remember { mutableStateOf(0) } // 0: Asterisk PJSIP, 1: FreeSWITCH XML, 2: Custom Text
    var serverHost by remember { mutableStateOf("pbx.enterprise.local") }
    var configText by remember { mutableStateOf(PbxConfigParser.getSampleAsteriskPjsipConfig()) }
    var parseResult by remember { mutableStateOf<PbxConfigParser.ParsedPbxResult?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Ingest PBX Config Repo", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Import Asterisk pjsip.conf or FreeSWITCH directory XML files directly into AeroSIP accounts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Tab Selector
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
                        text = { Text("Asterisk PJSIP", fontSize = 12.sp) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            configText = PbxConfigParser.getSampleFreeSwitchXml()
                            parseResult = null
                        },
                        text = { Text("FreeSWITCH XML", fontSize = 12.sp) }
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
                        .height(140.dp),
                    shape = RoundedCornerShape(10.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                )

                // Parse & Preview Action Button
                Button(
                    onClick = {
                        parseResult = if (selectedTab == 0) {
                            PbxConfigParser.parseAsteriskPjsipConf(configText, serverHost)
                        } else {
                            PbxConfigParser.parseFreeSwitchDirectoryXml(configText, serverHost)
                        }
                        Toast.makeText(context, "Parsed ${parseResult?.accounts?.size ?: 0} extensions", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.FindInPage, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Parse & Validate Endpoints")
                }

                // Parsed Preview List
                parseResult?.let { result ->
                    Text(
                        text = "Discovered Endpoints (${result.accounts.size}) - ${result.pbxType}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(result.accounts) { acc ->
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
                                    Column {
                                        Text(text = acc.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                        Text(text = "Ext: ${acc.username} • ${acc.transport}:${acc.port}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xFF10B981).copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = "Valid",
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = Color(0xFF047857),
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
                    val result = parseResult ?: if (selectedTab == 0) {
                        PbxConfigParser.parseAsteriskPjsipConf(configText, serverHost)
                    } else {
                        PbxConfigParser.parseFreeSwitchDirectoryXml(configText, serverHost)
                    }

                    if (result.accounts.isNotEmpty()) {
                        coroutineScope.launch {
                            for (acc in result.accounts) {
                                viewModel.addSipAccount(acc)
                            }
                            Toast.makeText(context, "Successfully imported ${result.accounts.size} PBX accounts!", Toast.LENGTH_LONG).show()
                            onDismiss()
                        }
                    } else {
                        Toast.makeText(context, "No valid accounts parsed", Toast.LENGTH_SHORT).show()
                    }
                },
                enabled = parseResult != null && parseResult!!.accounts.isNotEmpty() || configText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
            ) {
                Text("Import to Accounts")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
