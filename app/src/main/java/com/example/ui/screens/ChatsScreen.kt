package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.MainViewModel

data class ChatMessage(
    val sender: String,
    val text: String,
    val timeLabel: String,
    val isMe: Boolean
)

data class ChatThread(
    val id: Int,
    val name: String,
    val avatarColorHex: String,
    val snippet: String,
    val timeLabel: String,
    val initialMessages: List<ChatMessage>
)

@Composable
fun ChatsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    // Initial seeded state
    var selectedThreadId by remember { mutableStateOf<Int?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    if (selectedThreadId != null) {
        BackHandler {
            selectedThreadId = null
        }
    }
    
    // In memory session threads holds the message lists
    val threads = remember {
        mutableStateListOf(
            ChatThread(
                id = 1,
                name = "Alice PBX Extension",
                avatarColorHex = "388E3C",
                snippet = "Are you free for the SIP trunk validation?",
                timeLabel = "09:42 AM",
                initialMessages = listOf(
                    ChatMessage("Alice", "Hello there! Is the new softphone SIP profile set up yet?", "09:30 AM", false),
                    ChatMessage("Me", "Yes, just registered the primary slots.", "09:35 AM", true),
                    ChatMessage("Alice", "Are you free for the SIP trunk validation?", "09:42 AM", false)
                )
            ),
            ChatThread(
                id = 2,
                name = "Carrier Support Center",
                avatarColorHex = "0288D1",
                snippet = "Please review your inbound DTMF transmission rules.",
                timeLabel = "Yesterday",
                initialMessages = listOf(
                    ChatMessage("Carrier", "Your SIP account credential trunk is active.", "Yesterday 11:20 AM", false),
                    ChatMessage("Carrier", "Please review your inbound DTMF transmission rules if RFC2833 fails to deliver dial clicks.", "Yesterday 11:21 AM", false)
                )
            ),
            ChatThread(
                id = 3,
                name = "AeroSIP Support Desk",
                avatarColorHex = "00B4D8",
                snippet = "Welcome to AeroSIP Softphone!",
                timeLabel = "Recent",
                initialMessages = listOf(
                    ChatMessage("Support", "Welcome to AeroSIP Softphone! Configure up to 3 primary lines immediately, or unlock up to 10 enterprise lines in the Licensing Center.", "01:05 PM", false)
                )
            )
        )
    }

    val activeThread = remember(selectedThreadId) {
        threads.firstOrNull { it.id == selectedThreadId }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(16.dp)
    ) {
        if (activeThread == null) {
            // Display master thread list
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = { viewModel.navigateBack() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Coming Soon",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SIP Chat Messages",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Simulated Preview • Live RFC 3428 Coming Soon",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(threads, key = { it.id }) { thread ->
                    ThreadListItem(
                        thread = thread,
                        onClick = { selectedThreadId = thread.id }
                    )
                }
            }
        } else {
            // Display active chat detail panel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { selectedThreadId = null },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                val initial = if (activeThread.name.isNotEmpty()) activeThread.name.first().toString() else "U"
                val col = remember(activeThread.avatarColorHex) {
                    try { Color(android.graphics.Color.parseColor("#" + activeThread.avatarColorHex)) } catch (e: Exception) { Color(0xFF00B4D8) }
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(col),
                    contentAlignment = Alignment.Center
                ) {
                    Text(initial.uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = activeThread.name,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Active SIP Session Message Thread",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Message scrolling feed
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    count = activeThread.initialMessages.size,
                    key = { index ->
                        val msg = activeThread.initialMessages[index]
                        "${index}_${msg.timeLabel}_${msg.sender}"
                    }
                ) { index ->
                    BubbleBox(msg = activeThread.initialMessages[index])
                }
            }

            // Msg Input field row
            var textInput by remember { mutableStateOf("") }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    placeholder = { Text("Write message...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(20.dp)
                )

                IconButton(
                    onClick = {
                        if (textInput.isNotBlank()) {
                            val newMsg = ChatMessage("Me", textInput, "Just now", true)
                            val idx = threads.indexOfFirst { it.id == activeThread.id }
                            if (idx != -1) {
                                val currentList = threads[idx].initialMessages.toMutableList()
                                currentList.add(newMsg)
                                threads[idx] = threads[idx].copy(
                                    snippet = textInput,
                                    timeLabel = "Just now",
                                    initialMessages = currentList
                                )
                            }
                            textInput = ""
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ThreadListItem(
    thread: ChatThread,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val i = if (thread.name.isNotEmpty()) thread.name.first().toString() else "C"
            val col = remember(thread.avatarColorHex) {
                try { Color(android.graphics.Color.parseColor("#" + thread.avatarColorHex)) } catch (e: Exception) { Color(0xFF00B4D8) }
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(col),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = i.uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = thread.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = thread.timeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = thread.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BubbleBox(msg: ChatMessage) {
    val alignMe = if (msg.isMe) Alignment.End else Alignment.Start
    val bgCol = if (msg.isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val txtCol = if (msg.isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = if (msg.isMe) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 0.dp)
    } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 16.dp)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignMe
    ) {
        Surface(
            color = bgCol,
            shape = shape,
            tonalElevation = 1.dp,
            modifier = Modifier.widthIn(max = 260.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (!msg.isMe) {
                    Text(
                        text = msg.sender,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = txtCol
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = msg.timeLabel,
                    fontSize = 9.sp,
                    color = txtCol.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}
