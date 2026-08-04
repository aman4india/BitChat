package com.aman4india.bitchat.ui.navigation

sealed class Screen(val route: String) {
    object Profile : Screen("profile")
    object ChatList : Screen("chat_list")
    object Chat : Screen("chat/{peerId}") {
        fun createRoute(peerId: String) = "chat/$peerId"
    }
    object GroupChat : Screen("group_chat/{groupId}") {
        fun createRoute(groupId: String) = "group_chat/$groupId"
    }
    object UsersPresence : Screen("users_presence")
    object Settings : Screen("settings")
    object Status : Screen("status")
}
