package com.aman4india.bitchat.ui.users

data class UserPresenceItem(
    val id: String,
    val name: String,
    val about: String,
    val isOnline: Boolean
)

data class UsersPresenceState(
    val onlineUsers: List<UserPresenceItem> = emptyList(),
    val offlineUsers: List<UserPresenceItem> = emptyList(),
    val isLoading: Boolean = true
)

