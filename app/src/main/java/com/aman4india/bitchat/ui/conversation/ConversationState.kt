package com.aman4india.bitchat.ui.conversation

import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.P2pConnectionState

/** Shared by direct and group chats. */
data class ConversationState(
    val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val link: LinkState = LinkState.OUT_OF_RANGE,
    val isGroup: Boolean = false,
    /** Whether texts can reach the other side over the internet when they are out of range. */
    val canUseInternet: Boolean = false,
    /** Whether people nearby can carry texts to them, which takes their key. */
    val canUseBridge: Boolean = false,
    /** Null until loaded, so an empty chat can be told apart from one still loading. */
    val messages: List<MessageItem>? = null,
    val input: String = "",
    val isReady: Boolean = false,
    /** Set when the conversation can't be opened at all. */
    val blockedReason: String? = null,
    /** Whether there is someone to remove or block. Not before we know who they really are. */
    val canManage: Boolean = false
)

data class MessageItem(
    val id: String,
    val senderId: String,
    /** Null for your own messages and in direct chats, where the header already names them. */
    val senderName: String?,
    val content: String,
    val type: MessageType,
    val status: DeliveryStatus,
    val timestamp: Long,
    val isMine: Boolean
)

enum class LinkState { OUT_OF_RANGE, IN_RANGE, CONNECTING, CONNECTED }

fun P2pConnectionState.linkTo(peer: User?): LinkState = when (val endpointId = peer?.endpointId) {
    null -> LinkState.OUT_OF_RANGE
    in connectedPeerIds -> LinkState.CONNECTED
    in connectingPeerIds -> LinkState.CONNECTING
    else -> LinkState.IN_RANGE
}

fun ChatMessage.toItem(localUserId: String, senderName: String? = null) = MessageItem(
    id = id,
    senderId = senderId,
    senderName = senderName.takeIf { senderId != localUserId },
    content = content,
    type = messageType,
    status = deliveryStatus,
    timestamp = timestamp,
    isMine = senderId == localUserId
)

const val MAX_MESSAGE_LENGTH = 4_000
