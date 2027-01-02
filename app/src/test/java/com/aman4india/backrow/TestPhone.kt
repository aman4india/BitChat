package com.aman4india.backrow

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.background.BackgroundSettings
import com.aman4india.backrow.data.local.BackRowDatabase
import com.aman4india.backrow.data.media.MediaStorage
import com.aman4india.backrow.data.nostr.IdentityStore
import com.aman4india.backrow.data.repository.GroupRepositoryImpl
import com.aman4india.backrow.data.repository.Handshake
import com.aman4india.backrow.data.repository.MessageBridge
import com.aman4india.backrow.data.repository.MessageRepositoryImpl
import com.aman4india.backrow.data.repository.StatusRepositoryImpl
import com.aman4india.backrow.data.repository.UserRepositoryImpl
import com.aman4india.backrow.domain.model.ChatMessage
import com.aman4india.backrow.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.backrow.domain.model.DiscoveryProfile
import com.aman4india.backrow.domain.model.DiscoveryProfileCodec
import com.aman4india.backrow.domain.model.FriendLink
import com.aman4india.backrow.domain.model.User
import com.aman4india.backrow.domain.repository.InternetRelay
import com.aman4india.backrow.domain.repository.InternetRelayState
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.P2pConnectionState
import com.aman4india.backrow.domain.repository.P2pEvent
import com.aman4india.backrow.domain.repository.P2pPeer
import com.aman4india.backrow.notifications.BackRowNotificationManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * A whole BackRow install, minus the screens, with [FakeRadio] standing in for Nearby and [FakeInternet]
 * for the relays. Without [internet] the phone is offline.
 */
class TestPhone(
    val name: String,
    sharesProfile: Boolean = true,
    restartOf: TestPhone? = null,
    internet: FakeInternet? = null
) {
    private val context: Context = ApplicationProvider.getApplicationContext()
    /** Its own, because Room otherwise shares four threads between all phones of all tests. */
    private val dbThreads: ThreadPoolExecutor = restartOf?.dbThreads ?: ThreadPoolExecutor(4, 4, 1, TimeUnit.SECONDS, LinkedBlockingQueue())
        .apply { allowCoreThreadTimeOut(true) }
    private val db: BackRowDatabase = restartOf?.db ?: Room.inMemoryDatabaseBuilder(context, BackRowDatabase::class.java)
        .setQueryExecutor(dbThreads).build()

    val id: String = restartOf?.id ?: "$name-${UUID.randomUUID()}".take(36)
    val radio = FakeRadio(
        endpointId = "EP-$name",
        endpointName = DiscoveryProfileCodec.encode(
            if (sharesProfile) DiscoveryProfile(name, "", id) else DiscoveryProfile(DEFAULT_DISPLAY_NAME, null)
        )
    )
    private val ownContext = object : ContextWrapper(context) {
        override fun getSharedPreferences(file: String, mode: Int) = super.getSharedPreferences("$name-$file", mode)
    }
    val identity = IdentityStore(ownContext)
    val relay = FakeRelay(internet ?: FakeInternet(), identity.keys.publicHex, isOnline = internet != null)
    val users = UserRepositoryImpl(db.userDao)
    val groups = GroupRepositoryImpl(db.groupDao)
    private val handshake = Handshake(users, groups, identity, radio)
    val statuses = StatusRepositoryImpl(db.statusDao, db.userDao, radio, handshake)
    val media = MediaStorage(context)
    val background = BackgroundSettings(ownContext)
    suspend fun carried() = db.carriedMessageDao.getAll()
    val messages = MessageRepositoryImpl(
        db.messageDao, radio, groups, users, statuses,
        relay, MessageBridge(db.carriedMessageDao, db.seenRelayEventDao, db.messageDao, users, radio, identity), identity, handshake, media, BackRowNotificationManager(context)
    )

    init {
        runBlocking {
            users.saveLocalUser(User(id, null, name, "", null, sharesProfile, true))
            messages.startSync(id)
            radio.events.subscriptionCount.first { it > 0 }
        }
    }

    val link get() = FriendLink(id, name, identity.keys.publicHex, identity.invite.value)

    suspend fun chatWith(other: TestPhone): List<ChatMessage> = messages.getDirectMessages(id, other.id).first()
    suspend fun groupChat(groupId: String): List<ChatMessage> = messages.getGroupMessages(groupId).first()
    suspend fun knows(other: TestPhone): User? = users.getPeers().first().find { it.id == other.id }

    /** Closing during a transaction never frees its connection, and queries waiting for it would hang forever. */
    fun close() {
        messages.stopSync()
        relay.goOnline(false)
        radio.stopAll()
        awaitIdleDb()
        db.close()
        check(awaitIdleDb()) { "$name left a database thread stuck" }
    }

    private fun awaitIdleDb(): Boolean {
        var idleChecks = 0
        repeat(500) {
            idleChecks = if (dbThreads.activeCount == 0 && dbThreads.queue.isEmpty()) idleChecks + 1 else 0
            if (idleChecks == 5) return true
            Thread.sleep(10)
        }
        return false
    }
}

/** Keeps everything it was given, like relays do, so phones can fetch it whenever they come online. */
class FakeInternet {
    class Item(val from: String, val to: String, val body: String)

