package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MessageType {
    TEXT, IMAGE, AUDIO, VIDEO, FILE
}

enum class DeliveryStatus {
    PENDING, SENT, DELIVERED, READ, FAILED
}

/**
 * Receipts can arrive out of order (a "read" before the "delivered", or either before the sender
 * has recorded "sent"), so a message may only ever move forward through its lifecycle.
 */
fun DeliveryStatus.canAdvanceTo(next: DeliveryStatus): Boolean = when (next) {
    DeliveryStatus.PENDING -> false
    DeliveryStatus.SENT -> this == DeliveryStatus.PENDING || this == DeliveryStatus.FAILED
    DeliveryStatus.DELIVERED -> this != DeliveryStatus.DELIVERED && this != DeliveryStatus.READ
    DeliveryStatus.READ -> this != DeliveryStatus.READ
    DeliveryStatus.FAILED -> this == DeliveryStatus.PENDING
}

enum class TransportType {
    P2P, INTERNET,
    /** Carried by phones in between. */
    BRIDGE
}

@Entity(tableName = "messages")
data class ChatMessage(
    @PrimaryKey val id: String,
    val senderId: String,
    val receiverId: String,
    val content: String, // Text message or file path/URI
    val timestamp: Long = System.currentTimeMillis(),
    val messageType: MessageType = MessageType.TEXT,
    val deliveryStatus: DeliveryStatus = DeliveryStatus.PENDING,
    val transportType: TransportType = TransportType.P2P,
    val isGroupMessage: Boolean = false,
    val groupId: String? = null
)

/** Text shown for a message in the chat list and in notifications. */
fun messagePreview(type: MessageType, content: String): String = when (type) {
    MessageType.TEXT -> content
    MessageType.IMAGE -> "Photo"
    MessageType.VIDEO -> "Video"
    MessageType.AUDIO -> "Audio"
    MessageType.FILE -> "File"
}
