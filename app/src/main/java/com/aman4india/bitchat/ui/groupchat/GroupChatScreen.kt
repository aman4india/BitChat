package com.aman4india.bitchat.ui.groupchat

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.util.Base64
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.TransportType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import coil.compose.AsyncImage
import androidx.compose.ui.viewinterop.AndroidView
import java.text.SimpleDateFormat
import java.io.File
import java.io.FileOutputStream
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupChatScreen(
    onBack: () -> Unit,
    viewModel: GroupChatViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var membersDialogOpen by remember { mutableStateOf(false) }
    var editableMemberIds by remember(state.members) {
        mutableStateOf(state.members.filter { it.selected }.map { it.id }.toSet())
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selectedUri ->
            takeReadPermission(context, selectedUri)
            viewModel.sendMediaMessage(selectedUri.toString(), MessageType.IMAGE)
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selectedUri ->
            takeReadPermission(context, selectedUri)
            viewModel.sendMediaMessage(selectedUri.toString(), MessageType.VIDEO)
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selectedUri ->
            takeReadPermission(context, selectedUri)
            viewModel.sendMediaMessage(selectedUri.toString(), MessageType.AUDIO)
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selectedUri ->
            takeReadPermission(context, selectedUri)
            viewModel.sendMediaMessage(selectedUri.toString(), MessageType.FILE)
        }
    }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "Group: ${state.groupId.take(8)}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = {
                        editableMemberIds = state.members.filter { it.selected }.map { it.id }.toSet()
                        membersDialogOpen = true
                    }) {
                        Text("Members")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (membersDialogOpen) {
            AlertDialog(
                onDismissRequest = { membersDialogOpen = false },
                title = { Text("Manage Members") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.members.forEach { member ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(member.name)
                                Checkbox(
                                    checked = member.id in editableMemberIds,
                                    onCheckedChange = { checked ->
                                        editableMemberIds = if (checked) {
                                            editableMemberIds + member.id
                                        } else {
                                            editableMemberIds - member.id
                                        }
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.updateMembers(editableMemberIds)
                        membersDialogOpen = false
                    }) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { membersDialogOpen = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (state.error != null) {
            Text(
                text = state.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                textAlign = TextAlign.Center
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.messages, key = { it.id }) { message ->
                    GroupMessageBubble(message = message)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = { imagePicker.launch(arrayOf("image/*")) }) { Text("Photo") }
                TextButton(onClick = { videoPicker.launch(arrayOf("video/*")) }) { Text("Video") }
                TextButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) { Text("Audio") }
                TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }) { Text("File") }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.currentInput,
                    onValueChange = viewModel::onInputChange,
                    enabled = state.isReady,
                    modifier = Modifier
                        .weight(1f)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyUp && keyEvent.key == Key.Enter && state.isReady) {
                                viewModel.sendTextMessage()
                                true
                            } else {
                                false
                            }
                        },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { viewModel.sendTextMessage() }),
                    placeholder = { Text("Type group message") }
                )
                Button(onClick = viewModel::sendTextMessage, enabled = state.isReady) {
                    Text("Send")
                }
            }
        }
    }
}

