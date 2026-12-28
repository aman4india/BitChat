package com.aman4india.bitchat

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aman4india.bitchat.data.local.BitChatDatabase
import com.aman4india.bitchat.data.nostr.GiftWrap
import com.aman4india.bitchat.data.nostr.IdentityStore
import com.aman4india.bitchat.data.nostr.KeyPair
import com.aman4india.bitchat.data.nostr.Nip44
import com.aman4india.bitchat.data.nostr.NostrEvent
import com.aman4india.bitchat.data.nostr.NostrRelayPool
import com.aman4india.bitchat.data.nostr.hexToBytes
import com.aman4india.bitchat.data.nostr.isPublicKey
import com.aman4india.bitchat.data.nostr.toHex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NostrTest {
    // From https://github.com/paulmillr/nip44, the reference vectors that NIP-44 points to.
    private val vectors = JSONObject(javaClass.getResource("/nip44.vectors.json")!!.readText()).getJSONObject("v2")

    private fun JSONObject.cases(name: String): List<JSONObject> =
        getJSONArray(name).let { all -> (0 until all.length()).map(all::getJSONObject) }

    private fun JSONObject.hex(name: String) = getString(name).hexToBytes()
    private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).toHex()

    @Test
    fun `encryption matches the official test vectors`() {
        val valid = vectors.getJSONObject("valid")
        for (case in valid.cases("get_conversation_key")) {
            assertEquals(case.getString("conversation_key"), Nip44.conversationKey(case.hex("sec1"), case.hex("pub2")).toHex())
        }
        for (case in valid.cases("encrypt_decrypt")) {
            val key = Nip44.conversationKey(case.hex("sec1"), KeyPair(case.hex("sec2")).publicKey)
            assertEquals(case.getString("conversation_key"), key.toHex())
            assertEquals(case.getString("payload"), Nip44.encrypt(case.getString("plaintext"), key, case.hex("nonce")))
            assertEquals(case.getString("plaintext"), Nip44.decrypt(case.getString("payload"), key))
        }
        var long = 0
        for (case in valid.cases("encrypt_decrypt_long_msg")) {
            val text = case.getString("pattern").repeat(case.getInt("repeat"))
            assertEquals(case.getString("plaintext_sha256"), sha256(text))
            if (text.toByteArray().size > Nip44.MAX_PLAINTEXT_BYTES) continue
            val payload = Nip44.encrypt(text, case.hex("conversation_key"), case.hex("nonce"))
            assertEquals(case.getString("payload_sha256"), sha256(payload))
            assertEquals(text, Nip44.decrypt(payload, case.hex("conversation_key")))
            long++
        }
        assertTrue(long > 0)
    }

    @Test
    fun `damaged messages and bad keys are refused`() {
        val invalid = vectors.getJSONObject("invalid")
        for (case in invalid.cases("decrypt")) {
            assertThrows(case.getString("note"), Exception::class.java) {
                Nip44.decrypt(case.getString("payload"), case.hex("conversation_key"))
            }
        }
        for (case in invalid.cases("get_conversation_key")) {
            assertThrows(case.getString("note"), Exception::class.java) {
                Nip44.conversationKey(case.hex("sec1"), case.hex("pub2"))
            }
        }
        assertFalse(isPublicKey("ff".repeat(32)))
        assertFalse(isPublicKey("hello"))
        assertTrue(isPublicKey(KeyPair.generate().publicHex))
    }

    @Test
    fun `the example in the gift wrap specification can be opened`() {
        // https://github.com/nostr-protocol/nips/blob/master/59.md
        val wrap = NostrEvent.fromJson(JSONObject(javaClass.getResource("/nip59.example.json")!!.readText()))
        val opened = GiftWrap.open(wrap, KeyPair("e108399bd8424357a710b606ae0c13166d853d327e47a6e5e038197346bdbf45".hexToBytes()))
        assertEquals("Are you going to the party tonight?", opened?.content)
        assertEquals("611df01bfcf85c26ae65453b772d8f1dfd25c264621c0277e1fc1518686faef9", opened?.senderKey)
    }

    @Test
    fun `a wrapped message shows relays neither its text nor its sender`() {
        val aman = KeyPair.generate()
        val priya = KeyPair.generate()
        val text = "कल मिलते हैं \uD83D\uDE00 \"quoted\"\n/\u0001"
        val wrap = GiftWrap.wrap(text, aman, priya.publicHex)
        val public = wrap.toJson().toString()
        assertFalse(public.contains(aman.publicHex))
        assertFalse(public.contains("quoted"))

        val received = NostrEvent.fromJson(JSONObject(public))
        assertTrue(received.isAuthentic())
        assertEquals(text, GiftWrap.open(received, priya)?.content)
        assertEquals(aman.publicHex, GiftWrap.open(received, priya)?.senderKey)
        assertNull(GiftWrap.open(received, KeyPair.generate()))
        assertNull(GiftWrap.open(received.copy(content = received.content.reversed()), priya))
        assertNull(GiftWrap.open(received.copy(createdAt = received.createdAt + 1), priya))
    }

    private fun phone(name: String, vararg relays: MiniRelay, before: NostrTestPhone? = null) =
        NostrTestPhone(name, relays.map { it.url }, before)

    @Test
    fun `phones talk through a real relay connection`() = runBlocking<Unit> {
        MiniRelay().use { first ->
            MiniRelay(needsLogin = true).use { second ->
                val aman = phone("aman", first, second)
                val priya = phone("priya", first, second)
                val amanJob = launch(Dispatchers.IO) { aman.run() }
                eventually("online") { aman.pool.state.value.connectedRelays == 2 }

                // Priya is offline; the relays keep it.
                assertTrue(aman.pool.send(priya.pool.publicKey, "Hello"))
                eventually("on both relays") { first.stored.size == 1 && second.stored.size == 1 }
                val firstRun = launch(Dispatchers.IO) { priya.run() }
                assertEquals(aman.pool.publicKey to "Hello", eventually("arrival") { priya.received }.single())
                assertTrue(aman.pool.send(priya.pool.publicKey, "Again"))
                eventually("live") { priya.received.size == 2 }
                firstRun.cancel()
                firstRun.join()
                assertEquals(0, priya.pool.state.value.connectedRelays)

                // The same phone after a restart keeps its key, and skips what it has already handled.
                val restarted = phone("priya", first, second, before = priya)
                assertEquals(priya.pool.publicKey, restarted.pool.publicKey)
                val secondRun = launch(Dispatchers.IO) { restarted.run() }
                eventually("online") { restarted.pool.state.value.connectedRelays == 2 }
                assertTrue(aman.pool.send(restarted.pool.publicKey, "Third"))
                eventually("new only") { restarted.received }
                assertEquals(listOf("Third"), restarted.received.map { it.second })

                restarted.pool.setEnabled(false)
                eventually("switched off") { restarted.pool.state.value.connectedRelays == 0 }
                assertFalse(restarted.pool.send(aman.pool.publicKey, "No"))
                secondRun.cancel()
                amanJob.cancel()
                secondRun.join()
                amanJob.join()
                restarted.close()
                aman.close()
            }
        }
    }

    @Test
    fun `a check replaces a connection that died quietly, and leaves a good one alone`() = runBlocking<Unit> {
        MiniRelay().use { relay ->
            val aman = phone("aman3", relay)
            val job = launch(Dispatchers.IO) { aman.run() }
            eventually("online") { aman.pool.state.value.isOnline }
            aman.pool.refresh()
            assertEquals(1, relay.connections)

            relay.isDead = true
            relay.stored += GiftWrap.wrap("While asleep", KeyPair.generate(), aman.pool.publicKey).toJson()
            aman.pool.refresh()
            relay.isDead = false
            assertEquals("While asleep", eventually("arrival") { aman.received }.single().second)
            assertEquals(2, relay.connections)
            job.cancel()
            job.join()
            aman.close()
        }
    }

    @Test
    fun `a relay that refuses or talks nonsense does no harm`() = runBlocking<Unit> {
        MiniRelay(refuses = true).use { bad ->
            MiniRelay().use { good ->
                val aman = phone("aman2", bad, good)
                val onlyBad = phone("priya2", bad)
                val jobs = listOf(aman, onlyBad).map { launch(Dispatchers.IO) { it.run() } }
                eventually("online") { aman.pool.state.value.connectedRelays == 2 && onlyBad.pool.state.value.isOnline }
                bad.say("not json")
                bad.say("""["EVENT","inbox",{"id":"x"}]""")
                assertTrue(aman.pool.send(onlyBad.pool.publicKey, "Hi"))
                assertFalse(onlyBad.pool.send(aman.pool.publicKey, "Hi"))
                assertEquals(1, good.stored.size)
                assertFalse(aman.pool.send(onlyBad.pool.publicKey, "x".repeat(70_000)))
                assertEquals(2, aman.pool.state.value.connectedRelays)
                for (job in jobs) {
                    job.cancel()
                    job.join()
                }
                aman.close()
                onlyBad.close()
            }
        }
    }
}

