package com.aman4india.bitchat

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.navigation.compose.rememberNavController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.bitchat.notifications.BitChatNotificationManager
import com.aman4india.bitchat.ui.navigation.AppStartViewModel
import com.aman4india.bitchat.ui.navigation.BitChatNavGraph
import com.aman4india.bitchat.ui.navigation.Screen
import com.aman4india.bitchat.ui.theme.BitChatTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val pendingRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingRoute.value = extractRouteFromIntent(intent)
        enableEdgeToEdge()
        setContent {
            BitChatTheme {
                val startViewModel: AppStartViewModel = hiltViewModel()
                val startState by startViewModel.state.collectAsStateWithLifecycle()
                val targetRoute by pendingRoute.collectAsStateWithLifecycle()

                if (startState.isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    return@BitChatTheme
                }

                val navController = rememberNavController()
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    BitChatNavGraph(
                        navController = navController,
                        startDestination = startState.startDestination,
                        pendingRoute = targetRoute,
                        onPendingRouteConsumed = {
                            pendingRoute.update { null }
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRoute.value = extractRouteFromIntent(intent)
    }

    private fun extractRouteFromIntent(intent: Intent?): String? {
        val routeType = intent?.getStringExtra(BitChatNotificationManager.EXTRA_CHAT_TYPE) ?: return null
        return when (routeType) {
            BitChatNotificationManager.CHAT_TYPE_DIRECT -> {
                val peerId = intent.getStringExtra(BitChatNotificationManager.EXTRA_PEER_ID).orEmpty()
                if (peerId.isBlank()) null else Screen.Chat.createRoute(peerId)
            }

            BitChatNotificationManager.CHAT_TYPE_GROUP -> {
                val groupId = intent.getStringExtra(BitChatNotificationManager.EXTRA_GROUP_ID).orEmpty()
                if (groupId.isBlank()) null else Screen.GroupChat.createRoute(groupId)
            }

            else -> null
        }
    }
}
