package com.aman4india.bitchat.background

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.aman4india.bitchat.core.logging.P2pTraceLogger
import com.aman4india.bitchat.core.permissions.NearbyPermissions
import com.aman4india.bitchat.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.bitchat.domain.model.DiscoveryProfile
import com.aman4india.bitchat.domain.model.DiscoveryProfileCodec
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.InternetRelay
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps every connection up for as long as BitChat is on screen or [BackgroundService] runs. */
@Singleton
class ConnectionKeeper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: BackgroundSettings,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val radio: P2pConnectionManager,
    private val internetRelay: InternetRelay
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            P2pTraceLogger.warn("connection_keeper_error", "", error)
        }
    )
    private val onScreen = MutableStateFlow(false)
    private val serviceRunning = MutableStateFlow(false)
    private val nearbyAllowed = MutableStateFlow(false)

    /** Choosing a photo or answering a permission question also hides the app for a moment. */
    internal var graceMs = 60_000L

    @Volatile
    private var leftScreenAt = 0L
    private var isUp = false
    private var advertisedName: String? = null

    init {
        scope.launch {
            combine(onScreen, serviceRunning) { screen, service -> screen || service }
                .distinctUntilChanged()
                .collectLatest { wanted ->
                    if (wanted) {
                        keepUp()
                    } else if (isUp) {
                        delay(leftScreenAt + graceMs - SystemClock.elapsedRealtime())
                        takeDown()
                    }
                }
        }
        scope.launch {
            // Android only lets a service like this start while the app is on screen, so do it then.
            combine(onScreen, settings.enabled, me().map { it.id }.distinctUntilChanged()) { screen, enabled, _ ->
                screen && enabled
            }.distinctUntilChanged().collect { if (it) BackgroundService.start(context) }
        }
    }

    fun onScreen(visible: Boolean) {
        if (!visible) leftScreenAt = SystemClock.elapsedRealtime()
        checkPermissions()
        onScreen.value = visible
    }

    fun onServiceRunning(running: Boolean) {
        checkPermissions()
        serviceRunning.value = running
    }

    fun checkPermissions() {
        nearbyAllowed.value = NearbyPermissions.granted(context)
    }

    suspend fun hasProfile(): Boolean = userRepository.getLocalUser() != null

    fun scanAgain() {
        scope.launch { startRadio(endpointName(me().first())) }
    }

    /** Revives whatever died quietly, for example while the phone was asleep. */
    suspend fun refresh() {
        checkPermissions()
        val state = radio.connectionState.value
        if (nearbyAllowed.value && (!state.isAdvertising || !state.isDiscovering)) {
            userRepository.getLocalUser()?.let { startRadio(endpointName(it)) }
        }
        internetRelay.refresh()
    }

    private suspend fun keepUp(): Unit = coroutineScope {
        isUp = true
        launch { me().map { it.id }.distinctUntilChanged().collect { messageRepository.startSync(it) } }
        launch {
            // Also re-advertises when the profile is edited, so others see the new name.
            combine(me().map(::endpointName).distinctUntilChanged(), nearbyAllowed, ::Pair).collect { (name, allowed) ->
                val state = radio.connectionState.value
                val isRunning = name == advertisedName && state.isAdvertising && state.isDiscovering
                if (allowed && !isRunning) startRadio(name)
            }
        }
        launch {
            bluetoothTurnedOn().collect {
                if (!nearbyAllowed.value) return@collect
                // Nearby doesn't notice that everything it had going stopped with Bluetooth.
                radio.stopAll()
                startRadio(endpointName(me().first()))
            }
        }
        launch { networkFound().collect { internetRelay.refresh() } }
        launch {
            while (true) {
                delay(CHECK_INTERVAL_MS)
                refresh()
            }
        }
    }

    private suspend fun takeDown() {
        messageRepository.stopSync()
        radio.stopAll()
        advertisedName = null
        isUp = false
    }

    private fun startRadio(name: String) {
        advertisedName = name
        radio.startAdvertising(name)
        radio.startDiscovery()
    }

    private fun me(): Flow<User> = userRepository.observeLocalUser().filterNotNull()

    private fun endpointName(user: User): String = DiscoveryProfileCodec.encode(
        if (user.shareProfileDuringDiscovery) {
            DiscoveryProfile(name = user.name, age = user.age, about = user.about, userId = user.id)
        } else {
            DiscoveryProfile(name = DEFAULT_DISPLAY_NAME, age = null, about = null)
        }
    )

    private fun bluetoothTurnedOn(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_ON) trySend(Unit)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        awaitClose { context.unregisterReceiver(receiver) }
    }

    /** Fires when the phone gets online or moves between Wi-Fi and mobile data. */
    private fun networkFound(): Flow<Unit> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 5 * 60_000L
    }
}
