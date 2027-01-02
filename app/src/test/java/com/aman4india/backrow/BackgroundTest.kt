package com.aman4india.backrow

import android.app.AlarmManager
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.background.BackgroundService
import com.aman4india.backrow.background.BackgroundSettings
import com.aman4india.backrow.background.ConnectionKeeper
import com.aman4india.backrow.background.StartReceiver
import com.aman4india.backrow.core.permissions.NearbyPermissions
import com.aman4india.backrow.data.local.BackRowDatabase
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.User
import com.aman4india.backrow.domain.repository.InternetRelayState
import com.aman4india.backrow.domain.repository.P2pConnectionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** When the connections are kept, dropped and repaired. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ConnectionKeeperTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun keeperOf(phone: TestPhone) = ConnectionKeeper(
        app, phone.background, phone.users, phone.messages, phone.radio, phone.relay
    ).also { it.graceMs = 300 }

    private fun allowNearby() = shadowOf(app).grantPermissions(*NearbyPermissions.required.toTypedArray())

    @Test
    fun `closing the app keeps the connections only while the service runs`() = runBlocking<Unit> {
        allowNearby()
        val aman = TestPhone("Aman")
        val priya = TestPhone("Priya")
        val keeper = keeperOf(aman)
        keeper.onScreen(true)
        eventually("radio started") { aman.radio.advertised }
        keeper.onServiceRunning(true)
        keeper.onScreen(false)
        delay(600)
        assertEquals(0, aman.radio.stops)

        aman.radio.meet(priya.radio)
        priya.messages.sendDirect(aman.id, "Are you there?", MessageType.TEXT)
        eventually("arrives while closed") { aman.chatWith(priya) }

        keeper.onServiceRunning(false)
        eventually("disconnected") { aman.radio.stops == 1 }
        eventually("messaging stopped") { aman.radio.events.subscriptionCount.value == 0 }

        // Coming back starts everything again.
        val before = aman.radio.advertised.size
        keeper.onScreen(true)
        eventually("messaging restarted") { aman.radio.events.subscriptionCount.value == 1 }
        eventually("radio restarted") { aman.radio.advertised.size == before + 1 }
        aman.radio.meet(priya.radio)
        priya.messages.sendDirect(aman.id, "And now?", MessageType.TEXT)
        eventually("second message") { aman.chatWith(priya).size == 2 }
        keeper.onScreen(false)
        eventually("done") { aman.radio.stops == 2 }
        aman.close()
        priya.close()
    }

    @Test
    fun `leaving for a moment changes nothing`() = runBlocking<Unit> {
        allowNearby()
        val aman = TestPhone("Aman")
        val keeper = keeperOf(aman)
        keeper.onScreen(true)
        eventually("radio started") { aman.radio.advertised }
        keeper.onScreen(false)
        delay(50)
        keeper.onScreen(true)
        delay(600)
        assertEquals(0 to 1, aman.radio.stops to aman.radio.advertised.size)
        keeper.onScreen(false)
        eventually("done") { aman.radio.stops == 1 }
        aman.close()
    }

    @Test
    fun `waits for permission, and restarts after Bluetooth was off`() = runBlocking<Unit> {
        val aman = TestPhone("Aman")
        val keeper = keeperOf(aman)
        keeper.onScreen(true)
        delay(300)
        assertTrue(aman.radio.advertised.isEmpty())
        allowNearby()
        keeper.checkPermissions()
        eventually("radio started") { aman.radio.advertised }

        app.sendBroadcast(
            Intent(BluetoothAdapter.ACTION_STATE_CHANGED).putExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_ON)
        )
        shadowOf(Looper.getMainLooper()).idle()
        eventually("restarted") { aman.radio.stops == 1 && aman.radio.advertised.size == 2 }

        aman.users.saveLocalUser(aman.users.getLocalUser()!!.copy(name = "Aman S"))
        eventually("new name") { "Aman S" in aman.radio.advertised.last() }
        keeper.onScreen(false)
        eventually("done") { aman.radio.stops == 2 }
        aman.close()
    }
}

/** The real app as Android starts it, with nothing replaced, apart from being offline. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], application = BackRowApplication::class)
class BackgroundServiceTest {
    private val app = ApplicationProvider.getApplicationContext<Application>().also {
        // Tests must never contact the public relays.
        it.getSharedPreferences("identity", Context.MODE_PRIVATE).edit().putBoolean("internet_enabled", false).commit()
    }

    /** Written before the app opens its database, as if the profile was made earlier. */
    private suspend fun createProfile() {
        val db = Room.databaseBuilder(app, BackRowDatabase::class.java, "backrow.db").build()
        db.userDao.upsertUser(User("me", null, "Aman", 20, "", null, true, true))
        db.close()
    }

    private suspend fun settled(what: String, check: () -> Boolean) = eventually(what) {
        shadowOf(Looper.getMainLooper()).idle()
        check()
    }

    private fun startedService() = shadowOf(app).nextStartedService?.component?.className

    @Test
    fun `runs with a notification, wakes regularly, and can be turned off from it`() = runBlocking<Unit> {
        createProfile()
        val controller = Robolectric.buildService(BackgroundService::class.java).create().startCommand(0, 1)
        val service = shadowOf(controller.get())
        val notification = service.lastForegroundNotification
        assertEquals("BackRow is on", shadowOf(notification).contentTitle)
        assertEquals("Turn off", notification.actions.single().title)
        assertTrue(controller.get().foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE != 0)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertNotNull(alarms.peekNextScheduledAlarm())
        delay(300)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(service.isStoppedBySelf)

        controller.get().onStartCommand(Intent(BackgroundService.ACTION_WAKE), 0, 2)
        controller.get().onStartCommand(Intent(BackgroundService.ACTION_TURN_OFF), 0, 3)
        assertTrue(service.isStoppedBySelf)
        assertFalse(controller.get().settings.enabled.value)
        controller.destroy()
        assertNull(alarms.peekNextScheduledAlarm())
        // Stays off after a restart of the phone.
        StartReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(startedService())
    }

    @Test
    fun `starts with the phone, but does nothing without a profile`() = runBlocking<Unit> {
        StartReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(BackgroundService::class.java.name, startedService())
        val controller = Robolectric.buildService(BackgroundService::class.java).create().startCommand(0, 1)
        assertTrue(settled("stopped") { shadowOf(controller.get()).isStoppedBySelf })
        controller.destroy()
    }

    @Test
    fun `opening the app starts it`() = runBlocking<Unit> {
        createProfile()
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().start()
        assertTrue(settled("service started") { startedService() == BackgroundService::class.java.name })
        activity.stop()
    }

    @Test
    fun `the notification says what is going on`() {
        fun text(connected: Int, scanning: Boolean, relays: Int) = BackgroundService.statusText(
            P2pConnectionState(isDiscovering = scanning, connectedPeerIds = List(connected) { "p$it" }.toSet()),
            InternetRelayState(connectedRelays = relays)
        )
        assertEquals("Connected to 1 person nearby", text(1, true, 3))
        assertEquals("Connected to 2 people nearby", text(2, true, 0))
        assertEquals("Looking for people nearby", text(0, true, 0))
        assertEquals("Texts come over the internet", text(0, false, 2))
        assertEquals("Waiting for Bluetooth or internet", text(0, false, 0))
    }
}
