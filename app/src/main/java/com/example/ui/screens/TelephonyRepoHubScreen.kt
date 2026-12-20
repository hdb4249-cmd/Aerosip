package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.PhoneCallback
import androidx.compose.material.icons.automirrored.filled.PhoneMissed
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.ui.theme.emeraldAccentColor
import com.example.voip.acd.VicidialWallboardConnector
import com.example.voip.ai.AiVoiceAgentEngine
import com.example.voip.ai.AiVoiceEngineType
import com.example.voip.pbx.PbxConfigParser
import com.example.voip.webrtc.WebRtcBackendType
import com.example.voip.webrtc.WebRtcGatewayConnector
import kotlinx.coroutines.launch

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelephonyRepoHubScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler {
        viewModel.navigateBack()
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedModuleIndex by remember { mutableStateOf(0) } // 0: PBX, 1: WebRTC/WSS, 2: AI Voice, 3: Call Center

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Telephony Modules",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "PBX Profiles • WebRTC • Voice IVR • Queues",
                            style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { viewModel.navigateBack() },
                        modifier = Modifier.size(48.dp).testTag("repo_hub_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Module Tabs
            ScrollableTabRow(
                selectedTabIndex = selectedModuleIndex,
                edgePadding = 0.dp,
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedModuleIndex == 0,
                    onClick = { selectedModuleIndex = 0 },
                    text = { Text("1. PBX Core", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedModuleIndex == 1,
                    onClick = { selectedModuleIndex = 1 },
                    text = { Text("2. WebRTC Gate", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedModuleIndex == 2,
                    onClick = { selectedModuleIndex = 2 },
                    text = { Text("3. AI Voice IVR", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedModuleIndex == 3,
                    onClick = { selectedModuleIndex = 3 },
                    text = { Text("4. Call Center", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                )
            }

            when (selectedModuleIndex) {
                0 -> PbxCoreTabContent(viewModel)
                1 -> WebRtcGateTabContent()
                2 -> AiVoiceTabContent()
                3 -> CallCenterTabContent(viewModel)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PbxCoreTabContent(viewModel: MainViewModel) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedPreset by remember { mutableStateOf("Multi-Tenant XML") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "PBX Core Profile Importer",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Ingests standard INI endpoint configs and multi-tenant directory XML profiles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("SIP Config (INI)", "Directory XML", "Multi-Tenant XML").forEach { name ->
                    FilterChip(
                        selected = selectedPreset == name,
                        onClick = { selectedPreset = name },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        label = { Text(name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        item {
            val configSnippet = when (selectedPreset) {
                "SIP Config (INI)" -> PbxConfigParser.getSampleAsteriskPjsipConfig()
                "Directory XML" -> PbxConfigParser.getSampleFreeSwitchXml()
                else -> PbxConfigParser.getSampleFusionPbxXml()
            }

            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$selectedPreset Template",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Auto-Validated",
                            style = MaterialTheme.typography.labelSmall.copy(color = emeraldAccentColor(), fontWeight = FontWeight.Bold)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = configSnippet,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Button(
                onClick = {
                    val result = when (selectedPreset) {
                        "SIP Config (INI)" -> PbxConfigParser.parseAsteriskPjsipConf(PbxConfigParser.getSampleAsteriskPjsipConfig(), "pbx.local")
                        "Directory XML" -> PbxConfigParser.parseFreeSwitchDirectoryXml(PbxConfigParser.getSampleFreeSwitchXml(), "sip.local")
                        else -> PbxConfigParser.parseFusionPbxXml(PbxConfigParser.getSampleFusionPbxXml(), "tenant1.sip.local")
                    }
                    if (result.accounts.isNotEmpty()) {
                        if (!viewModel.consumePbxImportQuota()) {
                            return@Button
                        }
                        viewModel.addSipAccounts(result.accounts)
                        Toast.makeText(context, "Imported ${result.accounts.size} profiles into local storage!", Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("repo_hub_deploy_pbx_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Deploy $selectedPreset Profile",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebRtcGateTabContent() {
    val context = LocalContext.current
    val config by WebRtcGatewayConnector.currentConfig.collectAsStateWithLifecycle()
    val isConnected by WebRtcGatewayConnector.isConnected.collectAsStateWithLifecycle()
    val events by WebRtcGatewayConnector.events.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "WebRTC & WSS Media Gateway",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Real-time WebRTC gateway, SFU media bridge, and SIP-over-WebSocket signaling with DTLS-SRTP and TURN relay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WebRtcBackendType.values().forEach { backend ->
                    val displayLabel = when (backend) {
                        WebRtcBackendType.JANUS_GATEWAY -> "Standard WebRTC"
                        WebRtcBackendType.LIVEKIT_SFU -> "SFU Media Bridge"
                        WebRtcBackendType.KAMAILIO_WSS -> "SIP-over-WSS"
                    }
                    FilterChip(
                        selected = config.backend == backend,
                        onClick = { WebRtcGatewayConnector.updateConfig(config.copy(backend = backend)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        label = { Text(displayLabel, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        item {
            Button(
                onClick = {
                    if (isConnected) {
                        WebRtcGatewayConnector.disconnectSession()
                    } else {
                        WebRtcGatewayConnector.connectSession { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("repo_hub_webrtc_connect_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConnected) Color(0xFFEF4444) else Color(0xFF047857)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(if (isConnected) Icons.Default.Close else Icons.Default.Cable, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isConnected) "Disconnect Gateway" else "Connect WebSocket Bridge",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        WebRtcGatewayConnector.sendTestSdpOffer()
                        Toast.makeText(context, "Dispatched SDP Offer over WSS", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("SDP Offer", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        WebRtcGatewayConnector.gatherIceCandidates()
                        Toast.makeText(context, "Gathered ICE Candidates (Host + STUN)", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.ShareLocation, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Gather ICE", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = { WebRtcGatewayConnector.clearEvents() },
                    modifier = Modifier.weight(0.9f).defaultMinSize(minHeight = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.ClearAll, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        items(
            count = events.size,
            key = { index ->
                val ev = events[index]
                "${ev.timestamp}_${ev.type}_$index"
            }
        ) { index ->
            val ev = events[index]
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = ev.type, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary))
                    Text(text = ev.payload, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), modifier = Modifier.weight(1f).padding(start = 8.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiVoiceTabContent() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val config by AiVoiceAgentEngine.config.collectAsStateWithLifecycle()
    val metrics by AiVoiceAgentEngine.pipelineMetrics.collectAsStateWithLifecycle()

    var showJsonDialog by remember { mutableStateOf(false) }
    var userPrompt by remember { mutableStateOf("Check SIP trunk health") }
    var isProcessingTurn by remember { mutableStateOf(false) }
    var latestResponse by remember { mutableStateOf<String?>(null) }

    val selectedEngineDisplayName = when (config.engineType) {
        AiVoiceEngineType.PIPECAT_PIPELINE -> "Audio Frame Pipeline"
        AiVoiceEngineType.VOCODE_CORE -> "Conversational Flow"
        AiVoiceEngineType.BOLNA_AI -> "Voice Webhook"
        AiVoiceEngineType.LIVEKIT_AGENTS -> "Live Media Agent"
    }

    if (showJsonDialog) {
        val jsonText = when (config.engineType) {
            AiVoiceEngineType.PIPECAT_PIPELINE -> AiVoiceAgentEngine.getSamplePipecatJson()
            AiVoiceEngineType.VOCODE_CORE -> AiVoiceAgentEngine.getSampleVocodeConfig()
            else -> AiVoiceAgentEngine.getSampleBolnaConfig()
        }

        AlertDialog(
            onDismissRequest = { showJsonDialog = false },
            title = {
                Text("$selectedEngineDisplayName Schema", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = jsonText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showJsonDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Close", maxLines = 1)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Voice Agents & Real-Time IVR",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Streaming audio frame pipeline, conversational flow routing, and webhook-driven IVR automation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiVoiceEngineType.values().forEach { engine ->
                    val label = when (engine) {
                        AiVoiceEngineType.PIPECAT_PIPELINE -> "Audio Frame Pipeline"
                        AiVoiceEngineType.VOCODE_CORE -> "Conversational Flow"
                        AiVoiceEngineType.BOLNA_AI -> "Voice Webhook"
                        AiVoiceEngineType.LIVEKIT_AGENTS -> "Live Media Agent"
                    }
                    FilterChip(
                        selected = config.engineType == engine,
                        onClick = { AiVoiceAgentEngine.updateConfig(config.copy(engineType = engine)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        label = { Text(label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }

        // Interactive Voice Pipeline Box
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Test Voice Pipeline Turn",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showJsonDialog = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Inspect Schema", fontSize = 11.sp, maxLines = 1)
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Check trunk health", "Inquire balance", "Transfer to support").forEach { q ->
                            SuggestionChip(
                                onClick = { userPrompt = q },
                                label = { Text(q, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = userPrompt,
                        onValueChange = { userPrompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Caller Utterance") },
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp)
                    )

                    Button(
                        onClick = {
                            if (userPrompt.isNotBlank() && !isProcessingTurn) {
                                isProcessingTurn = true
                                coroutineScope.launch {
                                    val reply = AiVoiceAgentEngine.simulateVoiceTurn(userPrompt)
                                    latestResponse = reply
                                    isProcessingTurn = false
                                    Toast.makeText(context, "Voice response synthesized!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("repo_hub_ai_turn_btn"),
                        enabled = !isProcessingTurn,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isProcessingTurn) "Processing Pipeline..." else "Execute Voice Turn",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (latestResponse != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "AI Agent: ${latestResponse.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Pipeline Latency Telemetry",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }

        items(metrics, key = { it.stageName }) { m ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = m.stageName, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = emeraldAccentColor().copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "${m.latencyMs} ms",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(color = emeraldAccentColor(), fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CallCenterTabContent(viewModel: MainViewModel) {
    val context = LocalContext.current
    val vicidialStats by VicidialWallboardConnector.campaignStats.collectAsStateWithLifecycle()
    val routingRules by VicidialWallboardConnector.openAcdRouting.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Call Center & Agent Wallboard Engine",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Real-time campaign metrics, skill-based routing rules, and agent SLA monitoring.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WallboardMetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Drop Rate",
                    value = "${vicidialStats.dropRatePct}%",
                    subtitle = "Calls Dropped: ${vicidialStats.callsDropped}",
                    icon = Icons.AutoMirrored.Filled.CallMissed,
                    color = if (vicidialStats.dropRatePct > 3f) Color(0xFFEF4444) else emeraldAccentColor()
                )
                WallboardMetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Dial Level",
                    value = "${vicidialStats.dialLevel}x",
                    subtitle = "Predictive Ratio",
                    icon = Icons.Default.Speed,
                    color = MaterialTheme.colorScheme.primary
                )
                WallboardMetricCard(
                    modifier = Modifier.weight(1f),
                    title = "Agents",
                    value = "${vicidialStats.agentsLoggedIn}",
                    subtitle = "${vicidialStats.agentsInCall} in call",
                    icon = Icons.Default.Groups,
                    color = Color(0xFF3B82F6)
                )
            }
        }

        // Queue Activity Test Buttons
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        VicidialWallboardConnector.simulateCallActivity(isAnswered = true)
                        Toast.makeText(context, "Inbound call answered by agent", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.PhoneCallback, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Answer Call", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        VicidialWallboardConnector.simulateCallActivity(isAnswered = false)
                        Toast.makeText(context, "Inbound call abandoned / dropped", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.PhoneMissed, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Drop Call", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        item {
            Text(
                text = "Skill-Based Routing Rules",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }

        items(routingRules, key = { it.skillGroup }) { rule ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(text = rule.skillGroup, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text = "Algorithm: ${rule.routingAlgorithm} • Timeout: ${rule.overflowTimeoutSec}s -> ${rule.overflowAction}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Button(
                onClick = { viewModel.navigateToScreen("AcdWallboard") },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("repo_hub_open_wallboard_btn"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Open Agent Wallboard & Dispatcher",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
