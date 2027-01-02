package com.aman4india.backrow

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.domain.model.ClassCode
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.P2pPayloadCodec
import com.aman4india.backrow.domain.model.P2pPayloadEnvelope
import com.aman4india.backrow.domain.model.P2pPayloadKind
import com.aman4india.backrow.domain.repository.P2pEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Everyone here keeps the default of being hidden from strangers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ClassTest {
    private val internet = FakeInternet()
    private val phones = mutableListOf<TestPhone>()

    private fun phone(name: String, isOnline: Boolean = true) =
        TestPhone(name, sharesProfile = false, internet = internet.takeIf { isOnline }).also { phones += it }

    @After
    fun tearDown() = phones.forEach { it.close() }

    private suspend fun TestPhone.code(classId: String) = groups.getGroup(classId)?.classCode
    private suspend fun TestPhone.members(classId: String) = groups.getGroupMemberIds(classId).toSet()
    private suspend fun TestPhone.linkTo(classId: String) =
        ClassLink.find(ClassLink(code(classId)!!, "10-B", id, identity.keys.publicHex).toString())!!

    private suspend fun TestPhone.type(code: String) = messages.joinClass(ClassLink.find(code)!!)
    private suspend fun TestPhone.say(classId: String, text: String) = messages.sendToGroup(classId, text, MessageType.TEXT)
    private suspend fun TestPhone.texts(classId: String) = groupChat(classId).map { it.content }

    private fun ids(vararg people: TestPhone) = people.map { it.id }.toSet()

    /** Time for something to arrive that shouldn't. */
    private suspend fun wait() = delay(500)

    @Test
    fun `typing the code next to a classmate is enough`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        val classId = aman.messages.createClass("10-B")!!
        // Already connected as strangers by the time she types it.
        aman.radio.meet(priya.radio)
        eventually("link") { priya.radio.connectionState.value.connectedPeerIds }
        wait()
        assertNull(priya.knows(aman))
        assertNull(aman.knows(priya))

        assertNull(priya.type(ClassCode.display(aman.code(classId)!!).lowercase()))
        eventually("in") { priya.groups.getGroup(classId) }
        assertEquals("10-B", priya.groups.getGroup(classId)?.name)
        assertEquals(aman.id, priya.groups.getGroup(classId)?.createdByUserId)
        assertTrue(priya.groups.getJoins().isEmpty())
        eventually("names") { priya.knows(aman)?.name == "Aman" && aman.knows(priya)?.name == "Priya" }

        priya.say(classId, "Hi all")
        aman.say(classId, "Welcome")
        eventually("both ways") { aman.texts(classId).size == 2 && priya.texts(classId).size == 2 }
        assertEquals(classId, priya.type(aman.code(classId)!!))
    }

    @Test
    fun `the code never crosses the air, and a wrong one opens nothing`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        val ravi = phone("Ravi", isOnline = false)
        val classId = aman.messages.createClass("10-B")!!
        val code = aman.code(classId)!!
        val wrong = (if (code[0] == 'A') "B" else "A") + code.drop(1)
        ravi.type(wrong)
        aman.radio.meet(ravi.radio)
        wait()
        assertEquals(ids(aman), aman.members(classId))
        assertEquals(1, ravi.groups.getJoins().size)
        // Nothing that says who they are, or what they were looking for.
        assertTrue((aman.radio.sent + ravi.radio.sent).none { m -> listOf(aman.id, ravi.id, "Aman", "Ravi", code, wrong, "10-B").any { it in m } })

        aman.radio.meet(priya.radio)
        priya.type(code)
        eventually("in") { priya.groups.getGroup(classId) }
        // Only the finished list contains it, and that goes to people who have the code already.
        assertTrue(priya.radio.sent.filter { P2pPayloadCodec.decode(it)?.kind != P2pPayloadKind.GROUP_SYNC }.none { code in it })
        assertNull(ravi.groups.getGroup(classId))
    }

    @Test
    fun `a link works from anywhere, and the others hear about it`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        val classId = aman.messages.createClass("10-B")!!
        priya.messages.joinClass(aman.linkTo(classId))
        eventually("Priya is in") { priya.groups.getGroup(classId) }
        // Not only the one who started it can let people in.
        ravi.messages.joinClass(priya.linkTo(classId))
        eventually("everyone") { phones.all { it.members(classId) == ids(aman, priya, ravi) } }
        ravi.say(classId, "Made it")
        eventually("arrives") { aman.texts(classId) == listOf("Made it") && priya.texts(classId) == listOf("Made it") }
        assertEquals("Ravi", aman.knows(ravi)?.name)
        assertEquals(aman.id, ravi.groups.getGroup(classId)?.createdByUserId)
    }

    @Test
    fun `a link waits until the other phone is back online`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val classId = aman.messages.createClass("10-B")!!
        aman.relay.goOnline(false)
        priya.messages.joinClass(aman.linkTo(classId))
        wait()
        assertEquals(1, priya.groups.getJoins().size)
        aman.relay.goOnline(true)
        assertEquals("10-B", eventually("in") { priya.groups.getGroup(classId) }.name)
    }

    @Test
    fun `a link works offline through a stranger in between`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val stranger = phone("Stranger", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        val classId = aman.messages.createClass("10-B")!!
        aman.radio.meet(stranger.radio)
        stranger.radio.meet(priya.radio)
        priya.messages.joinClass(aman.linkTo(classId))
        eventually("in") { priya.groups.getGroup(classId) }
        priya.say(classId, "Hello from block C")
        eventually("arrives") { aman.texts(classId) }
        assertTrue(stranger.users.getPeers().first().isEmpty())
        assertTrue(aman.users.getPeers().first().none { it.name == "Stranger" })
    }

    @Test
    fun `people who join through different classmates at once end up in one list`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        val classId = aman.messages.createClass("10-B")!!
        val code = aman.code(classId)!!
        aman.radio.meet(priya.radio)
        priya.type(code)
        eventually("Priya is in") { priya.groups.getGroup(classId) }
        aman.radio.part(priya.radio)
        eventually("apart") { aman.knows(priya)?.endpointId == null && priya.knows(aman)?.endpointId == null }

        val ravi = phone("Ravi", isOnline = false)
        val meera = phone("Meera", isOnline = false)
        aman.radio.meet(ravi.radio)
        priya.radio.meet(meera.radio)
        ravi.type(code)
        meera.type(code)
        eventually("both are in") { ravi.groups.getGroup(classId) != null && meera.groups.getGroup(classId) != null }
        assertFalse(meera.id in aman.members(classId))

        aman.radio.meet(priya.radio)
        assertTrue(eventually("lists are merged") { listOf(aman, priya).all { it.members(classId) == ids(aman, priya, ravi, meera) } })
    }

    @Test
    fun `a text from a classmate nobody told us about still counts`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        val classId = aman.messages.createClass("10-B")!!
        priya.messages.joinClass(aman.linkTo(classId))
        eventually("Priya is in") { priya.groups.getGroup(classId) }
        priya.relay.goOnline(false)
        ravi.messages.joinClass(aman.linkTo(classId))
        eventually("Ravi is in") { ravi.groups.getGroup(classId) }
        ravi.say(classId, "First day!")
        eventually("sent") { ravi.groupChat(classId).single().deliveryStatus == DeliveryStatus.SENT }
        // Relays may lose anything, such as the word that he joined.
        internet.items.update { items ->
            items.map { if (it.to != priya.relay.publicKey || "First day!" in it.body) it else FakeInternet.Item(it.from, "lost", it.body) }
        }
        priya.relay.goOnline(true)
        assertEquals(listOf("First day!"), eventually("arrives") { priya.texts(classId) })
        assertEquals("Ravi", priya.knows(ravi)?.name)
    }

    @Test
    fun `someone who is removed is out for good`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        val classId = aman.messages.createClass("10-B")!!
        val oldLink = aman.linkTo(classId)
        for (friend in listOf(priya, ravi)) friend.messages.joinClass(oldLink)
        eventually("everyone") { phones.all { it.members(classId) == ids(aman, priya, ravi) } }

        // Only whoever started the class can do this.
        priya.messages.removeFromClass(classId, ravi.id)
        priya.messages.renewClassCode(classId)
        assertEquals(oldLink.code, priya.code(classId))
        assertEquals(3, priya.members(classId).size)

        aman.messages.removeFromClass(classId, ravi.id)
        val newCode = aman.code(classId)!!
        assertNotEquals(oldLink.code, newCode)
        eventually("Priya has the new code") { priya.code(classId) == newCode }
        eventually("Ravi knows") { ravi.id !in ravi.members(classId) }
        assertNull(ravi.code(classId))
        assertTrue(internet.items.value.filter { it.to == ravi.relay.publicKey }.none { newCode in it.body })

        ravi.messages.joinClass(oldLink)
        ravi.radio.meet(priya.radio)
        priya.say(classId, "Just us")
        eventually("arrives") { aman.texts(classId) }
        wait()
        assertEquals(ids(aman, priya), aman.members(classId))
        assertEquals(ids(aman, priya), priya.members(classId))
        assertTrue(ravi.texts(classId).isEmpty())
        // Unless he is given the new one.
        ravi.messages.joinClass(aman.linkTo(classId))
        assertTrue(eventually("back in") { ravi.id in ravi.members(classId) && ravi.id in aman.members(classId) })
    }

    @Test
    fun `leaving sticks, even when someone missed it`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        val classId = aman.messages.createClass("10-B")!!
        for (friend in listOf(priya, ravi)) friend.messages.joinClass(aman.linkTo(classId))
        eventually("everyone") { phones.all { it.members(classId) == ids(aman, priya, ravi) } }
        // Priya hears nothing of it.
        wait()
        priya.relay.goOnline(false)
        fun toPriya() = internet.items.value.count { it.from == ravi.relay.publicKey && it.to == priya.relay.publicKey }
        val before = toPriya()
        ravi.messages.leaveGroup(classId)
        eventually("Aman knows") { ravi.id !in aman.members(classId) }
        assertTrue(eventually("word to Priya is on its way") { toPriya() > before })
        internet.items.update { items ->
            items.map {
                if (it.from == ravi.relay.publicKey && it.to == priya.relay.publicKey) FakeInternet.Item(it.from, "lost", it.body) else it
            }
        }

        priya.relay.goOnline(true)
        wait()
        assertTrue(ravi.id in priya.members(classId))

        priya.say(classId, "Ravi, are you there?")
        eventually("Ravi corrects her") { ravi.id !in priya.members(classId) }
        // Her older list is merged nowhere, and she no longer shows up for him nearby.
        priya.radio.meet(aman.radio)
        ravi.radio.meet(priya.radio)
        wait()
        assertTrue(ravi.texts(classId).isEmpty())
        assertNull(priya.knows(ravi)?.endpointId)
        assertNull(ravi.groups.getGroup(classId))
        assertEquals(ids(aman, priya), aman.members(classId))
    }

    @Test
    fun `whoever claims to be a classmate without proof gets and changes nothing`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        val mallory = phone("Mallory", isOnline = false)
        val classId = aman.messages.createClass("10-B")!!
        aman.radio.meet(priya.radio)
        priya.type(aman.code(classId)!!)
        eventually("Priya is in") { priya.groups.getGroup(classId) }
        aman.radio.part(priya.radio)
        eventually("apart") { aman.knows(priya)?.endpointId == null }

        aman.radio.meet(mallory.radio)
        eventually("link") { aman.radio.connectionState.value.connectedPeerIds }
        suspend fun claim(payload: P2pPayloadEnvelope) =
            aman.radio.events.emit(P2pEvent.MessageReceived(mallory.radio.endpointId, P2pPayloadCodec.encode(payload)))
        val before = aman.radio.sent.size
        // Mallory knows Priya's id, and has copied the proofs her phone sent on another link.
        priya.radio.sent.mapNotNull(P2pPayloadCodec::decode).filter { it.kind == P2pPayloadKind.PROOF }.forEach { claim(it) }
        claim(P2pPayloadEnvelope(P2pPayloadKind.PROFILE_SHARE, "x", priya.id, displayName = "Priya", relayKey = priya.relay.publicKey))
        claim(P2pPayloadEnvelope(P2pPayloadKind.CLASS_JOIN, "x", mallory.id, relayKey = mallory.relay.publicKey, classProof = "00"))
        claim(
            P2pPayloadEnvelope(
                P2pPayloadKind.GROUP_SYNC, "x", priya.id, groupId = classId, groupName = "Mine now",
                memberIds = listOf(mallory.id), timestamp = System.currentTimeMillis() + 60_000
            )
        )
        wait()
        // And she can't just send back Aman's own proofs.
        aman.radio.sent.mapNotNull(P2pPayloadCodec::decode).filter { it.kind == P2pPayloadKind.PROOF }.forEach { claim(it) }
        wait()
        assertEquals("10-B", aman.groups.getGroup(classId)?.name)
        assertEquals(ids(aman, priya), aman.members(classId))
        assertTrue(aman.radio.sent.drop(before).none { m -> "Aman" in m || "10-B" in m || aman.code(classId)!! in m })
    }

    @Test
    fun `friends stay hidden from others but find each other nearby`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        val ravi = phone("Ravi", isOnline = false)
        aman.radio.meet(priya.radio)
        aman.radio.meet(ravi.radio)
        aman.messages.addFriend(priya.link)
        eventually("friends") { priya.knows(aman)?.endpointId != null && aman.knows(priya)?.endpointId != null }
        aman.statuses.post("In the library")
        eventually("status") { priya.statuses.observeRecent().first() }
        wait()
        assertTrue(ravi.users.getPeers().first().isEmpty())
        assertTrue(ravi.statuses.observeRecent().first().isEmpty())

        aman.radio.part(priya.radio)
        eventually("apart") { aman.knows(priya)?.endpointId == null && priya.knows(aman)?.endpointId == null }
        aman.radio.meet(priya.radio)
        assertTrue(eventually("recognised") { aman.knows(priya)?.endpointId != null && priya.knows(aman)?.endpointId != null })
    }

    @Test
    fun `codes and links survive typing and messengers`() {
        val code = ClassCode.create()
        assertEquals(code, ClassCode.parse(" ${ClassCode.display(code).lowercase().replace(' ', '-')}\n"))
        for (bad in listOf("", "K7M2Q", "K7M2QXPD0", "K7M2QXPD44")) assertNull(bad, ClassCode.parse(bad))
        assertEquals(500, List(500) { ClassCode.create() }.toSet().size)

        val link = ClassLink("K7M2QXPD4", "प्रिया's 10-B & Co", "0b9c1a52-6a35-4c0e-9a5c-0d5f1f9e2b11", "ab".repeat(32))
        assertEquals(link, ClassLink.find("Join on BackRow: $link.\n\nThanks!"))
        assertEquals(link, ClassLink.find("($link)"))
        assertEquals(ClassLink("K7M2QXPD4"), ClassLink.find("k7m 2qx pd4"))
        assertNull(ClassLink.find("backrow://class?n=x"))
        assertNull(ClassLink.find("backrow://friend?c=K7M2QXPD4"))
        // Half a host is no host.
        assertNull(ClassLink.find(link.copy(hostKey = "xyz").toString())?.hostId)
    }

    @Test
    fun `tapping a class link opens BackRow`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ClassLink("K7M2QXPD4", "10-B").toString())).addCategory(Intent.CATEGORY_BROWSABLE)
        assertEquals(MainActivity::class.java.name, app.packageManager.resolveActivity(intent, 0)?.activityInfo?.name)
    }
}
