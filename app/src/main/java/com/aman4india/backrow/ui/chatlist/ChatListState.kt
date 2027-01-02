package com.aman4india.backrow.ui.chatlist

import com.aman4india.backrow.domain.model.DeliveryStatus

data class ConversationItem(
    val id: String,
    val name: String,
    val isGroup: Boolean,
    val preview: String,
    val time: Long = 0L,
    val unreadCount: Int = 0,
    val isInRange: Boolean = false,
    val isConnected: Boolean = false,
    /** Delivery of the latest message when it's yours, else null. */
    val sentStatus: DeliveryStatus? = null
)

data class PersonItem(
    val id: String,
    val name: String,
    val about: String,
    val isInRange: Boolean,
    val isConnected: Boolean
)

/** [canWaitAnywhere] is false when only the code was typed, which takes a classmate nearby. */
data class JoiningItem(val code: String, val name: String, val canWaitAnywhere: Boolean)

data class ChatListState(
    val conversations: List<ConversationItem> = emptyList(),
    /** Classes waiting for a classmate to let us in. */
    val joining: List<JoiningItem> = emptyList(),
    val people: List<PersonItem> = emptyList(),
    val yourName: String = "",
    val yourPhotoUri: String? = null,
    val isScanning: Boolean = false,
    val isLoading: Boolean = true,
    val permissionsGranted: Boolean = true,
    val radioError: String? = null
)
