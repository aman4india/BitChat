package com.aman4india.backrow

import android.app.Application
import com.aman4india.backrow.domain.model.AddFriendResult
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.MessageType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RemoveAndBlockTest {
    private val internet = FakeInternet()
    private val phones = mutableListOf<TestPhone>()

    private fun phone(name: String, isOnline: Boolean = true) =
        TestPhone(name, internet = internet.takeIf { isOnline }).also { phones += it }

    @After
    fun tearDown() = phones.forEach { it.close() }

    private suspend fun befriend(a: TestPhone, b: TestPhone) {
        a.messages.addFriend(b.link)
        eventually("friends") { b.knows(a)?.relayKey != null && a.knows(b)?.pendingInvite == null }
    }

    private suspend fun meet(a: TestPhone, b: TestPhone) {
        a.radio.meet(b.radio)
        eventually("met") { a.knows(b)?.relayKey != null && b.knows(a)?.relayKey != null }
    }

    private suspend fun TestPhone.write(to: TestPhone, text: String) = messages.sendDirect(to.id, text, MessageType.TEXT)

    /** Time for something to arrive that shouldn't. */
    private suspend fun wait() = delay(400)

    @Test
    fun `a blocked person can't get through over the internet, and isn't told`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val ravi = phone("Ravi")
        befriend(aman, ravi)
        ravi.write(aman, "Before")
        eventually("before") { aman.chatWith(ravi) }

        aman.messages.setBlocked(ravi.id, true)
        ravi.write(aman, "After")
        ravi.messages.addFriend(aman.link)
        wait()
        assertEquals(listOf("Before"), aman.chatWith(ravi).map { it.content })
        assertEquals(DeliveryStatus.SENT, ravi.chatWith(aman).last().deliveryStatus)
        assertTrue(aman.knows(ravi)!!.isBlocked)

        aman.write(ravi, "Not while blocked")
        wait()
        assertEquals(1, aman.chatWith(ravi).size)
        aman.messages.setBlocked(ravi.id, false)
        ravi.write(aman, "Friends again?")
        assertTrue(eventually("unblocked") { aman.chatWith(ravi).any { it.content == "Friends again?" } })
    }

    @Test
    fun `a blocked person can't get through nearby either`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val ravi = phone("Ravi", isOnline = false)
        meet(aman, ravi)
        aman.messages.setBlocked(ravi.id, true)
        ravi.write(aman, "Hello?")
        ravi.statuses.post("At the cafe")
        aman.statuses.post("Free tonight")
        ravi.messages.createGroup("Trap", setOf(aman.id))
        wait()
        // Also after the link was made anew.
        aman.radio.part(ravi.radio)
        eventually("apart") { aman.knows(ravi)?.endpointId == null }
        aman.radio.meet(ravi.radio)
        eventually("back") { aman.radio.connectionState.value.connectedPeerIds }
        wait()
        assertTrue(aman.chatWith(ravi).isEmpty())
        assertEquals(listOf(aman.id), aman.statuses.observeRecent().first().map { it.userId })
        assertEquals(listOf(ravi.id), ravi.statuses.observeRecent().first().map { it.userId })
        assertTrue(aman.groups.observeGroupsForUser(aman.id).first().isEmpty())
        assertTrue(aman.knows(ravi)!!.isBlocked)
    }

    @Test
    fun `in a shared group only the blocked person goes quiet`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        befriend(aman, priya)
        befriend(aman, ravi)
        val group = aman.messages.createGroup("Trek", setOf(priya.id, ravi.id))!!
        eventually("group is known") { priya.groups.getGroup(group) != null && ravi.groups.getGroup(group) != null }
        aman.messages.setBlocked(ravi.id, true)

        ravi.messages.sendToGroup(group, "Hi all", MessageType.TEXT)
        priya.messages.sendToGroup(group, "Hello", MessageType.TEXT)
        eventually("Priya hears both") { priya.groupChat(group).size == 2 }
        eventually("Aman hears Priya") { aman.groupChat(group) }
        wait()
        assertEquals(listOf("Hello"), aman.groupChat(group).map { it.content })
        aman.messages.sendToGroup(group, "Saturday?", MessageType.TEXT)
        assertTrue(eventually("Ravi still gets group texts") { ravi.groupChat(group).any { it.content == "Saturday?" } })
    }

    @Test
    fun `a blocked phone still carries texts for others`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val ravi = phone("Ravi", isOnline = false)
        val chandra = phone("Chandra", isOnline = false)
        meet(aman, chandra)
        aman.radio.part(chandra.radio)
        eventually("apart") { aman.knows(chandra)?.endpointId == null && chandra.knows(aman)?.endpointId == null }
        meet(aman, ravi)
        meet(ravi, chandra)
        aman.messages.setBlocked(ravi.id, true)
        chandra.write(aman, "Through Ravi")
        assertEquals("Through Ravi", eventually("arrives") { aman.chatWith(chandra) }.single().content)
    }

    @Test
    fun `removing deletes the chat and shuts the door until someone adds again`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val ravi = phone("Ravi")
        befriend(aman, ravi)
        ravi.write(aman, "Hi")
        eventually("arrives") { aman.chatWith(ravi) }
        aman.messages.removePerson(ravi.id)
        assertNull(aman.knows(ravi))
        ravi.write(aman, "Still there?")
        wait()
        assertNull(aman.knows(ravi))
        assertTrue(aman.chatWith(ravi).isEmpty())

        // Ravi's phone still has Aman, and must ask again all the same.
        assertEquals(AddFriendResult.ALREADY_FRIENDS, ravi.messages.addFriend(aman.link))
        eventually("back") { aman.knows(ravi) }
        ravi.write(aman, "Sorry!")
        assertTrue(eventually("arrives again") { aman.chatWith(ravi).any { it.content == "Sorry!" } })
    }

    @Test
    fun `someone removed while nearby is forgotten when they leave`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val ravi = phone("Ravi", isOnline = false)
        meet(aman, ravi)
        aman.messages.removePerson(ravi.id)
        assertNull(aman.knows(ravi)?.relayKey)
        aman.radio.part(ravi.radio)
        assertTrue(eventually("forgotten") { aman.knows(ravi) == null })
    }

    @Test
    fun `a removed group member stays reachable in the group`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val ravi = phone("Ravi")
        befriend(aman, ravi)
        val group = aman.messages.createGroup("Trek", setOf(ravi.id))!!
        eventually("group is known") { ravi.groups.getGroup(group) }
        aman.messages.removePerson(ravi.id)
        assertEquals(false, aman.knows(ravi)?.relayKeyFromOwner)
        ravi.messages.sendToGroup(group, "Hi", MessageType.TEXT)
        eventually("group text") { aman.groupChat(group) }
        aman.messages.sendToGroup(group, "Hey", MessageType.TEXT)
        assertTrue(eventually("reply") { ravi.groupChat(group).size == 2 })
    }

    @Test
    fun `scanning a blocked person's code unblocks them`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val ravi = phone("Ravi")
        befriend(aman, ravi)
        aman.messages.setBlocked(ravi.id, true)
        aman.messages.addFriend(ravi.link)
        assertEquals(false, aman.knows(ravi)?.isBlocked)
    }
}
