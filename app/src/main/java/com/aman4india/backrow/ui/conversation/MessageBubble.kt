package com.aman4india.backrow.ui.conversation

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.ui.components.arrivalSpring
import com.aman4india.backrow.ui.components.formatTime
import com.aman4india.backrow.ui.theme.backRow

/**
 * @param startsRun the first of several messages in a row from the same person
 * @param animateArrival true for messages that arrive while the chat is open
 */
@Composable
fun MessageBubble(
    message: MessageItem,
    startsRun: Boolean,
    endsRun: Boolean,
    animateArrival: Boolean,
    onRetry: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier,
    waitingNote: String? = null
) {
    val colors = MaterialTheme.backRow
    val arrival = remember { Animatable(if (animateArrival) 0f else 1f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, arrivalSpring()) }

    val tail = if (endsRun) 5.dp else 20.dp
    val shape = if (message.isMine) {
        RoundedCornerShape(20.dp, 20.dp, tail, 20.dp)
    } else {
        RoundedCornerShape(20.dp, 20.dp, 20.dp, tail)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (startsRun) 12.dp else 3.dp)
            .graphicsLayer {
                // Grows out of the side it was sent from.
                transformOrigin = TransformOrigin(if (message.isMine) 1f else 0f, 1f)
                scaleX = 0.6f + 0.4f * arrival.value
                scaleY = 0.6f + 0.4f * arrival.value
                alpha = arrival.value.coerceIn(0f, 1f)
            },
        horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start
    ) {
        if (startsRun && message.senderName != null) {
            Text(
                message.senderName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, bottom = 3.dp)
            )
        }
        val background = if (message.isMine) colors.myBubble else colors.theirBubble
        val foreground = if (message.isMine) colors.onMyBubble else colors.onTheirBubble
        var menuOpen by remember { mutableStateOf(false) }
        // Your own photos and files have nothing to copy or report.
        val openMenu = { menuOpen = true }.takeIf { !message.isMine || message.type == MessageType.TEXT }
        CompositionLocalProvider(LocalContentColor provides foreground, LocalLongPress provides openMenu) {
            Column(
                modifier = Modifier
                    .widthIn(max = 304.dp)
                    .clip(shape)
                    .background(background)
                    .then(if (openMenu != null) Modifier.longPress(openMenu) else Modifier)
            ) {
                if (message.type == MessageType.TEXT) {
                    Text(
                        message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp)
                    )
                } else {
                    MediaContent(message.content, message.type, Modifier.padding(6.dp))
                }
                MessageMeta(message, Modifier.align(Alignment.End))
                MessageMenu(message, menuOpen, onReport, onDismiss = { menuOpen = false })
            }
        }
        AnimatedVisibility(waitingNote != null) {
            // Keeps its last text while it animates away.
            var note by remember { mutableStateOf("") }
            if (waitingNote != null) note = waitingNote
            Text(
                note,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
        AnimatedVisibility(message.isMine && message.status == DeliveryStatus.FAILED) {
            Text(
                "Not sent. Tap to try again.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            )
        }
    }
}

/** Opens the message's menu. Photos and files take touches themselves, so they use it too. */
internal val LocalLongPress = compositionLocalOf<(() -> Unit)?> { null }

private fun Modifier.longPress(onLongPress: () -> Unit) = this
    .pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) }
    .semantics {
        onLongClick("Message options") {
            onLongPress()
            true
        }
    }

@Composable
private fun MessageMenu(message: MessageItem, open: Boolean, onReport: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        if (message.type == MessageType.TEXT) {
            DropdownMenuItem(
                text = { Text("Copy") },
                onClick = {
                    onDismiss()
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Message", message.content))
                }
            )
        }
        if (!message.isMine) {
            DropdownMenuItem(
                text = { Text("Report") },
                onClick = {
                    onDismiss()
                    onReport()
                }
            )
        }
    }
}

@Composable
private fun MessageMeta(message: MessageItem, modifier: Modifier) {
    val context = LocalContext.current
    Row(
        modifier = modifier.padding(start = 14.dp, end = 12.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            formatTime(context, message.timestamp),
            style = MaterialTheme.typography.labelSmall,
            color = LocalContentColor.current.copy(alpha = 0.78f)
        )
        if (message.isMine) DeliveryMark(message.status)
    }
}

/** Each step of a message's journey replaces the last with a small pop. */
@Composable
fun DeliveryMark(status: DeliveryStatus, modifier: Modifier = Modifier) {
    val live = MaterialTheme.backRow.live
    val base = LocalContentColor.current.copy(alpha = 0.78f)
    val tint by animateColorAsState(if (status == DeliveryStatus.READ) live else base, label = "delivery tint")
    AnimatedContent(
        // Delivered and read share an icon; only the colour changes between them.
        targetState = when (status) {
            DeliveryStatus.PENDING -> Icons.Rounded.Schedule
            DeliveryStatus.SENT -> Icons.Rounded.Check
            DeliveryStatus.DELIVERED, DeliveryStatus.READ -> Icons.Rounded.DoneAll
            DeliveryStatus.FAILED -> Icons.Rounded.ErrorOutline
        },
        transitionSpec = { (scaleIn(arrivalSpring()) + fadeIn()) togetherWith fadeOut() },
        label = "delivery",
        modifier = modifier
    ) { icon ->
        Icon(icon, contentDescription = status.label, tint = tint, modifier = Modifier.size(16.dp))
    }
}

private val DeliveryStatus.label: String
    get() = when (this) {
        DeliveryStatus.PENDING -> "Waiting to send"
        DeliveryStatus.SENT -> "Sent"
        DeliveryStatus.DELIVERED -> "Delivered"
        DeliveryStatus.READ -> "Read"
        DeliveryStatus.FAILED -> "Not sent"
    }
