package com.aman4india.bitchat

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.aman4india.bitchat.background.ConnectionKeeper
import com.aman4india.bitchat.notifications.BitChatNotificationManager
import com.aman4india.bitchat.ui.navigation.AppStartViewModel
import com.aman4india.bitchat.ui.navigation.BitChatNavGraph
import com.aman4india.bitchat.ui.navigation.Screen
import com.aman4india.bitchat.ui.theme.BitChatTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var connectionKeeper: ConnectionKeeper

    private val pendingRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After a rotation the intent is still the one that started us, and was already handled.
        if (savedInstanceState == null) pendingRoute.value = extractRouteFromIntent(intent)
        // Every screen has a deep blue header, so status bar icons are always light.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            BitChatTheme {
                val startViewModel: AppStartViewModel = hiltViewModel()
                val startState by startViewModel.state.collectAsStateWithLifecycle()
                val targetRoute by pendingRoute.collectAsStateWithLifecycle()

                // Reading the profile takes a moment; the window already shows the header colour.
                if (startState.isLoading) return@BitChatTheme

                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    BitChatNavGraph(
                        navController = rememberNavController(),
                        startDestination = startState.startDestination,
                        // Without a profile there is no conversation to open.
                        pendingRoute = targetRoute.takeIf { startState.startDestination == Screen.ChatList.route },
                        onPendingRouteConsumed = { pendingRoute.value = null }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        connectionKeeper.onScreen(true)
    }

    override fun onStop() {
        connectionKeeper.onScreen(false)
        super.onStop()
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
