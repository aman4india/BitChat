package com.aman4india.bitchat.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.aman4india.bitchat.ui.chat.ChatScreen
import com.aman4india.bitchat.ui.chatlist.ChatListScreen
import com.aman4india.bitchat.ui.groupchat.GroupChatScreen
import com.aman4india.bitchat.ui.profile.ProfileScreen
import com.aman4india.bitchat.ui.settings.SettingsScreen
import com.aman4india.bitchat.ui.status.StatusScreen
import com.aman4india.bitchat.ui.users.UsersPresenceScreen

@Composable
fun BitChatNavGraph(
    navController: NavHostController,
    startDestination: String,
    pendingRoute: String? = null,
    onPendingRouteConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    LaunchedEffect(pendingRoute) {
        if (pendingRoute.isNullOrBlank()) return@LaunchedEffect
        navController.navigate(pendingRoute) {
            launchSingleTop = true
            popUpTo(Screen.ChatList.route) { inclusive = false }
        }
        onPendingRouteConsumed()
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier
    ) {
        composable(Screen.Profile.route) {
            ProfileScreen(
                onProfileSaved = {
                    navController.navigate(Screen.ChatList.route) {
                        popUpTo(Screen.Profile.route) { inclusive = true }
                    }
                }
            )
        }
        composable(Screen.ChatList.route) {
            ChatListScreen(
                onOpenPeerChat = { peerId ->
                    navController.navigate(Screen.Chat.createRoute(peerId)) {
                        launchSingleTop = true
                        popUpTo(Screen.ChatList.route) { inclusive = false }
                    }
                },
                onOpenGroupChat = { groupId ->
                    navController.navigate(Screen.GroupChat.createRoute(groupId)) {
                        launchSingleTop = true
                        popUpTo(Screen.ChatList.route) { inclusive = false }
                    }
                },
                onOpenUsers = {
                    navController.navigate(Screen.UsersPresence.route)
                },
                onOpenSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onOpenStatus = {
                    navController.navigate(Screen.Status.route)
                }
            )
        }
        composable(Screen.Chat.route) { backStackEntry ->
            val peerId = backStackEntry.arguments?.getString("peerId")
            if (peerId != null) {
                ChatScreen(onBack = { navController.popBackStack() })
            }
        }
        composable(Screen.GroupChat.route) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId")
            if (groupId != null) {
                GroupChatScreen(onBack = { navController.popBackStack() })
            }
        }
        composable(Screen.Settings.route) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
        composable(Screen.UsersPresence.route) {
            UsersPresenceScreen(onBack = { navController.popBackStack() })
        }
        composable(Screen.Status.route) {
            StatusScreen(onBack = { navController.popBackStack() })
        }
    }
}

