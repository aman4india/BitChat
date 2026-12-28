package com.aman4india.bitchat

import android.app.Application
import com.aman4india.bitchat.data.nostr.KeyPair
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.TransportType
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** People who met once and are now apart, with only the internet between them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InternetDeliveryTest {
    private val internet = FakeInternet()
    private val phones = mutableListOf<TestPhone>()

    private fun phone(name: String) = TestPhone(name, internet = internet).also { phones += it }

    @After
    fun tearDown() = phones.forEach { it.close() }

    private suspend fun meetAndPart(a: TestPhone, b: TestPhone) {
        a.radio.meet(b.radio)
        eventually("keys swapped") { a.knows(b)?.relayKey == b.relay.publicKey && b.knows(a)?.relayKey == a.relay.publicKey }
        a.radio.part(b.radio)
        assertTrue(eventually("out of range") { a.knows(b)?.endpointId == null && b.knows(a)?.endpointId == null })
    }

    @Test
    fun `a text goes over the internet when out of range, with receipts`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meetAndPart(aman, priya)

        aman.messages.sendDirect(priya.id, "Reached home?", MessageType.TEXT)
        val received = eventually("arrival") { priya.chatWith(aman) }.single()
        assertEquals("Reached home?" to TransportType.INTERNET, received.content to received.transportType)
        eventually("delivered") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.DELIVERED }
        priya.messages.markDirectRead(aman.id)
        assertTrue(eventually("read") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.READ })
    }

    @Test
    fun `each side can be offline at a different time`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meetAndPart(aman, priya)
        aman.relay.goOnline(false)
        priya.relay.goOnline(false)

        aman.messages.sendDirect(priya.id, "Call me", MessageType.TEXT)
        delay(200)
        assertEquals(DeliveryStatus.PENDING, aman.chatWith(priya).single().deliveryStatus)
        aman.relay.goOnline(true)
        eventually("left the phone") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.SENT }
        aman.relay.goOnline(false)

        priya.relay.goOnline(true)
        eventually("arrival") { priya.chatWith(aman) }
        aman.relay.goOnline(true)
        assertTrue(eventually("receipt") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.DELIVERED })
    }

    @Test
    fun `whichever route comes back first delivers, and only once`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meetAndPart(aman, priya)
        priya.relay.goOnline(false)
        aman.messages.sendDirect(priya.id, "Hi", MessageType.TEXT)
        eventually("on the relay") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.SENT }

        aman.radio.meet(priya.radio)
        eventually("over Bluetooth") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.DELIVERED }
        assertEquals(TransportType.P2P, priya.chatWith(aman).single().transportType)
        priya.relay.goOnline(true)
        delay(200)
        assertEquals(1, priya.chatWith(aman).size)
    }

    @Test
    fun `nothing touches the internet while people are connected directly`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        aman.radio.meet(priya.radio)
        eventually("connected") { aman.radio.connectionState.value.connectedPeerIds }
        aman.messages.sendDirect(priya.id, "Right here", MessageType.TEXT)
        eventually("delivered") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.DELIVERED }
        assertTrue(internet.items.value.isEmpty())
    }

    @Test
    fun `photos wait for Bluetooth, and switching the internet off keeps texts waiting too`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meetAndPart(aman, priya)
        aman.messages.sendDirect(priya.id, "file:///photo.jpg", MessageType.IMAGE)
        aman.relay.setEnabled(false)
        aman.messages.sendDirect(priya.id, "Hello", MessageType.TEXT)
        delay(300)
        assertTrue(internet.items.value.isEmpty())
        aman.relay.setEnabled(true)
        eventually("text only") { priya.chatWith(aman).map { it.content } == listOf("Hello") }
        assertEquals(1, priya.chatWith(aman).size)
    }

    @Test
    fun `group members who never met can write to the group`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        meetAndPart(aman, priya)
        meetAndPart(aman, ravi)

        val groupId = aman.messages.createGroup("Trek", setOf(priya.id, ravi.id))!!
        eventually("group everywhere") { priya.groups.getGroup(groupId) != null && ravi.groups.getGroup(groupId) != null }
        eventually("introduced") { priya.knows(ravi)?.relayKey == ravi.relay.publicKey }
        eventually("introduced") { ravi.knows(priya)?.relayKey == priya.relay.publicKey }
        priya.messages.sendToGroup(groupId, "Meet at 6", MessageType.TEXT)
        assertEquals("Meet at 6", eventually("Ravi has it") { ravi.groupChat(groupId) }.single().content)
        assertEquals("Meet at 6", eventually("Aman has it") { aman.groupChat(groupId) }.single().content)
    }

    @Test
    fun `nobody can pretend to be someone else`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meetAndPart(aman, priya)
        val mallory = KeyPair.generate().publicHex
        fun forge(kind: P2pPayloadKind, id: String) = P2pPayloadCodec.encode(
            P2pPayloadEnvelope(
                kind = kind, messageId = id, senderId = priya.id, receiverId = aman.id,
                content = "Send money", relayKey = mallory
            )
        )
        for (kind in P2pPayloadKind.entries) {
            internet.items.value += FakeInternet.Item(mallory, aman.relay.publicKey, forge(kind, "forged-$kind"))
        }
        // Even someone nearby who claims to be Priya can't replace the key she gave in person.
        aman.users.saveRelayKey(priya.id, mallory)
        delay(300)
        assertTrue(aman.chatWith(priya).isEmpty())
        assertEquals(priya.relay.publicKey, aman.knows(priya)?.relayKey)
    }
}
