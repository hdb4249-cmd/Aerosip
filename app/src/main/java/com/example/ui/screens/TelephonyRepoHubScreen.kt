package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.voip.acd.VicidialWallboardConnector
import com.example.voip.ai.AiVoiceAgentEngine
import com.example.voip.ai.AiVoiceEngineType
import com.example.voip.pbx.PbxConfigParser
import com.example.voip.webrtc.WebRtcBackendType
import com.example.voip.webrtc.WebRtcGatewayConnector
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelephonyRepoHubScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedModuleIndex by remember { mutableStateOf(0) } // 0: PBX, 1: WebRTC/WSS, 2: AI Voice, 3: Call Center

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Telephony Repositories & Modules",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Asterisk • FreeSWITCH • Janus • Pipecat • Vicidial",
                            style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.currentScreen = "Dashboard" }) {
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

@Composable
fun PbxCoreTabContent(viewModel: MainViewModel) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedPreset by remember { mutableStateOf("FusionPBX") }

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
                        text = "PBX Core Engine Integrations",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Ingests configs from Asterisk (pjsip.conf), FreeSWITCH (Sofia XML), and FusionPBX (Multi-tenant domain XML).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Asterisk PJSIP", "FreeSWITCH", "FusionPBX").forEach { name ->
                    FilterChip(
                        selected = selectedPreset == name,
                        onClick = { selectedPreset = name },
                        label = { Text(name, fontSize = 11.sp) }
                    )
                }
            }
        }

        item {
            val configSnippet = when (selectedPreset) {
                "Asterisk PJSIP" -> PbxConfigParser.getSampleAsteriskPjsipConfig()
                "FreeSWITCH" -> PbxConfigParser.getSampleFreeSwitchXml()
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
                            text = "$selectedPreset Configuration Template",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Auto-Validated",
                            style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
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
                        "Asterisk PJSIP" -> PbxConfigParser.parseAsteriskPjsipConf(PbxConfigParser.getSampleAsteriskPjsipConfig(), "asterisk.local")
                        "FreeSWITCH" -> PbxConfigParser.parseFreeSwitchDirectoryXml(PbxConfigParser.getSampleFreeSwitchXml(), "freeswitch.local")
                        else -> PbxConfigParser.parseFusionPbxXml(PbxConfigParser.getSampleFusionPbxXml(), "tenant1.fusionpbx.cloud")
                    }

                    coroutineScope.launch {
                        for (acc in result.accounts) {
                            viewModel.addSipAccount(acc)
                        }
                        Toast.makeText(context, "Imported ${result.accounts.size} ${result.pbxType} accounts into Room DB!", Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Deploy & Ingest $selectedPreset to Accounts")
            }
        }
    }
}

@Composable
fun WebRtcGateTabContent() {
    val context = LocalContext.current
    val config by WebRtcGatewayConnector.currentConfig.collectAsState()
    val isConnected by WebRtcGatewayConnector.isConnected.collectAsState()
    val events by WebRtcGatewayConnector.events.collectAsState()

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
                        text = "Janus WebRTC Gateway, LiveKit SFU, and Kamailio SIP-over-WebSocket with DTLS-SRTP and TURN relay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WebRtcBackendType.values().forEach { backend ->
                    FilterChip(
                        selected = config.backend == backend,
                        onClick = { WebRtcGatewayConnector.updateConfig(config.copy(backend = backend)) },
                        label = { Text(backend.label, fontSize = 11.sp) }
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
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConnected) Color(0xFFEF4444) else Color(0xFF10B981)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(if (isConnected) Icons.Default.Close else Icons.Default.Cable, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isConnected) "Disconnect Gateway" else "Connect WebSocket Signal Bridge")
            }
        }

        items(events) { ev ->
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

@Composable
fun AiVoiceTabContent() {
    val config by AiVoiceAgentEngine.config.collectAsState()
    val metrics by AiVoiceAgentEngine.pipelineMetrics.collectAsState()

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
                        text = "AI Voice Agents & Real-Time IVR",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Pipecat (FrameProcessor audio pipeline), Vocode (Conversational actions), and Bolna voice webhooks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiVoiceEngineType.values().forEach { engine ->
                    FilterChip(
                        selected = config.engineType == engine,
                        onClick = { AiVoiceAgentEngine.updateConfig(config.copy(engineType = engine)) },
                        label = { Text(engine.label, fontSize = 11.sp) }
                    )
                }
            }
        }

        item {
            Text(
                text = "Pipeline Latency Telemetry",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }

        items(metrics) { m ->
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
                        color = Color(0xFF10B981).copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "${m.latencyMs} ms",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF047857), fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CallCenterTabContent(viewModel: MainViewModel) {
    val vicidialStats by VicidialWallboardConnector.campaignStats.collectAsState()
    val routingRules by VicidialWallboardConnector.openAcdRouting.collectAsState()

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
                        text = "Vicidial WebSocket Wallboard telemetry, OpenACD skill routing, and FreePBX QueueMetrics.",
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
                    icon = Icons.Default.CallMissed,
                    color = if (vicidialStats.dropRatePct > 3f) Color(0xFFEF4444) else Color(0xFF10B981)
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

        item {
            Text(
                text = "OpenACD Skill-Based Routing Rules",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }

        items(routingRules) { rule ->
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
                onClick = { viewModel.currentScreen = "AcdWallboard" },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open Live Agent Wallboard & Queue Dispatcher")
            }
        }
    }
}
