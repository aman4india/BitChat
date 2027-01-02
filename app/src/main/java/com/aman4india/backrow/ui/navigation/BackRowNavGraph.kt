@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.aman4india.backrow.ui.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.aman4india.backrow.ui.chat.ChatScreen
import com.aman4india.backrow.ui.classes.ClassInfoScreen
import com.aman4india.backrow.ui.classes.ClassesScreen
import com.aman4india.backrow.ui.chatlist.ChatListScreen
import com.aman4india.backrow.ui.components.LocalScreenTransitionScope
import com.aman4india.backrow.ui.components.LocalSharedTransitionScope
import com.aman4india.backrow.ui.friend.AddFriendScreen
import com.aman4india.backrow.ui.groupchat.GroupChatScreen
import com.aman4india.backrow.ui.profile.ProfileScreen
import com.aman4india.backrow.ui.settings.SettingsScreen
import com.aman4india.backrow.ui.status.StatusScreen
import com.aman4india.backrow.ui.terms.TermsScreen
import com.aman4india.backrow.ui.terms.TermsViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import com.aman4india.backrow.ui.users.UsersPresenceScreen

private const val SCREEN_MS = 340

@Composable
fun BackRowNavGraph(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
    pendingRoute: String? = null,
    onPendingRouteConsumed: () -> Unit = {}
) {
    fun openConversation(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
            popUpTo(Screen.ChatList.route) { inclusive = false }
        }
    }
    val back: () -> Unit = { navController.popBackStack() }

    SharedTransitionLayout(modifier) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                // Going deeper moves in from the right; going back reverses it.
                enterTransition = { slideInHorizontally(tween(SCREEN_MS, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(SCREEN_MS)) },
                exitTransition = { slideOutHorizontally(tween(SCREEN_MS, easing = FastOutSlowInEasing)) { -it / 8 } + fadeOut(tween(SCREEN_MS)) },
                popEnterTransition = { slideInHorizontally(tween(SCREEN_MS, easing = FastOutSlowInEasing)) { -it / 8 } + fadeIn(tween(SCREEN_MS)) },
                popExitTransition = { slideOutHorizontally(tween(SCREEN_MS, easing = FastOutSlowInEasing)) { it / 4 } + fadeOut(tween(SCREEN_MS)) }
            ) {
                screen(Screen.Terms.route) {
                    val viewModel: TermsViewModel = hiltViewModel()
                    TermsScreen(onAccept = {
                        viewModel.accept { hasProfile ->
                            navController.navigate(if (hasProfile) Screen.ChatList.route else Screen.Profile.route) {
                                popUpTo(Screen.Terms.route) { inclusive = true }
                            }
                        }
                    })
                }
                screen(Screen.ReadTerms.route) { TermsScreen(onBack = back) }
                screen(Screen.Profile.route) {
                    ProfileScreen(
                        onProfileSaved = {
                            navController.navigate(Screen.ChatList.route) {
                                popUpTo(Screen.Profile.route) { inclusive = true }
                            }
                        }
                    )
                }
                screen(Screen.ChatList.route) {
                    ChatListScreen(
                        onOpenPeerChat = { openConversation(Screen.Chat.createRoute(it)) },
                        onOpenGroupChat = { openConversation(Screen.GroupChat.createRoute(it)) },
                        onOpenUsers = { navController.navigate(Screen.UsersPresence.route) { launchSingleTop = true } },
                        onAddFriend = { navController.navigate(Screen.AddFriend.createRoute()) { launchSingleTop = true } },
                        onOpenClasses = { navController.navigate(Screen.Classes.createRoute()) { launchSingleTop = true } },
                        onOpenSettings = { navController.navigate(Screen.Settings.route) { launchSingleTop = true } },
                        onOpenStatus = { navController.navigate(Screen.Status.route) { launchSingleTop = true } }
                    )
                }
                screen(Screen.Chat.route) { ChatScreen(onBack = back) }
                screen(Screen.GroupChat.route) { entry ->
                    GroupChatScreen(
                        onBack = back,
                        onOpenClassInfo = {
                            val groupId = entry.arguments?.getString("groupId").orEmpty()
                            navController.navigate(Screen.ClassInfo.createRoute(groupId)) { launchSingleTop = true }
                        }
                    )
                }
                screen(Screen.ClassInfo.route) { ClassInfoScreen(onBack = back) }
                screen(Screen.Classes.route) {
                    ClassesScreen(
                        onBack = back,
                        onDone = { groupId -> if (groupId != null) openConversation(Screen.GroupChat.createRoute(groupId)) else back() }
                    )
                }
                screen(Screen.Settings.route) { 
                    SettingsScreen(
                        onBack = back,
                        onOpenTerms = { navController.navigate(Screen.ReadTerms.route) { launchSingleTop = true } }
                    )
                }
                screen(Screen.UsersPresence.route) {
                    UsersPresenceScreen(
                        onBack = back,
                        onAddFriend = { navController.navigate(Screen.AddFriend.createRoute()) { launchSingleTop = true } },
                        onOpenChat = { openConversation(Screen.Chat.createRoute(it)) }
                    )
                }
                screen(Screen.AddFriend.route) {
                    AddFriendScreen(onBack = back, onOpenChat = { openConversation(Screen.Chat.createRoute(it)) })
                }
                screen(Screen.Status.route) { StatusScreen(onBack = back) }
            }
        }
    }

    // Runs after the NavHost above has set its graph.
    val current = navController.currentBackStackEntryAsState().value?.destination?.route
    // Waits until the terms are accepted and there is a profile.
    val canOpen = current != null && current != Screen.Terms.route && current != Screen.Profile.route
    LaunchedEffect(pendingRoute, canOpen) {
        if (pendingRoute.isNullOrBlank() || !canOpen) return@LaunchedEffect
        openConversation(pendingRoute)
        onPendingRouteConsumed()
    }
}

private fun NavGraphBuilder.screen(
    route: String,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) = composable(route) { entry ->
    CompositionLocalProvider(LocalScreenTransitionScope provides this) { content(entry) }
}
