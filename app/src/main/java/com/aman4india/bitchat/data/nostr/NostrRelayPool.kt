package com.aman4india.bitchat.data.nostr

import android.util.Log
import com.aman4india.bitchat.data.local.SeenRelayEventDao
import com.aman4india.bitchat.domain.model.SeenRelayEvent
import com.aman4india.bitchat.domain.repository.InternetRelay
import com.aman4india.bitchat.domain.repository.InternetRelayState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Keeps a connection to several public relays and uses all of them at once, since any single one
 * may be slow, full or gone.
 */
class NostrRelayPool(
    private val identity: IdentityStore,
    private val seenEvents: SeenRelayEventDao,
    relayUrls: List<String> = PUBLIC_RELAYS,
    private val client: OkHttpClient = OkHttpClient.Builder().pingInterval(45, TimeUnit.SECONDS).build()
) : InternetRelay {

    private val relays = relayUrls.map(::Relay)
    private val _state = MutableStateFlow(InternetRelayState(isEnabled = identity.internetEnabled))
    override val state: StateFlow<InternetRelayState> = _state.asStateFlow()
    override val publicKey: String get() = identity.keys.publicHex

    // The same message arrives from every relay, but must be handled only once.
    private val handling = Mutex()
    private val deliveries = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun setEnabled(enabled: Boolean) {
        identity.internetEnabled = enabled
        _state.update { it.copy(isEnabled = enabled) }
    }

    override suspend fun run(onMessage: suspend (senderKey: String, body: String) -> Unit) {
        seenEvents.deleteOlderThan(System.currentTimeMillis() - 2 * GiftWrap.LIFETIME_SECONDS * 1000)
        state.map { it.isEnabled }.distinctUntilChanged().collectLatest { enabled ->
            if (enabled) coroutineScope {
                relays.forEach { relay -> launch { relay.stayConnected(onMessage) } }
            }
        }
    }

    override suspend fun refresh() {
        if (state.value.isEnabled) coroutineScope { relays.forEach { launch { it.probe() } } }
    }

    override suspend fun send(recipientKey: String, body: String): Boolean {
        val open = relays.filter { it.isOpen }
        if (!state.value.isEnabled || open.isEmpty()) return false
        val event = runCatching { GiftWrap.wrap(body, identity.keys, recipientKey) }
            .onFailure { Log.w(TAG, "Can't encrypt this message", it) }
            .getOrNull() ?: return false
        val answers = Channel<Boolean>(open.size)
        open.forEach { relay -> deliveries.launch { answers.send(relay.publish(event)) } }
        // One is enough to go on. The others finish on their own, as some still have to log in first.
        repeat(open.size) { if (answers.receive()) return true }
        return false
    }

    private suspend fun receive(event: NostrEvent, onMessage: suspend (String, String) -> Unit) = handling.withLock {
        if (seenEvents.contains(event.id)) return@withLock
        // An unverified id can't be marked as seen: a forged copy would block the real message.
        if (!event.isAuthentic()) return@withLock
        // Finished once started, or the message would be handled again next time.
        withContext(NonCancellable) {
            GiftWrap.open(event, identity.keys)?.let { onMessage(it.senderKey, it.content) }
            seenEvents.insert(SeenRelayEvent(event.id, System.currentTimeMillis()))
        }
    }

    private inner class Relay(private val url: String) {
        @Volatile
        private var socket: WebSocket? = null
        private val answers = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
        private var challenge: String? = null
        private var loginId: String? = null
        private var isLoggedIn = false

        /** Events refused until we log in. */
        private val held = CopyOnWriteArrayList<String>()
        private var lastSync = 0L
        private val retryNow = Channel<Unit>(Channel.CONFLATED)

        @Volatile
        private var probeAnswer: CompletableDeferred<Unit>? = null

        val isOpen: Boolean get() = socket != null

        suspend fun stayConnected(onMessage: suspend (String, String) -> Unit) {
            var pause = MIN_PAUSE_MS
            while (true) {
                val startedAt = System.currentTimeMillis()
                runCatching { session(onMessage) }.onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Log.w(TAG, "Relay session ended: $url", it)
                }
                pause = if (System.currentTimeMillis() - startedAt > MAX_PAUSE_MS) MIN_PAUSE_MS
                else (pause * 2).coerceAtMost(MAX_PAUSE_MS)
                withTimeoutOrNull(pause + Random.nextLong(pause / 2)) { retryNow.receive() }
            }
        }

        /** After sleep or a change of network a dead connection can look alive for a long time. */
        suspend fun probe() {
            retryNow.trySend(Unit)
            val connection = socket ?: return
            val answer = CompletableDeferred<Unit>()
            probeAnswer = answer
            // Asks for an event that can't exist, because any answer will do.
            val nothing = JSONObject().put("ids", JSONArray(listOf("0".repeat(64)))).put("limit", 1)
            connection.send(JSONArray(listOf("REQ", PROBE, nothing)).toString())
            if (withTimeoutOrNull(ANSWER_TIMEOUT_MS) { answer.await() } == null) connection.cancel()
            else connection.send(JSONArray(listOf("CLOSE", PROBE)).toString())
        }

        private suspend fun session(onMessage: suspend (String, String) -> Unit) {
            challenge = null
            loginId = null
            isLoggedIn = false
            // Small, so a relay that floods us is slowed down rather than filling the memory.
            val incoming = Channel<String>(64)
            val connection = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    incoming.trySendBlocking(OPENED)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.length <= MAX_FRAME_CHARS) incoming.trySendBlocking(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    incoming.close()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    incoming.close()
                }
            })
            try {
                for (text in incoming) {
                    if (text === OPENED) {
                        socket = connection
                        _state.update { it.copy(connectedRelays = relays.count(Relay::isOpen)) }
                        subscribe(connection)
                    } else {
                        runCatching { handle(connection, JSONArray(text), onMessage) }.onFailure {
                            if (it is kotlinx.coroutines.CancellationException) throw it
                            Log.w(TAG, "Skipped a relay message", it)
                        }
                    }
                }
            } finally {
                socket = null
                connection.cancel()
                incoming.cancel()
                held.clear()
                answers.values.forEach { it.complete(false) }
                _state.update { it.copy(connectedRelays = relays.count(Relay::isOpen)) }
            }
        }

        private fun subscribe(connection: WebSocket) {
            val since = if (lastSync > 0) lastSync - GiftWrap.MAX_BACKDATE_SECONDS - CLOCK_SKEW_SECONDS
            else nowSeconds() - GiftWrap.MAX_BACKDATE_SECONDS - GiftWrap.LIFETIME_SECONDS
            val filter = JSONObject()
                .put("kinds", JSONArray(listOf(GiftWrap.KIND_WRAP)))
                .put("#p", JSONArray(listOf(publicKey)))
                .put("since", since)
            connection.send(JSONArray(listOf("REQ", INBOX, filter)).toString())
        }

        private suspend fun handle(
            connection: WebSocket,
            message: JSONArray,
            onMessage: suspend (String, String) -> Unit
        ) {
            val type = message.getString(0)
            if ((type == "EOSE" || type == "CLOSED") && message.optString(1) == PROBE) {
                probeAnswer?.complete(Unit)
                return
            }
            when (type) {
                "EVENT" -> receive(NostrEvent.fromJson(message.getJSONObject(2)), onMessage)
                "EOSE" -> lastSync = nowSeconds()
                "OK" -> {
                    val id = message.getString(1)
                    val accepted = message.getBoolean(2)
                    val reason = message.optString(3)
                    when {
                        id == loginId -> if (accepted) {
                            isLoggedIn = true
                            subscribe(connection)
                            held.forEach { connection.send(it) }
                            held.clear()
                        } else {
                            answers.values.forEach { it.complete(false) }
                        }
                        // It is sent again after logging in, and answered then.
                        !accepted && reason.startsWith(AUTH_REQUIRED) && !isLoggedIn && logIn(connection) -> Unit
                        else -> {
                            if (!accepted) Log.w(TAG, "Refused by $url: $reason")
                            held.removeAll { it.contains(id) }
                            answers[id]?.complete(accepted)
                        }
                    }
                }
                "AUTH" -> {
                    challenge = message.getString(1)
                    loginId = null
                }
                "CLOSED" -> {
                    val reason = message.optString(2)
                    Log.w(TAG, "Inbox closed by $url: $reason")
                    if (reason.startsWith(AUTH_REQUIRED) && !isLoggedIn) logIn(connection)
                }
            }
        }

        /** Some relays only hand out private messages to whoever proves they own the key. */
        private fun logIn(connection: WebSocket): Boolean {
            if (loginId != null) return true
            val login = NostrEvent.signed(
                keys = identity.keys,
                createdAt = nowSeconds(),
                kind = KIND_LOGIN,
                tags = listOf(listOf("relay", url), listOf("challenge", challenge ?: return false)),
                content = ""
            )
            loginId = login.id
            return connection.send(JSONArray(listOf("AUTH", login.toJson())).toString())
        }

        suspend fun publish(event: NostrEvent): Boolean {
            val connection = socket ?: return false
            val answer = CompletableDeferred<Boolean>()
            answers[event.id] = answer
            val text = JSONArray(listOf("EVENT", event.toJson())).toString()
            try {
                held += text
                if (!connection.send(text)) return false
                return withTimeoutOrNull(ANSWER_TIMEOUT_MS) { answer.await() } ?: false
            } finally {
                answers.remove(event.id)
                held -= text
            }
        }
    }

    companion object {
        /** Everyone uses the same list, so two phones always share a relay. */
        val PUBLIC_RELAYS = listOf(
            "wss://relay.damus.io",
            "wss://nos.lol",
            "wss://relay.primal.net",
            "wss://offchain.pub",
            "wss://nostr21.com"
        )
        private const val TAG = "NostrRelayPool"
        private const val INBOX = "inbox"
        private const val PROBE = "probe"
        private const val AUTH_REQUIRED = "auth-required"
        private const val KIND_LOGIN = 22_242
        private const val MIN_PAUSE_MS = 2_000L
        private const val MAX_PAUSE_MS = 120_000L
        private const val ANSWER_TIMEOUT_MS = 10_000L
        private const val CLOCK_SKEW_SECONDS = 3_600L
        private const val MAX_FRAME_CHARS = 200_000
        private val OPENED = String(charArrayOf('o', 'p', 'e', 'n'))
    }
}