    val items = MutableStateFlow<List<Item>>(emptyList())
}

class FakeRelay(private val internet: FakeInternet, override val publicKey: String, isOnline: Boolean) : InternetRelay {
    override val state = MutableStateFlow(InternetRelayState(connectedRelays = if (isOnline) 1 else 0))

    fun goOnline(online: Boolean) = state.update { it.copy(connectedRelays = if (online) 1 else 0) }

    override fun setEnabled(enabled: Boolean) = state.update { it.copy(isEnabled = enabled) }

    override suspend fun run(onMessage: suspend (senderKey: String, body: String) -> Unit) {
        var next = 0
        // Reads the newest list, as the one handed over can be older than the state.
        combine(state, internet.items) { state, _ -> if (state.isOnline) internet.items.value else emptyList() }.collect { items ->
            while (next < items.size) items[next++].let { if (it.to == publicKey) onMessage(it.from, it.body) }
        }
    }

    @Volatile
    var refreshes = 0

    override suspend fun refresh() {
        refreshes++
    }

    override suspend fun send(recipientKey: String, body: String): Boolean {
        if (!state.value.isOnline) return false
        internet.items.update { it + FakeInternet.Item(publicKey, recipientKey, body) }
        return true
    }
}

class FakeRadio(val endpointId: String, private val endpointName: String) : P2pConnectionManager {
    override val connectionState = MutableStateFlow(P2pConnectionState(isAdvertising = true, isDiscovering = true))
    override val discoveredPeers = MutableStateFlow<List<P2pPeer>>(emptyList())
    override val events = MutableSharedFlow<P2pEvent>(extraBufferCapacity = 256)
    private val inRange = ConcurrentHashMap<String, FakeRadio>()

    /** Messages leave this phone but never arrive, as when a link breaks at the wrong moment. */
    @Volatile
    var losesMessages = false

    /** Everything that left this phone. */
    val sent = CopyOnWriteArrayList<String>()

    fun meet(other: FakeRadio) {
        // Both must be reachable before either is told, because phones connect the moment they see each other.
        inRange[other.endpointId] = other
        other.inRange[endpointId] = this
        see(other)
        other.see(this)
    }

    private fun see(other: FakeRadio) {
        discoveredPeers.update { it + P2pPeer(other.endpointId, other.endpointName) }
    }

    fun part(other: FakeRadio) {
        lose(other)
        other.lose(this)
    }

    private fun lose(other: FakeRadio) {
        inRange -= other.endpointId
        discoveredPeers.update { peers -> peers.filterNot { it.endpointId == other.endpointId } }
        connectionState.update { it.copy(connectedPeerIds = it.connectedPeerIds - other.endpointId) }
    }

    val advertised = CopyOnWriteArrayList<String>()

    @Volatile
    var stops = 0

    override fun startAdvertising(localEndpointName: String) {
        advertised += localEndpointName
        connectionState.update { it.copy(isAdvertising = true) }
    }

    override fun startDiscovery() = connectionState.update { it.copy(isDiscovering = true) }

    override fun connect(endpointId: String) {
        val other = inRange[endpointId] ?: return
        if (endpointId in connectionState.value.connectedPeerIds) return
        val token = UUID.randomUUID().toString()
        // As with Nearby, nothing arrives on a link before both ends know about it.
        synchronized(LINKING) {
            connected(other, token, isIncoming = false)
            other.connected(this, token, isIncoming = true)
        }
    }

    private fun connected(other: FakeRadio, token: String, isIncoming: Boolean) {
        connectionState.update { it.copy(connectedPeerIds = it.connectedPeerIds + other.endpointId) }
        events.tryEmit(P2pEvent.Connected(other.endpointId, token, isIncoming))
    }

    override suspend fun sendMessage(endpointId: String, message: String): Result<Unit> = runCatching {
        check(endpointId in connectionState.value.connectedPeerIds)
        sent += message
        synchronized(LINKING) {}
        if (losesMessages) return@runCatching
        inRange.getValue(endpointId).events.emit(P2pEvent.MessageReceived(this.endpointId, message))
    }

    override suspend fun sendFile(endpointId: String, file: File, describe: (String) -> String): Result<Unit> {
        val token = UUID.randomUUID().toString()
        sendMessage(endpointId, describe(token)).onFailure { return Result.failure(it) }
        inRange.getValue(endpointId).events.emit(P2pEvent.FileReceived(this.endpointId, token, Uri.fromFile(file)))
        return Result.success(Unit)
    }

    override fun stopAll() {
        stops++
        for (other in inRange.values.toList()) part(other)
        connectionState.value = P2pConnectionState()
    }

    private companion object {
        val LINKING = Any()
    }
}

/** Waits for background work to produce a non-null, non-empty, non-false result. */
suspend fun <T> eventually(what: String, block: suspend () -> T?): T {
    val result = withTimeoutOrNull(8_000) {
        var value = block()
        while (value == null || value == false || (value as? Collection<*>)?.isEmpty() == true) {
            delay(20)
            value = block()
        }
        value
    }
    return result ?: throw AssertionError("Timed out waiting for: $what")
}
