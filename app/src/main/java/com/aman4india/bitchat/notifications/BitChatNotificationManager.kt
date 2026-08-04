package com.aman4india.bitchat.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aman4india.bitchat.MainActivity
import com.aman4india.bitchat.R
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BitChatNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun notifyIncomingP2pPayload(payload: P2pPayloadEnvelope) {
        val title = when (payload.kind) {
            P2pPayloadKind.DIRECT_MESSAGE -> payload.displayName ?: "New message"
            P2pPayloadKind.GROUP_MESSAGE -> payload.displayName ?: "New group message"
            P2pPayloadKind.DIRECT_MEDIA_FILE_META -> payload.displayName ?: "New media message"
            else -> return
        }

        val body = when (payload.kind) {
            P2pPayloadKind.DIRECT_MESSAGE -> previewFor(payload.messageType, payload.content.orEmpty())
            P2pPayloadKind.GROUP_MESSAGE -> previewFor(payload.messageType, payload.content.orEmpty())
            P2pPayloadKind.DIRECT_MEDIA_FILE_META -> "Sent a media file"
            else -> return
        }

        val destination = when (payload.kind) {
            P2pPayloadKind.GROUP_MESSAGE -> payload.groupId?.takeIf { it.isNotBlank() }?.let {
                NotificationDestination.Group(groupId = it)
            }

            P2pPayloadKind.DIRECT_MESSAGE,
            P2pPayloadKind.DIRECT_MEDIA_FILE_META -> payload.senderId.takeIf { it.isNotBlank() }?.let {
                NotificationDestination.Direct(peerId = it)
            }

            else -> null
        }

        postNotification(payload.messageId.hashCode(), title, body, destination)
    }

    fun notifyIncomingFirebaseMessage(message: ChatMessage) {
        val title = if (message.isGroupMessage) "New group message" else "New message"
        val body = previewFor(message.messageType, message.content)
        val destination = if (message.isGroupMessage) {
            message.groupId?.takeIf { it.isNotBlank() }?.let { NotificationDestination.Group(groupId = it) }
        } else {
            message.senderId.takeIf { it.isNotBlank() }?.let { NotificationDestination.Direct(peerId = it) }
        }
        postNotification(message.id.hashCode(), title, body, destination)
    }

    fun hasRuntimePermission(): Boolean {
        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun postNotification(id: Int, title: String, body: String, destination: NotificationDestination?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            when (destination) {
                is NotificationDestination.Direct -> {
                    putExtra(EXTRA_CHAT_TYPE, CHAT_TYPE_DIRECT)
                    putExtra(EXTRA_PEER_ID, destination.peerId)
                }

                is NotificationDestination.Group -> {
                    putExtra(EXTRA_CHAT_TYPE, CHAT_TYPE_GROUP)
                    putExtra(EXTRA_GROUP_ID, destination.groupId)
                }

                null -> Unit
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private fun ensureChannel() {

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = CHANNEL_DESCRIPTION
        }
        manager.createNotificationChannel(channel)
    }

    private fun previewFor(type: MessageType, content: String): String {
        return when (type) {
            MessageType.TEXT -> {
                if (content.startsWith("data:")) "Media message" else content.take(MAX_PREVIEW_CHARS)
            }
            MessageType.IMAGE -> "Photo"
            MessageType.VIDEO -> "Video"
            MessageType.AUDIO -> "Audio"
            MessageType.FILE -> "File"
        }
    }

    companion object {
        const val CHANNEL_ID = "bitchat_messages"
        const val CHANNEL_NAME = "BitChat Messages"
        const val CHANNEL_DESCRIPTION = "Notifications for incoming BitChat messages"
        const val MAX_PREVIEW_CHARS = 120

        const val EXTRA_CHAT_TYPE = "extra_chat_type"
        const val EXTRA_PEER_ID = "extra_peer_id"
        const val EXTRA_GROUP_ID = "extra_group_id"
        const val CHAT_TYPE_DIRECT = "direct"
        const val CHAT_TYPE_GROUP = "group"
    }

    private sealed interface NotificationDestination {
        data class Direct(val peerId: String) : NotificationDestination
        data class Group(val groupId: String) : NotificationDestination
    }
}

