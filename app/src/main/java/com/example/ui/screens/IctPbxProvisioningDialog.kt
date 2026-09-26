package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.voip.ictpbx.IctPbxClient
import com.example.voip.ictpbx.IctPbxExtension
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IctPbxProvisioningDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ictClient = remember { IctPbxClient() }

    var pbxUrl by remember { mutableStateOf("https://pbx.ictinnovations.com") }
    var apiToken by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var discoveredExtensions by remember { mutableStateOf<List<IctPbxExtension>>(emptyList()) }
    var hasSearched by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text("ICTPBX Auto-Provisioning", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Auto-discover extensions from ICTCore PBX",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 450.dp)
            ) {
                OutlinedTextField(
                    value = pbxUrl,
                    onValueChange = { pbxUrl = it },
                    label = { Text("PBX Host or API URL") },
                    placeholder = { Text("e.g. https://pbx.company.com:5060") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = apiToken,
                    onValueChange = { apiToken = it },
                    label = { Text("API Token / MCP Secret (Optional)") },
                    placeholder = { Text("Bearer token or leave blank for local") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        isLoading = true
                        scope.launch {
                            val result = ictClient.discoverExtensions(pbxUrl, apiToken)
                            isLoading = false
                            hasSearched = true
                            result.onSuccess { exts ->
                                discoveredExtensions = exts
                                Toast.makeText(context, "Discovered ${exts.size} PBX extensions", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "Discovery Error: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading && pbxUrl.isNotBlank(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Querying PBX Core...")
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Discover Extensions")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (hasSearched && discoveredExtensions.isEmpty() && !isLoading) {
                    Text(
                        "No extensions returned. Verify server URL or API credentials.",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                if (discoveredExtensions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Found ${discoveredExtensions.size} Extensions",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(
                            onClick = {
                                scope.launch {
                                    discoveredExtensions.forEachIndexed { index, ext ->
                                        val account = ictClient.toSipAccount(ext, isPrimary = index < 3)
                                        viewModel.saveAccount(
                                            id = null,
                                            name = account.name,
                                            user = account.username,
                                            pass = account.password,
                                            dom = account.domain,
                                            prt = account.port,
                                            trans = account.transport,
                                            disp = account.displayName,
                                            isPri = account.isPrimary,
                                            accType = account.accountType
                                        )
                                    }
                                    Toast.makeText(context, "Imported all extensions into Softphone", Toast.LENGTH_SHORT).show()
                                    onDismiss()
                                }
                            }
                        ) {
                            Text("Import All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(discoveredExtensions) { ext ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Ext ${ext.extension} • ${ext.callerId}",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            "${ext.transport} • ${ext.domain}:${ext.port}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            val account = ictClient.toSipAccount(ext, isPrimary = true)
                                            viewModel.saveAccount(
                                                id = null,
                                                name = account.name,
                                                user = account.username,
                                                pass = account.password,
                                                dom = account.domain,
                                                prt = account.port,
                                                trans = account.transport,
                                                disp = account.displayName,
                                                isPri = true,
                                                accType = account.accountType
                                            )
                                            Toast.makeText(context, "Ext ${ext.extension} provisioned!", Toast.LENGTH_SHORT).show()
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text("Provision", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
