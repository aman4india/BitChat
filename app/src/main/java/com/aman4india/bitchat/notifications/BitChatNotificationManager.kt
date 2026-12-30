package com.aman4india.bitchat.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aman4india.bitchat.MainActivity
import com.aman4india.bitchat.R
import com.aman4india.bitchat.core.permissions.hasPermission
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BitChatNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /** The conversation on screen. Its messages don't need a notification. */
    @Volatile
    private var openConversationId: String? = null

    fun onConversationOpened(conversationId: String) {
        openConversationId = conversationId
        dismiss(conversationId)
    }

    fun dismiss(conversationId: String) = NotificationManagerCompat.from(context).cancel(conversationId.hashCode())

    fun onConversationClosed(conversationId: String) {
        if (openConversationId == conversationId) openConversationId = null
    }

    fun notifyIncoming(conversationId: String, isGroup: Boolean, title: String, body: String) {
        if (conversationId == openConversationId) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            return
        }

        ensureChannel()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (isGroup) {
                putExtra(EXTRA_CHAT_TYPE, CHAT_TYPE_GROUP)
                putExtra(EXTRA_GROUP_ID, conversationId)
            } else {
                putExtra(EXTRA_CHAT_TYPE, CHAT_TYPE_DIRECT)
                putExtra(EXTRA_PEER_ID, conversationId)
            }
        }
        val id = conversationId.hashCode()
        val text = body.take(MAX_PREVIEW_CHARS)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    id,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notifications were turned off", e)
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

    companion object {
        private const val TAG = "BitChatNotifications"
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
}
