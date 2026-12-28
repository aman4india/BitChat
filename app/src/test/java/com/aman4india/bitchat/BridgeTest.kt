package com.aman4india.bitchat

import android.app.Application
import com.aman4india.bitchat.data.nostr.GiftWrap
import com.aman4india.bitchat.data.nostr.KeyPair
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.TransportType
import com.aman4india.bitchat.domain.repository.P2pEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** No internet anywhere: messages reach people out of range through the phones in between. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BridgeTest {
    private val phones = mutableListOf<TestPhone>()

    private fun phone(name: String) = TestPhone(name).also { phones += it }

    @After
    fun tearDown() = phones.forEach { it.close() }

    private suspend fun meet(a: TestPhone, b: TestPhone) {
        a.radio.meet(b.radio)
        eventually("met") { a.knows(b)?.relayKey != null && b.knows(a)?.relayKey != null }
    }

    private suspend fun part(a: TestPhone, b: TestPhone) {
        a.radio.part(b.radio)
        eventually("apart") { a.knows(b)?.endpointId == null && b.knows(a)?.endpointId == null }
    }

    private suspend fun statusOf(from: TestPhone, to: TestPhone) = from.chatWith(to).single().deliveryStatus

    @Test
    fun `B passes A's message on to C, and the receipts back`() = runBlocking<Unit> {
        val a = phone("A")
        val b = phone("B")
        val c = phone("C")
        meet(a, c)
        part(a, c)
        meet(a, b)
        meet(b, c)

        a.messages.sendDirect(c.id, "Hello from far away", MessageType.TEXT)
        val received = eventually("arrival") { c.chatWith(a) }.single()
        assertEquals("Hello from far away" to TransportType.BRIDGE, received.content to received.transportType)
        eventually("delivered") { statusOf(a, c) == DeliveryStatus.DELIVERED }
        c.messages.markDirectRead(a.id)
        eventually("read") { statusOf(a, c) == DeliveryStatus.READ }

        // B carried it without being able to read it, and shows nothing.
        assertTrue(b.chatWith(a).isEmpty() && b.chatWith(c).isEmpty())
        assertTrue((a.radio.sent + b.radio.sent).none { "far away" in it })
        assertTrue(b.radio.sent.any { P2pPayloadCodec.decode(it)?.kind == P2pPayloadKind.BRIDGE })
    }

    @Test
    fun `B keeps the message while walking from A to C`() = runBlocking<Unit> {
        val a = phone("A")
        val b = phone("B")
        val c = phone("C")
        meet(a, c)
        part(a, c)
        a.messages.sendDirect(c.id, "Take this along", MessageType.TEXT)
        delay(200)
        assertEquals(DeliveryStatus.PENDING, statusOf(a, c))

        meet(a, b)
        eventually("handed over") { statusOf(a, c) == DeliveryStatus.SENT && b.carried().isNotEmpty() }
        part(a, b)
        // B closes and reopens the app on the way.
        val reopened = TestPhone("B", restartOf = b)
        meet(reopened, c)
        assertEquals("Take this along", eventually("arrival") { c.chatWith(a) }.single().content)

        // The receipt travels back the same way.
        eventually("receipt handed over") { reopened.carried().any { it.recipientKey == a.relay.publicKey } }
        part(reopened, c)
        meet(reopened, a)
        assertTrue(eventually("delivered") { statusOf(a, c) == DeliveryStatus.DELIVERED })
    }

    @Test
    fun `three phones in between are enough, four are too many`() = runBlocking<Unit> {
        val line = listOf("A", "B", "C", "D", "E", "F").map(::phone)
        val a = line.first()
        for (far in line.takeLast(2)) {
            meet(a, far)
            part(a, far)
        }
        for ((left, right) in line.zipWithNext()) meet(left, right)
        a.messages.sendDirect(line[4].id, "Three between", MessageType.TEXT)
        a.messages.sendDirect(line[5].id, "Four between", MessageType.TEXT)
        eventually("three") { statusOf(a, line[4]) == DeliveryStatus.DELIVERED }
        delay(500)
        assertTrue(line[5].chatWith(a).isEmpty())
    }

    @Test
    fun `several carriers and a later meeting still show it once`() = runBlocking<Unit> {
        val a = phone("A")
        val b1 = phone("B1")
        val b2 = phone("B2")
        val c = phone("C")
        meet(a, c)
        part(a, c)
        meet(b1, b2)
        for (b in listOf(b1, b2)) {
            meet(a, b)
            meet(b, c)
        }
        a.messages.sendDirect(c.id, "Once", MessageType.TEXT)
        eventually("delivered") { statusOf(a, c) == DeliveryStatus.DELIVERED }
        meet(a, c)
        delay(300)
        assertEquals(1, c.chatWith(a).size)
        val handovers = phones.sumOf { p -> p.radio.sent.count { P2pPayloadCodec.decode(it)?.kind == P2pPayloadKind.BRIDGE } }
        assertTrue("$handovers handovers", handovers < 20)
    }

    @Test
    fun `a group works through the member in the middle, even between strangers`() = runBlocking<Unit> {
        val a = phone("A")
        val b = phone("B")
        val c = phone("C")
        meet(a, b)
        meet(b, c)
        val groupId = b.messages.createGroup("Trek", setOf(a.id, c.id))!!
        eventually("group") { a.knows(c)?.relayKey != null && c.knows(a)?.relayKey != null }
        a.messages.sendToGroup(groupId, "Meet at 6", MessageType.TEXT)
        assertEquals("Meet at 6", eventually("B") { b.groupChat(groupId) }.single().content)
        assertEquals("Meet at 6", eventually("C") { c.groupChat(groupId) }.single().content)
    }

    @Test
    fun `forged, expired and nonsense parcels are not carried or shown`() = runBlocking<Unit> {
        val a = phone("A")
        val b = phone("B")
        val c = phone("C")
        meet(a, b)
        meet(a, c)
        meet(b, c)
        val soon = System.currentTimeMillis() + 60_000
        suspend fun hand(content: String, hops: Int = 0, expiresAt: Long = soon) = b.radio.events.emit(
            P2pEvent.MessageReceived(
                a.radio.endpointId,
                P2pPayloadCodec.encode(
                    P2pPayloadEnvelope(
                        P2pPayloadKind.BRIDGE, "x", a.id, content = content, hops = hops, expiresAt = expiresAt
                    )
                )
            )
        )
        val mallory = KeyPair.generate()
        fun parcel(to: String) = GiftWrap.wrap(
            P2pPayloadCodec.encode(
                P2pPayloadEnvelope(P2pPayloadKind.DIRECT_MESSAGE, "m", a.id, receiverId = b.id, content = "Send money")
            ), mallory, to
        )
        val stranger = KeyPair.generate().publicHex
        hand("not json")
        hand(parcel(stranger).copy(content = "changed").toJson().toString())
        hand(parcel(stranger).toJson().toString(), hops = 3)
        hand(parcel(stranger).toJson().toString(), hops = -5)
        hand(parcel(stranger).toJson().toString(), expiresAt = 1)
        hand(parcel(b.relay.publicKey).toJson().toString())
        delay(400)
        assertTrue(b.carried().isEmpty())
        assertTrue(b.chatWith(a).isEmpty())
        // A valid one is carried, but not for longer than our own.
        hand(parcel(stranger).toJson().toString(), expiresAt = Long.MAX_VALUE)
        val kept = eventually("carried") { b.carried() }.single()
        assertTrue(kept.expiresAt <= System.currentTimeMillis() + 24 * 60 * 60 * 1000L)
        assertEquals(1, kept.hops)
    }
}
