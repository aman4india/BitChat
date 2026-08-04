package com.aman4india.bitchat.ui.chat

import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.TransportType

data class ChatUiMessage(
    val id: String,
    val content: String,
    val messageType: MessageType,
    val deliveryStatus: DeliveryStatus,
    val transportType: TransportType,
    val timestamp: Long,
    val isMine: Boolean
)

data class ChatState(
    val peerId: String = "",
    val peerDisplayName: String = "Peer",
    val currentInput: String = "",
    val messages: List<ChatUiMessage> = emptyList(),
    val isReady: Boolean = false,
    val error: String? = null
)

