package com.aman4india.bitchat.ui.groupchat

import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.TransportType

data class GroupChatUiMessage(
    val id: String,
    val senderId: String,
    val content: String,
    val messageType: MessageType,
    val deliveryStatus: DeliveryStatus,
    val transportType: TransportType,
    val timestamp: Long,
    val isMine: Boolean
)

data class GroupMemberItem(
    val id: String,
    val name: String,
    val selected: Boolean
)

data class GroupChatState(
    val groupId: String = "",
    val currentInput: String = "",
    val messages: List<GroupChatUiMessage> = emptyList(),
    val members: List<GroupMemberItem> = emptyList(),
    val isReady: Boolean = false,
    val error: String? = null
)

