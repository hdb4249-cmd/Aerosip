package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PhoneForwarded
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainViewModel
import com.example.ui.components.CallDiagnosticsChartOverlay
import com.example.ui.theme.AeroMonoFontFamily
import com.example.ui.theme.emeraldAccentColor
import com.example.voip.ai.SpeechAudioBridge
import java.util.Locale

@Composable
fun CallOverlayScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val call = viewModel.activeCall
    val liveCaptions by SpeechAudioBridge.captions.collectAsStateWithLifecycle()
    val isListeningAudio by SpeechAudioBridge.isListening.collectAsStateWithLifecycle()
    val contactsList by viewModel.contacts.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    if (call.state == "Idle") return

    var showKeypad by remember(call.id) { mutableStateOf(false) }
    var showTransferDialog by remember(call.id) { mutableStateOf(false) }

    // Prevent accidental back-navigation beneath the live call overlay
    BackHandler(enabled = true) {
        when {
            showTransferDialog -> showTransferDialog = false
            showKeypad -> showKeypad = false
            call.state == "ErrorNoRegistration" -> viewModel.dismissCallError()
            else -> { /* Absorb back while call overlay is active */ }
        }
    }

    val context = LocalContext.current
    var hasCameraPermission by remember(call.id, call.isVideoCall) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        viewModel.refreshMissingPermissions(context)
    }

    val headerLabel = when {
        call.state == "Incoming" && call.isVideoCall -> "INCOMING HD VIDEO CALL"
        call.state == "Incoming" -> "INCOMING SIP CALL"
        call.isVideoCall -> "OUTGOING HD VIDEO CALL"
        else -> "OUTGOING SIP CALL"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xE0100C0A))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (call.isVideoCall) Color(0xFF0EA5E9) else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    modifier = Modifier.testTag("call_header_label")
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = call.sipAccountName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )

                if (call.isReconnecting) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f)),
                        modifier = Modifier.testTag("call_reconnecting_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "RECONNECTING NETWORK...",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1
                            )
                        }
                    }
                }

                viewModel.waitingIncomingCall?.let { waiting ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_waiting_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhoneInTalk,
                                    contentDescription = "Incoming call waiting",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (waiting.isVideoCall) "CALL WAITING • VIDEO" else "CALL WAITING",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${waiting.callerName} (${waiting.number})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.acceptWaitingCall() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("call_waiting_answer_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF047857),
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Hold & Answer",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.declineWaitingCall() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("call_waiting_decline_button"),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Decline",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                viewModel.heldCallLabel?.let { heldLabel ->
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = { viewModel.swapHeldCall() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("call_swap_held_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapCalls,
                            contentDescription = "Swap held call",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "On Hold: $heldLabel • Tap to Swap",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Video Stage for active/ringing HD Video calls
                if (call.isVideoCall && (call.state == "Connected" || call.state == "Ringing")) {
                    VideoCallStage(
                        isNativeVideoSession = call.isNativeVideoSession,
                        cameraFacing = viewModel.cameraFacing,
                        resolutionLabel = viewModel.resolution,
                        hasCameraPermission = hasCameraPermission,
                        onAttachNativeSurfaces = { localTex, remoteTex ->
                            viewModel.attachVideoSurfaces(localTex, remoteTex)
                        },
                        onFlipCamera = { viewModel.flipCamera() },
                        onRequestCameraPermission = {
                            try {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            } catch (_: Exception) {}
                        }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    // Avatar bubble for voice / incoming call
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (call.isVideoCall) Icons.Default.Videocam else Icons.Default.Person,
                            contentDescription = if (call.isVideoCall) "Incoming Video Avatar" else "Avatar",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(50.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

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
                    fontFamily = AeroMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                // State description / Timer
                when (call.state) {
                    "Ringing" -> {
                        Text(
                            text = if (call.isVideoCall) "Ringing (HD Video)..." else "Ringing...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    "Incoming" -> {
                        Text(
                            text = if (call.isVideoCall) "Incoming SIP HD video invite..." else "Incoming SIP invite...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    "Connected" -> {
                        val minutes = call.durationSeconds / 60
                        val seconds = call.durationSeconds % 60
                        val timeStr = String.format(Locale.US, "%02d:%02d", minutes, seconds)

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = if (call.isOnHold) "ON HOLD" else "CONNECTED",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (call.isOnHold) MaterialTheme.colorScheme.tertiary else emeraldAccentColor(),
                                    fontWeight = FontWeight.Bold
                                )
                                if (call.isRecording) {
                                    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
                                    val recDotAlpha by pulseTransition.animateFloat(
                                        initialValue = 1f,
                                        targetValue = 0.25f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(durationMillis = 700),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "rec_dot_alpha"
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .alpha(recDotAlpha)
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
                                fontFamily = AeroMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("call_duration_text")
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                            val routeLabel = if (call.isSpeakerphone) "Speaker" else viewModel.activeAudioRoute
                            val routeIcon = when (routeLabel) {
                                "Bluetooth" -> Icons.Default.BluetoothAudio
                                "Speaker" -> Icons.AutoMirrored.Filled.VolumeUp
                                else -> Icons.Default.Hearing
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.testTag("call_audio_route_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = routeIcon,
                                        contentDescription = "Audio route $routeLabel",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Audio: $routeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            CallDiagnosticsChartOverlay(
                                latestStats = viewModel.callQualityStats,
                                history = viewModel.callStatsHistory
                            )

                            if (call.isVideoCall) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = if (call.isNativeVideoSession) {
                                                "HD Video ${viewModel.resolution} • ${viewModel.cameraFacing} Cam"
                                            } else {
                                                "HD Video ${viewModel.resolution} • ${viewModel.cameraFacing} Cam (Preview)"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                }
                            }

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
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = "Barge-in",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold),
                                                    modifier = Modifier
                                                        .defaultMinSize(minWidth = 48.dp, minHeight = 32.dp)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .clickable { SpeechAudioBridge.interruptCurrentSpeech() }
                                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                                )
                                                Text("Live Stream", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, color = emeraldAccentColor()))
                                            }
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
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "No Registered SIP Account. Register a line to place calls.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFE53935),
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.dismissCallError()
                                        viewModel.settingsCategory = "Accounts"
                                        viewModel.navigateToTab(4)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("call_error_open_accounts_button")
                                ) {
                                    Text("SIP Accounts", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.dismissCallError() },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("call_error_dismiss_button")
                                ) {
                                    Text("Dismiss", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                viewModel.lastPurgeStatusMessage?.let { statusMsg ->
                    LaunchedEffect(statusMsg) {
                        kotlinx.coroutines.delay(3500)
                        if (viewModel.lastPurgeStatusMessage == statusMsg) {
                            viewModel.lastPurgeStatusMessage = null
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call_status_notice")
                    ) {
                        Text(
                            text = statusMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Action controls
                if (call.state == "Incoming") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.answerCall()
                                },
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF047857))
                                    .testTag("answer_call_button")
                            ) {
                                Icon(
                                    imageVector = if (call.isVideoCall) Icons.Default.Videocam else Icons.Default.Phone,
                                    contentDescription = "Answer Call",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (call.isVideoCall) "Answer Video" else "Answer",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = emeraldAccentColor()
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.rejectCall()
                                },
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE53935))
                                    .testTag("reject_call_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Decline",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Decline",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE53935)
                            )
                        }
                    }
                } else if (call.state == "Connected" || call.state == "Ringing") {
                    var transferTarget by remember(call.id) { mutableStateOf("") }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            CallControlToggle(
                                isActive = call.isMuted,
                                activeIcon = Icons.Default.MicOff,
                                inactiveIcon = Icons.Default.Mic,
                                label = "Mute",
                                tag = "call_toggle_mute",
                                onClick = { viewModel.toggleMuteCall() }
                            )

                            CallControlToggle(
                                isActive = call.isSpeakerphone,
                                activeIcon = Icons.AutoMirrored.Filled.VolumeUp,
                                inactiveIcon = Icons.AutoMirrored.Filled.VolumeMute,
                                label = "Speaker",
                                tag = "call_toggle_speaker",
                                onClick = { viewModel.toggleSpeakerCall() }
                            )

                            CallControlToggle(
                                isActive = call.isOnHold,
                                activeIcon = Icons.Default.PlayArrow,
                                inactiveIcon = Icons.Default.Pause,
                                label = "Hold",
                                tag = "call_toggle_hold",
                                onClick = { viewModel.toggleHoldCall() }
                            )

                            CallControlToggle(
                                isActive = call.isRecording,
                                activeIcon = Icons.Default.FiberManualRecord,
                                inactiveIcon = Icons.Default.FiberManualRecord,
                                label = "Record",
                                tag = "call_toggle_record",
                                onClick = { viewModel.toggleRecordCall() }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            CallControlToggle(
                                isActive = showKeypad,
                                activeIcon = Icons.Default.Dialpad,
                                inactiveIcon = Icons.Default.Dialpad,
                                label = "Keypad",
                                tag = "call_toggle_keypad",
                                onClick = { showKeypad = !showKeypad }
                            )

                            CallControlToggle(
                                isActive = false,
                                activeIcon = Icons.AutoMirrored.Filled.PhoneForwarded,
                                inactiveIcon = Icons.AutoMirrored.Filled.PhoneForwarded,
                                label = "Transfer",
                                tag = "call_transfer_button",
                                onClick = { showTransferDialog = true }
                            )

                            CallControlToggle(
                                isActive = call.isVideoCall,
                                activeIcon = Icons.Default.Videocam,
                                inactiveIcon = Icons.Default.VideocamOff,
                                label = "Video",
                                tag = "call_toggle_video",
                                onClick = {
                                    if (!call.isVideoCall && !hasCameraPermission) {
                                        try {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        } catch (_: Exception) {}
                                    }
                                    viewModel.toggleVideoCall()
                                }
                            )

                            CallControlToggle(
                                isActive = isListeningAudio,
                                activeIcon = Icons.Default.AutoAwesome,
                                inactiveIcon = Icons.Default.AutoAwesome,
                                label = "AI IVR",
                                tag = "call_toggle_ai_ivr",
                                onClick = {
                                    if (isListeningAudio) {
                                        SpeechAudioBridge.stopAudioStreamTapping()
                                    } else {
                                        SpeechAudioBridge.startAudioStreamTapping(call.callerName, isIvrMode = true)
                                    }
                                }
                            )
                        }
                    }

                    if (showTransferDialog) {
                        AlertDialog(
                            onDismissRequest = {
                                showTransferDialog = false
                                transferTarget = ""
                            },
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
                                    if (contactsList.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Text(
                                            text = "Quick Pick",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(contactsList, key = { it.id }) { contact ->
                                                AssistChip(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        transferTarget = contact.phone
                                                    },
                                                    label = {
                                                        Text(
                                                            text = contact.name,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Default.Person,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    },
                                                    modifier = Modifier
                                                        .defaultMinSize(minHeight = 48.dp)
                                                        .testTag("transfer_quick_pick_${contact.id}")
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        if (transferTarget.isNotBlank()) {
                                            viewModel.transferCall(transferTarget)
                                            transferTarget = ""
                                            showTransferDialog = false
                                        }
                                    },
                                    enabled = transferTarget.isNotBlank(),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("confirm_transfer_button")
                                ) {
                                    Text("Transfer", maxLines = 1)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        transferTarget = ""
                                        showTransferDialog = false
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Cancel", maxLines = 1)
                                }
                            }
                        )
                    }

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
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.sendDtmf(dKey)
                                                },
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

                    Spacer(modifier = Modifier.height(20.dp))

                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.endCall()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935)),
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag("end_call_button"),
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
                                letterSpacing = 1.sp,
                                maxLines = 1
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
private fun VideoCallStage(
    isNativeVideoSession: Boolean,
    cameraFacing: String,
    resolutionLabel: String,
    hasCameraPermission: Boolean,
    onAttachNativeSurfaces: (Any?, Any?) -> Unit,
    onFlipCamera: () -> Unit,
    onRequestCameraPermission: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var nativeLocalTexture by remember { mutableStateOf<TextureView?>(null) }
    var nativeRemoteTexture by remember { mutableStateOf<TextureView?>(null) }

    if (isNativeVideoSession) {
        DisposableEffect(nativeLocalTexture, nativeRemoteTexture) {
            onAttachNativeSurfaces(nativeLocalTexture, nativeRemoteTexture)
            onDispose {
                onAttachNativeSurfaces(null, null)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0B1120))
            .testTag("video_call_stage")
    ) {
        // Remote video viewport
        if (isNativeVideoSession) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { nativeRemoteTexture = it }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Informative active video stream backdrop when signaling via WSS
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Remote Video Stream",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Audio-Only SIP Session (Remote Video Inactive)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFE2E8F0)
                    )
                    Text(
                        text = "Local preview available • Requested $resolutionLabel",
                        fontSize = 10.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }

        // Local Camera Self-Preview PiP (top-right)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(width = 92.dp, height = 126.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1E293B))
                .testTag("local_video_pip")
        ) {
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onRequestCameraPermission() }
                        .padding(6.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.VideocamOff,
                        contentDescription = "Enable Camera",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Grant Camera",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            } else if (isNativeVideoSession) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).also { nativeLocalTexture = it }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Non-native video session (e.g. WSS): render live CameraX local self-preview
                val previewView = remember(context) {
                    PreviewView(context).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                }
                DisposableEffect(lifecycleOwner, cameraFacing, hasCameraPermission) {
                    var cameraProvider: ProcessCameraProvider? = null
                    val future = try {
                        ProcessCameraProvider.getInstance(context)
                    } catch (_: Throwable) {
                        null
                    }
                    future?.addListener({
                        try {
                            cameraProvider = future.get()
                            val selector = if (cameraFacing.equals("Back", ignoreCase = true)) {
                                CameraSelector.DEFAULT_BACK_CAMERA
                            } else {
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            }
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            cameraProvider?.unbindAll()
                            cameraProvider?.bindToLifecycle(lifecycleOwner, selector, preview)
                        } catch (_: Throwable) {}
                    }, ContextCompat.getMainExecutor(context))

                    onDispose {
                        try { cameraProvider?.unbindAll() } catch (_: Throwable) {}
                    }
                }
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
            }

            IconButton(
                onClick = onFlipCamera,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(48.dp)
                    .testTag("flip_camera_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = "Flip Camera",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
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
    tag: String = "",
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(4.dp)
    ) {
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(
                    if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant
                )
                .let { if (tag.isNotEmpty()) it.testTag(tag) else it }
        ) {
            Icon(
                imageVector = if (isActive) activeIcon else inactiveIcon,
                contentDescription = label,
                tint = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

