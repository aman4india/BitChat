package com.aman4india.backrow.background

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.aman4india.backrow.MainActivity
import com.aman4india.backrow.R
import com.aman4india.backrow.domain.repository.InternetRelay
import com.aman4india.backrow.domain.repository.InternetRelayState
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.P2pConnectionState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Holds BackRow's connections open while the app is closed, and says so in a permanent notification. */
@AndroidEntryPoint
class BackgroundService : LifecycleService() {
    @Inject lateinit var keeper: ConnectionKeeper
    @Inject lateinit var settings: BackgroundSettings
    @Inject lateinit var radio: P2pConnectionManager
    @Inject lateinit var internetRelay: InternetRelay

    private var isRunning = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Every start has to be answered with this, whatever it was for.
        if (!showNotification(statusText(radio.connectionState.value, internetRelay.state.value))) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_TURN_OFF) settings.setEnabled(false)
        if (!settings.enabled.value) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!isRunning) {
            isRunning = true
            run()
        }
        if (intent?.action == ACTION_WAKE) catchUp()
        scheduleWake()
        return START_STICKY
    }

    private fun run() {
        keeper.onServiceRunning(true)
        lifecycleScope.launch {
            if (!keeper.hasProfile()) stopSelf()
        }
        lifecycleScope.launch {
            settings.enabled.first { !it }
            stopSelf()
        }
        lifecycleScope.launch {
            combine(radio.connectionState, internetRelay.state, ::statusText).distinctUntilChanged().collect {
                showNotification(it)
                delay(NOTIFICATION_PAUSE_MS)
            }
        }
    }

    /** The phone sleeps through our timers, so an alarm wakes it now and then to check the connections. */
    private fun catchUp() {
        val lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BackRow:catchUp")
        lock.acquire(CATCH_UP_MS)
        lifecycleScope.launch {
            try {
                keeper.refresh()
                // Leaves time for messages to come in over a connection that was just restored.
                delay(CATCH_UP_MS / 2)
            } finally {
                if (lock.isHeld) lock.release()
            }
        }
    }

    private fun scheduleWake() {
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + WAKE_INTERVAL_MS,
            wakeIntent()
        )
    }

    private fun wakeIntent(): PendingIntent = PendingIntent.getForegroundService(
        this,
        1,
        Intent(this, BackgroundService::class.java).setAction(ACTION_WAKE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    override fun onDestroy() {
        getSystemService(AlarmManager::class.java).cancel(wakeIntent())
        keeper.onServiceRunning(false)
        super.onDestroy()
    }

    private fun showNotification(text: String): Boolean = runCatching {
        // Android 10 and 11 count Bluetooth scanning as using the location.
        val type = when (Build.VERSION.SDK_INT) {
            in 0..Build.VERSION_CODES.P -> 0
            Build.VERSION_CODES.Q, Build.VERSION_CODES.R ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(text), type)
    }.onFailure { Log.w(TAG, "Android didn't allow running in the background", it) }.isSuccess

    private fun notification(text: String): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Running in the background", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while BackRow stays connected"
                setShowBadge(false)
            }
        )
        val openApp = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val turnOff = Intent(this, BackgroundService::class.java).setAction(ACTION_TURN_OFF)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.brand))
            .setContentTitle("BackRow is on")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(PendingIntent.getActivity(this, 0, openApp, PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Turn off", PendingIntent.getForegroundService(this, 2, turnOff, PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    companion object {
        private const val TAG = "BackgroundService"
        private const val CHANNEL_ID = "backrow_background"
        internal const val NOTIFICATION_ID = 0x0B17C4A7
        internal const val ACTION_TURN_OFF = "com.aman4india.backrow.TURN_OFF"
        internal const val ACTION_WAKE = "com.aman4india.backrow.WAKE"
        private const val WAKE_INTERVAL_MS = 15 * 60_000L
        private const val CATCH_UP_MS = 30_000L
        private const val NOTIFICATION_PAUSE_MS = 2_000L

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, BackgroundService::class.java))
            }.onFailure { Log.w(TAG, "Android didn't allow starting in the background", it) }
        }

        internal fun statusText(radio: P2pConnectionState, internet: InternetRelayState): String {
            val connected = radio.connectedPeerIds.size
            return when {
                connected == 1 -> "Connected to 1 person nearby"
                connected > 1 -> "Connected to $connected people nearby"
                radio.isDiscovering && internet.isOnline -> "Looking for people nearby. Texts also come over the internet."
                radio.isDiscovering -> "Looking for people nearby"
                internet.isOnline -> "Texts come over the internet"
                else -> "Waiting for Bluetooth or internet"
            }
        }
    }
}
