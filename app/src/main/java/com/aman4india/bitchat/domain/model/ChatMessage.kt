package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MessageType {
    TEXT, IMAGE, AUDIO, VIDEO, FILE
}

enum class DeliveryStatus {
    PENDING, SENT, DELIVERED, READ, FAILED
}

enum class TransportType {
    P2P, INTERNET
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