class NostrTestPhone(name: String, relays: List<String>, before: NostrTestPhone?) {
    private val context: Context = object : android.content.ContextWrapper(ApplicationProvider.getApplicationContext()) {
        override fun getSharedPreferences(file: String, mode: Int) = super.getSharedPreferences("$name-$file", mode)
    }
    private val db: BitChatDatabase =
        before?.db ?: Room.inMemoryDatabaseBuilder(context, BitChatDatabase::class.java).build()
    val pool = NostrRelayPool(IdentityStore(context), db.seenRelayEventDao, relays)
    val received = CopyOnWriteArrayList<Pair<String, String>>()

    suspend fun run() = pool.run { sender, body -> received += sender to body }
    fun close() = db.close()
}

/** Speaks just enough of the relay protocol, over a real WebSocket. */
class MiniRelay(private val needsLogin: Boolean = false, private val refuses: Boolean = false) : AutoCloseable {
    val stored = CopyOnWriteArrayList<JSONObject>()

    /** Leaves connections open but no longer reacts, like a link that broke while the phone slept. */
    @Volatile
    var isDead = false

    @Volatile
    var connections = 0
    private val clients = CopyOnWriteArrayList<Client>()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().withWebSocketUpgrade(Client())
        }
        start()
    }
    val url = server.url("/").toString().replace("http", "ws")

    fun say(text: String) = clients.forEach { it.socket?.send(text) }

    override fun close() = server.close()

    private inner class Client : WebSocketListener() {
        var socket: WebSocket? = null
        private var user: String? = null
        private var inbox: String? = null

        override fun onOpen(webSocket: WebSocket, response: Response) {
            socket = webSocket
            clients += this
            connections++
            if (needsLogin) webSocket.send("""["AUTH","challenge-1"]""")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            clients -= this
            webSocket.close(1000, null)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            clients -= this
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (isDead) return
            val message = JSONArray(text)
            when (message.getString(0)) {
                "REQ" -> {
                    if (message.getString(1) == "probe") {
                        webSocket.send("""["EOSE","probe"]""")
                        return
                    }
                    if (needsLogin && user == null) {
                        webSocket.send("""["CLOSED","inbox","auth-required: log in first"]""")
                        return
                    }
                    inbox = message.getJSONObject(2).getJSONArray("#p").getString(0)
                    stored.forEach(::offer)
                    webSocket.send("""["EOSE","inbox"]""")
                }
                "EVENT" -> {
                    val event = message.getJSONObject(1)
                    val id = event.getString("id")
                    when {
                        refuses -> webSocket.send("""["OK","$id",false,"blocked: no"]""")
                        needsLogin && user == null -> webSocket.send("""["OK","$id",false,"auth-required: log in first"]""")
                        !NostrEvent.fromJson(event).isAuthentic() -> webSocket.send("""["OK","$id",false,"invalid: bad"]""")
                        // Like real relays, keeps one copy of whatever is sent twice.
                        stored.any { it.getString("id") == id } -> webSocket.send("""["OK","$id",true,"duplicate:"]""")
                        else -> {
                            stored += event
                            webSocket.send("""["OK","$id",true,""]""")
                            clients.forEach { it.offer(event) }
                        }
                    }
                }
                "AUTH" -> {
                    val login = NostrEvent.fromJson(message.getJSONObject(1))
                    val valid = login.kind == 22_242 && login.isAuthentic() && listOf("challenge", "challenge-1") in login.tags
                    if (valid) user = login.pubkey
                    webSocket.send("""["OK","${login.id}",$valid,""]""")
                }
            }
        }

        fun offer(event: JSONObject) {
            val to = event.getJSONArray("tags").getJSONArray(0).getString(1)
            if (to == inbox && !isDead) socket?.send(JSONArray(listOf("EVENT", "inbox", event)).toString())
        }
    }
}
