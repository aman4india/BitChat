package com.aman4india.bitchat.ui.conversation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.ui.components.arrivalSpring

@Composable
fun Composer(
    input: String,
    enabled: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: (Uri, MessageType) -> Unit,
    modifier: Modifier = Modifier
) {
    var attachmentsOpen by rememberSaveable { mutableStateOf(false) }
    val attach: (Uri, MessageType) -> Unit = { uri, type ->
        attachmentsOpen = false
        onAttach(uri, type)
    }

    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AnimatedVisibility(
            visible = attachmentsOpen,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
        ) {
            AttachmentTray(attach)
        }

        Row(
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val turn by animateFloatAsState(if (attachmentsOpen) 45f else 0f, arrivalSpring(), label = "attach turn")
            IconButton(
                onClick = { attachmentsOpen = !attachmentsOpen },
                enabled = enabled,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = if (attachmentsOpen) "Close attachments" else "Attach",
                    modifier = Modifier
                        .size(28.dp)
                        .rotate(turn)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (input.isEmpty()) {
                    Text(
                        "Message",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = onInputChange,
                    enabled = enabled,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Message" }
                        .onPreviewKeyEvent { event ->
                            // Enter sends from a physical keyboard; Shift+Enter starts a new line.
                            val isEnter = event.key == Key.Enter && !event.isShiftPressed
                            if (isEnter && event.type == KeyEventType.KeyDown) onSend()
                            isEnter
                        }
                )
            }

            val canSend = enabled && input.isNotBlank()
            val scale by animateFloatAsState(if (canSend) 1f else 0.84f, arrivalSpring(), label = "send scale")
            val container by animateColorAsState(
                if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                label = "send colour"
            )
            val content by animateColorAsState(
                if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "send icon colour"
            )
            IconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(48.dp)
                    .scale(scale)
                    .background(container, CircleShape)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = content)
            }
        }
    }
}

@Composable
private fun AttachmentTray(onAttach: (Uri, MessageType) -> Unit) {
    val photo = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let { uri -> onAttach(uri, MessageType.IMAGE) } }
    val video = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let { uri -> onAttach(uri, MessageType.VIDEO) } }
    val audio = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> onAttach(uri, MessageType.AUDIO) } }
    val file = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> onAttach(uri, MessageType.FILE) } }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        AttachmentOption("Photo", Icons.Rounded.Image) { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        AttachmentOption("Video", Icons.Rounded.Videocam) { video.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }
        AttachmentOption("Audio", Icons.Rounded.AudioFile) { audio.launch(arrayOf("audio/*")) }
        AttachmentOption("File", Icons.Rounded.Description) { file.launch(arrayOf("*/*")) }
    }
}

@Composable
private fun AttachmentOption(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
