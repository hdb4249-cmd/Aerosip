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
import androidx.compose.ui.text.style.TextOverflow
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

    var pbxUrl by remember { mutableStateOf("") }
    var apiToken by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var discoveredExtensions by remember { mutableStateOf<List<IctPbxExtension>>(emptyList()) }
    var hasSearched by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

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
                    Text("Cloud PBX Auto-Provisioning", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Discover and import extensions from your PBX API",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                if (!viewModel.isPremiumActive) {
                    Text(
                        text = "Free Tier: ${viewModel.remainingFreePbxImports()}/${com.example.billing.FeatureTierCatalog.FREE_LIFETIME_PBX_IMPORTS_LIMIT} PBX provisions remaining (Pro: Unlimited)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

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
                    label = { Text("API Token (Optional)") },
                    placeholder = { Text("Bearer token if required") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        if (!viewModel.hasRemainingPbxImportQuota()) {
                            viewModel.notifyPbxImportQuotaReached()
                            onDismiss()
                            return@Button
                        }
                        errorMessage = null
                        isLoading = true
                        scope.launch {
                            val result = ictClient.discoverExtensions(pbxUrl, apiToken)
                            isLoading = false
                            hasSearched = true
                            result.onSuccess { exts ->
                                discoveredExtensions = exts
                                if (exts.isNotEmpty()) {
                                    viewModel.consumePbxImportQuota()
                                }
                                Toast.makeText(context, "Discovered ${exts.size} PBX extensions", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                discoveredExtensions = emptyList()
                                errorMessage = err.message ?: "Unable to connect to PBX endpoint"
                                Toast.makeText(context, "Discovery Error: ${errorMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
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
                        Text(
                            text = "Querying PBX Core...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Discover Extensions",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage ?: "",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (hasSearched && discoveredExtensions.isEmpty() && !isLoading) {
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
                                val existingPrimaryCount = viewModel.accounts.value.count { it.isPrimary }
                                val mapped = discoveredExtensions.mapIndexed { index, ext ->
                                    val isPrimarySlot = (existingPrimaryCount + index) < com.example.billing.FeatureTierCatalog.FREE_MAX_PRIMARY_LINES
                                    ictClient.toSipAccount(ext, isPrimary = isPrimarySlot)
                                }
                                viewModel.addSipAccounts(mapped)
                                Toast.makeText(context, "Imported all extensions into Softphone", Toast.LENGTH_SHORT).show()
                                onDismiss()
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
                                            val currentPrimaryCount = viewModel.accounts.value.count { it.isPrimary }
                                            val isPrimarySlot = currentPrimaryCount < com.example.billing.FeatureTierCatalog.FREE_MAX_PRIMARY_LINES
                                            val account = ictClient.toSipAccount(ext, isPrimary = isPrimarySlot)
                                            viewModel.saveAccount(
                                                id = null,
                                                name = account.name,
                                                user = account.username,
                                                pass = account.password,
                                                dom = account.domain,
                                                prt = account.port,
                                                trans = account.transport,
                                                disp = account.displayName,
                                                isPri = isPrimarySlot,
                                                accType = account.accountType
                                            )
                                            Toast.makeText(context, "Ext ${ext.extension} provisioned!", Toast.LENGTH_SHORT).show()
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text("Provision", fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Close", maxLines = 1)
            }
        }
    )
}
