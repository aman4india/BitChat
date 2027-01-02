package com.aman4india.backrow.ui.navigation

import android.net.Uri

sealed class Screen(val route: String) {
    /** Asks for agreement before anything else. */
    object Terms : Screen("terms")
    object ReadTerms : Screen("read_terms")
    object Profile : Screen("profile")
    object ChatList : Screen("chat_list")
    object Chat : Screen("chat/{peerId}") {
        fun createRoute(peerId: String) = "chat/${Uri.encode(peerId)}"
    }
    object GroupChat : Screen("group_chat/{groupId}") {
        fun createRoute(groupId: String) = "group_chat/${Uri.encode(groupId)}"
    }
    object UsersPresence : Screen("users_presence")
    object AddFriend : Screen("add_friend?link={link}") {
        fun createRoute(link: String = "") = "add_friend?link=${Uri.encode(link)}"
    }
    object Classes : Screen("classes?link={link}") {
        fun createRoute(link: String = "") = "classes?link=${Uri.encode(link)}"
    }
    object ClassInfo : Screen("class_info/{groupId}") {
        fun createRoute(groupId: String) = "class_info/${Uri.encode(groupId)}"
    }
    object Settings : Screen("settings")
    object Status : Screen("status")
}
