package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel

private data class UpcomingFeatureItem(
    val id: String,
    val title: String,
    val category: String,
    val statusBadge: String,
    val summary: String,
    val technicalNote: String,
    val icon: ImageVector,
    val accentColor: Color,
    val previewRoute: String? = null,
    val previewLabel: String = "View UI Preview"
)

@Composable
fun ComingSoonScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val upcomingFeatures = remember {
        listOf(
            UpcomingFeatureItem(
                id = "sip_messaging",
                title = "SIP Instant Messaging (RFC 3428)",
                category = "Messaging",
                statusBadge = "Simulated Preview",
                summary = "Real-time extension-to-extension SIP MESSAGE delivery receipts and Room-persisted chat threads.",
                technicalNote = "Current threads in preview are local UI placeholders pending live SIP MESSAGE transport.",
                icon = Icons.AutoMirrored.Filled.Chat,
                accentColor = Color(0xFF0EA5E9),
                previewRoute = "ChatsPreview",
                previewLabel = "Open Chat Preview"
            ),
            UpcomingFeatureItem(
                id = "webrtc_sfu",
                title = "WebRTC SFU Media Gateway Bridge",
                category = "Media & AI",
                statusBadge = "Roadmap / Stub",
                summary = "ICE/DTLS PeerConnection media bridging through enterprise SFU gateways for multi-party rooms.",
                technicalNote = "Requires native PeerConnection room signaling handshake; currently operates as a preview workflow.",
                icon = Icons.Default.Hub,
                accentColor = Color(0xFF6366F1),
                previewRoute = "RepoHub",
                previewLabel = "Open Module Preview"
            ),
            UpcomingFeatureItem(
                id = "ai_voice_ivr",
                title = "AI Voice Agent & Live Call Captions",
                category = "Media & AI",
                statusBadge = "Roadmap / Stub",
                summary = "Automated live voice receptionist handoff and real-time audio transcription captions inside active calls.",
                technicalNote = "Currently displays simulated turn responses until live streaming speech pipeline deployment.",
                icon = Icons.Default.RecordVoiceOver,
                accentColor = Color(0xFFEC4899),
                previewRoute = "RepoHub",
                previewLabel = "Open Module Preview"
            ),
            UpcomingFeatureItem(
                id = "acd_wallboard",
                title = "Call Center ACD & Campaign Wallboard",
                category = "Protocols & Queues",
                statusBadge = "Simulated Preview",
                summary = "Live agent wrap-up timers, SLA dashboards, and real-time server push queue distribution.",
                technicalNote = "Live PBX push feeds are planned; currently uses local queue simulation events.",
                icon = Icons.Default.HeadsetMic,
                accentColor = Color(0xFF10B981),
                previewRoute = "AcdWallboard",
                previewLabel = "Open Wallboard Preview"
            ),
            UpcomingFeatureItem(
                id = "iax2_xmpp",
                title = "Native IAX2 & XMPP Transport Engines",
                category = "Protocols & Queues",
                statusBadge = "Roadmap / Stub",
                summary = "Direct UDP trunking for Inter-Asterisk Exchange (IAX2) and native XMPP/Jingle federation.",
                technicalNote = "Production account setup currently runs deployed SIP (UDP/TCP/TLS) and SIP-over-WebSocket (WSS).",
                icon = Icons.Default.Dns,
                accentColor = Color(0xFFF59E0B)
            )
        )
    }

    val categories = listOf("All", "Messaging", "Media & AI", "Protocols & Queues")
    var selectedCategory by remember { mutableStateOf("All") }

    val filteredItems = remember(selectedCategory, upcomingFeatures) {
        if (selectedCategory == "All") upcomingFeatures
        else upcomingFeatures.filter { it.category == selectedCategory }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Upcoming modules",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Coming Soon & Roadmap",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Preview modules and non-deployed features are separated here so production tabs stay 100% live.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("coming_soon_filter_${category.lowercase().replace(" ", "_")}"),
                        label = {
                            Text(
                                text = category,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        items(filteredItems, key = { it.id }) { item ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("coming_soon_card_${item.id}"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(item.accentColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title,
                                tint = item.accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                color = item.accentColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = item.statusBadge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = item.accentColor,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = item.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item.technicalNote,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (item.previewRoute != null) {
                        OutlinedButton(
                            onClick = { viewModel.navigateToScreen(item.previewRoute) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("coming_soon_preview_${item.id}")
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = item.previewLabel,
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

        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