@Composable
private fun GroupMessageBubble(message: GroupChatUiMessage) {
    val alignment = if (message.isMine) Alignment.End else Alignment.Start
    val containerColor = if (message.isMine) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val bubbleShape = if (message.isMine) {
        RoundedCornerShape(18.dp, 6.dp, 18.dp, 18.dp)
    } else {
        RoundedCornerShape(6.dp, 18.dp, 18.dp, 18.dp)
    }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        Card(
            shape = bubbleShape,
            modifier = Modifier.fillMaxWidth(0.82f)
        ) {
            Column(
                modifier = Modifier
                    .background(containerColor)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = if (message.isMine) "You" else message.senderId.take(8),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (message.messageType != MessageType.TEXT) {
                    Text(text = message.messageType.name, style = MaterialTheme.typography.labelSmall)
                }
                GroupMessageContent(message)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp)),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.Gray
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TransportBadge(message.transportType)
                        if (message.isMine) {
                            GroupDeliveryIndicator(message.deliveryStatus)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupDeliveryIndicator(status: DeliveryStatus) {
    val icon = when (status) {
        DeliveryStatus.PENDING -> Icons.Default.AccessTime
        DeliveryStatus.SENT -> Icons.Default.Check
        DeliveryStatus.DELIVERED,
        DeliveryStatus.READ -> Icons.Default.DoneAll
        DeliveryStatus.FAILED -> Icons.Default.ErrorOutline
    }
    val tint = when (status) {
        DeliveryStatus.READ -> Color(0xFF34B7F1)
        DeliveryStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> Color.Gray
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = status.toLabel(),
            modifier = Modifier.size(14.dp),
            tint = tint
        )
        Text(
            text = status.toLabel(),
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}

@Composable
private fun GroupMessageContent(message: GroupChatUiMessage) {
    val context = LocalContext.current
    when (message.messageType) {
        MessageType.TEXT -> Text(text = message.content)
        MessageType.IMAGE -> {
            AsyncImage(
                model = resolveMediaUri(context, message.content) ?: message.content,
                contentDescription = "Group image message",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .padding(top = 4.dp)
            )
        }
        MessageType.VIDEO -> {
            val mediaUri = remember(message.content) { resolveMediaUri(context, message.content) }
            if (mediaUri != null) {
                AndroidView(
                    factory = {
                        VideoView(it).apply {
                            setVideoURI(mediaUri)
                            setOnPreparedListener { player ->
                                player.isLooping = true
                                start()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .padding(top = 4.dp)
                )
            } else {
                Text(text = "Video message")
            }
        }
        MessageType.AUDIO -> {
            val mediaUri = remember(message.content) { resolveMediaUri(context, message.content) }
            GroupAudioMessagePlayer(context, mediaUri)
        }
        MessageType.FILE -> Text(text = "File message")
    }
}

@Composable
private fun GroupAudioMessagePlayer(context: android.content.Context, mediaUri: Uri?) {
    if (mediaUri == null) {
        Text(text = "Audio message")
        return
    }
    var isPlaying by remember { mutableStateOf(false) }
    val mediaPlayer = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaPlayer.stop() }
            mediaPlayer.release()
        }
    }

    TextButton(onClick = {
        runCatching {
            if (isPlaying) {
                mediaPlayer.pause()
                isPlaying = false
            } else {
                mediaPlayer.reset()
                mediaPlayer.setDataSource(context, mediaUri)
                mediaPlayer.prepare()
                mediaPlayer.start()
                isPlaying = true
            }
        }
    }) {
        Icon(Icons.Default.PlayArrow, contentDescription = "Play audio")
        Text(if (isPlaying) "Pause audio" else "Play audio")
    }
}

@Composable
private fun TransportBadge(transportType: TransportType) {
    Surface(
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = transportType.badgeLabel(),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

private fun DeliveryStatus.toLabel(): String = when (this) {
    DeliveryStatus.PENDING -> "Pending"
    DeliveryStatus.SENT -> "Sent"
    DeliveryStatus.DELIVERED -> "Delivered"
    DeliveryStatus.READ -> "Read"
    DeliveryStatus.FAILED -> "Failed"
}

private fun TransportType.badgeLabel(): String = when (this) {
    TransportType.P2P -> "P2P"
    TransportType.INTERNET -> "Internet"
}

private fun takeReadPermission(context: android.content.Context, uri: Uri) {
    context.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION
    )
}

private fun resolveMediaUri(context: android.content.Context, raw: String): Uri? {
    if (raw.isBlank()) return null
    if (!raw.startsWith("data:")) return runCatching { Uri.parse(raw) }.getOrNull()

    val separator = raw.indexOf(",")
    if (separator <= 0) return null
    val metadata = raw.substring(0, separator)
    val base64Payload = raw.substring(separator + 1)
    val extension = when {
        metadata.contains("image/") -> ".jpg"
        metadata.contains("video/") -> ".mp4"
        metadata.contains("audio/") -> ".mp3"
        else -> ".bin"
    }

    val bytes = runCatching { Base64.decode(base64Payload, Base64.DEFAULT) }.getOrNull() ?: return null
    val file = File(context.cacheDir, "group_media_${raw.hashCode()}$extension")
    if (!file.exists()) {
        runCatching {
            FileOutputStream(file).use { out -> out.write(bytes) }
        }.getOrNull() ?: return null
    }
    return Uri.fromFile(file)
}

