package com.aman4india.bitchat.ui.users

import com.aman4india.bitchat.ui.conversation.LinkState

data class UserPresenceItem(
    val id: String,
    val name: String,
    val about: String,
    val link: LinkState,
    val lastSeen: Long,
    /** Known from their own link rather than from a group. */
    val isFriend: Boolean = false
)

data class UsersPresenceState(
    val inRange: List<UserPresenceItem> = emptyList(),
    val outOfRange: List<UserPresenceItem> = emptyList(),
    val blocked: List<UserPresenceItem> = emptyList(),
    val isLoading: Boolean = true
)
