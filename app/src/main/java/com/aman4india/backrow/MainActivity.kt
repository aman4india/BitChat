package com.aman4india.backrow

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
import com.aman4india.backrow.background.ConnectionKeeper
import com.aman4india.backrow.notifications.BackRowNotificationManager
import com.aman4india.backrow.ui.navigation.AppStartViewModel
import com.aman4india.backrow.ui.navigation.BackRowNavGraph
import com.aman4india.backrow.ui.navigation.Screen
import com.aman4india.backrow.ui.theme.BackRowTheme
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
            BackRowTheme {
                val startViewModel: AppStartViewModel = hiltViewModel()
                val startState by startViewModel.state.collectAsStateWithLifecycle()
                val targetRoute by pendingRoute.collectAsStateWithLifecycle()

                // Reading the profile takes a moment; the window already shows the header colour.
                if (startState.isLoading) return@BackRowTheme

                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    BackRowNavGraph(
                        navController = rememberNavController(),
                        startDestination = startState.startDestination,
                        pendingRoute = targetRoute,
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
        if (intent?.action == Intent.ACTION_VIEW) {
            val link = intent.dataString ?: return null
            return if (intent.data?.host == "class") Screen.Classes.createRoute(link) else Screen.AddFriend.createRoute(link)
        }
        val routeType = intent?.getStringExtra(BackRowNotificationManager.EXTRA_CHAT_TYPE) ?: return null
        return when (routeType) {
            BackRowNotificationManager.CHAT_TYPE_DIRECT -> {
                val peerId = intent.getStringExtra(BackRowNotificationManager.EXTRA_PEER_ID).orEmpty()
                if (peerId.isBlank()) null else Screen.Chat.createRoute(peerId)
            }

            BackRowNotificationManager.CHAT_TYPE_GROUP -> {
                val groupId = intent.getStringExtra(BackRowNotificationManager.EXTRA_GROUP_ID).orEmpty()
                if (groupId.isBlank()) null else Screen.GroupChat.createRoute(groupId)
            }

            else -> null
        }
    }
}
