package com.aman4india.bitchat.ui.chatlist

data class PeerListItem(
    val id: String,
    val name: String,
    val about: String,
    val profilePictureUri: String? = null,
    val lastMessage: String = "",
    val lastMessageTime: Long = 0L,
    val lastSeen: Long = 0L
)

data class GroupListItem(
    val id: String,
    val name: String,
    val memberCount: Int
)

data class ChatListState(
    val peers: List<PeerListItem> = emptyList(),
    val groups: List<GroupListItem> = emptyList(),
    val isLoading: Boolean = true,
    val localUserId: String = "",
    val nearbyPermissionsGranted: Boolean = false,
    val error: String? = null
)

