package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel
import com.example.voip.ai.SpeechAudioBridge

@Composable
fun CallOverlayScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val call = viewModel.activeCall
    val liveCaptions by SpeechAudioBridge.captions.collectAsState()
    val isListeningAudio by SpeechAudioBridge.isListening.collectAsState()
    if (call.state == "Idle") return

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xE0100C0A)) // Semitransparent high-contrast backdrop
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        // Main calling card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .animateContentSize(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header details
                Text(
                    text = if (call.state == "Incoming") "INCOMING SIP CALL" else "OUTGOING SIP CALL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    text = call.sipAccountName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Avatar bubble
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = "Avatar",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Name & phone
                Text(
                    text = call.callerName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Text(
                    text = call.number,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                // State description / Timer
                when (call.state) {
                    "Ringing" -> {
                        Text(
                            text = "Ringing...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    "Incoming" -> {
                        Text(
                            text = "Incoming SIP invite...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    "Connected" -> {
                        val minutes = call.durationSeconds / 60
                        val seconds = call.durationSeconds % 60
                        val timeStr = String.format("%02d:%02d", minutes, seconds)
                        
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = if (call.isOnHold) "ON HOLD" else "CONNECTED",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (call.isOnHold) Color(0xFFFF9800) else Color(0xFF4CAF50),
                                    fontWeight = FontWeight.Bold
                                )
                                if (call.isRecording) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFE53935))
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "REC",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFE53935),
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = timeStr,
                                style = MaterialTheme.typography.displaySmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            // Live Audio Quality Diagnostic Badge
                            val stats = viewModel.callQualityStats
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF4CAF50))
                                    )
                                    Text(
                                        text = "${stats.codec} • MOS ${stats.mosRating} • ${stats.jitterMs}ms jitter • ${stats.packetLossPct}% loss",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Live AI Speech & IVR Transcription Bubble
                            if (isListeningAudio || liveCaptions.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 110.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                                                Text("AI Voice Captions", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 10.sp))
                                            }
                                            Text("Live Stream", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, color = Color(0xFF10B981)))
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        liveCaptions.takeLast(2).forEach { cap ->
                                            Text(
                                                text = "${cap.speaker}: ${cap.text}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                                color = if (cap.speaker == "AI Assistant") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Ended" -> {
                        Text(
                            text = "Call Ended",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color(0xFFE53935),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    "ErrorNoRegistration" -> {
                        Text(
                            text = "No Registered SIP Account. Call failed.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFE53935),
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Action controls
                if (call.state == "Incoming") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Accept Call (Cabinet-Green)
                        IconButton(
                            onClick = { viewModel.answerCall() },
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4CAF50))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Phone,
                                contentDescription = "Answer Call",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        // Reject Call (Red Close)
                        IconButton(
                            onClick = { viewModel.rejectCall() },
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE53935))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Decline",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                } else if (call.state == "Connected" || call.state == "Ringing") {
                    var showKeypad by remember { mutableStateOf(false) }
                    var showTransferDialog by remember { mutableStateOf(false) }
                    var transferTarget by remember { mutableStateOf("") }

                    // Active functional controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        CallControlToggle(
                            isActive = call.isMuted,
                            activeIcon = Icons.Default.MicOff,
                            inactiveIcon = Icons.Default.Mic,
                            label = "Mute",
                            onClick = { viewModel.toggleMuteCall() }
                        )

                        CallControlToggle(
                            isActive = call.isSpeakerphone,
                            activeIcon = Icons.AutoMirrored.Filled.VolumeUp,
                            inactiveIcon = Icons.AutoMirrored.Filled.VolumeMute,
                            label = "Speaker",
                            onClick = { viewModel.toggleSpeakerCall() }
                        )

                        CallControlToggle(
                            isActive = call.isOnHold,
                            activeIcon = Icons.Default.PlayArrow,
                            inactiveIcon = Icons.Default.Pause,
                            label = "Hold",
                            onClick = { viewModel.toggleHoldCall() }
                        )

                        CallControlToggle(
                            isActive = call.isRecording,
                            activeIcon = Icons.Default.FiberManualRecord,
                            inactiveIcon = Icons.Default.FiberManualRecord,
                            label = "Record",
                            onClick = { viewModel.toggleRecordCall() }
                        )

                        CallControlToggle(
                            isActive = showKeypad,
                            activeIcon = Icons.Default.Dialpad,
                            inactiveIcon = Icons.Default.Dialpad,
                            label = "Keypad",
                            onClick = { showKeypad = !showKeypad }
                        )

                        CallControlToggle(
                            isActive = false,
                            activeIcon = Icons.Default.PhoneForwarded,
                            inactiveIcon = Icons.Default.PhoneForwarded,
                            label = "Transfer",
                            onClick = { showTransferDialog = true }
                        )

                        CallControlToggle(
                            isActive = isListeningAudio,
                            activeIcon = Icons.Default.AutoAwesome,
                            inactiveIcon = Icons.Default.AutoAwesome,
                            label = "AI IVR",
                            onClick = {
                                if (isListeningAudio) {
                                    SpeechAudioBridge.stopAudioStreamTapping()
                                } else {
                                    SpeechAudioBridge.startAudioStreamTapping(call.callerName, isIvrMode = true)
                                }
                            }
                        )
                    }

                    if (showTransferDialog) {
                        AlertDialog(
                            onDismissRequest = { showTransferDialog = false },
                            title = { Text("Transfer Active Call") },
                            text = {
                                Column {
                                    Text(
                                        text = "Enter extension or SIP URI to transfer this call:",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedTextField(
                                        value = transferTarget,
                                        onValueChange = { transferTarget = it },
                                        label = { Text("Destination (e.g. 1002, sip:user@pbx)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        if (transferTarget.isNotBlank()) {
                                            viewModel.transferCall(transferTarget)
                                            showTransferDialog = false
                                        }
                                    }
                                ) {
                                    Text("Transfer")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showTransferDialog = false }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }

                    // Sliding keyboard for DTMF
                    AnimatedVisibility(
                        visible = showKeypad,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Send DTMF Tones",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            val dtmfKeys = listOf(
                                listOf("1", "2", "3"),
                                listOf("4", "5", "6"),
                                listOf("7", "8", "9"),
                                listOf("*", "0", "#")
                            )
                            dtmfKeys.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    row.forEach { dKey ->
                                        Box(
                                            modifier = Modifier
                                                .padding(4.dp)
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                .clickable { viewModel.sendDtmf(dKey) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = dKey,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // LARGE RED END CALL BUTTON
                    Button(
                        onClick = { viewModel.endCall() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935)),
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CallEnd,
                                contentDescription = "Hang Up"
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "END CALL",
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                } else if (call.state == "Ended") {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Ended Icon",
                        tint = Color(0xFFE53935),
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CallControlToggle(
    isActive: Boolean,
    activeIcon: ImageVector,
    inactiveIcon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(8.dp)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(
                    if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant
                )
        ) {
            Icon(
                imageVector = if (isActive) activeIcon else inactiveIcon,
                contentDescription = label,
                tint = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
