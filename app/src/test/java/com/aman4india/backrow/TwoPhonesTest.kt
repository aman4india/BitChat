package com.aman4india.backrow

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.data.media.MediaStorage
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.MessageType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TwoPhonesTest {
    private val phones = mutableListOf<TestPhone>()

    private fun phone(name: String, sharesProfile: Boolean = true) =
        TestPhone(name, sharesProfile).also { phones += it }

    @After
    fun tearDown() = phones.forEach { it.close() }

    private suspend fun meet(a: TestPhone, b: TestPhone) {
        a.radio.meet(b.radio)
        eventually("discovery") { a.users.findPeer(b.radio.endpointId) != null && b.users.findPeer(a.radio.endpointId) != null }
    }

    @Test
    fun `a message is delivered, then read, and keeps the sender's name`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)

        aman.messages.sendDirect(priya.id, "Hello", MessageType.TEXT)
        val received = eventually("arrival") { priya.chatWith(aman) }.single()
        assertEquals("Hello", received.content)
        eventually("delivery receipt") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.DELIVERED }
        assertEquals(1, priya.messages.getUnreadCounts(priya.id).first().single().count)

        priya.messages.markDirectRead(aman.id)
        eventually("read receipt") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.READ }
        assertTrue(priya.messages.getUnreadCounts(priya.id).first().isEmpty())
        assertEquals("Aman", priya.knows(aman)?.name)
    }

    @Test
    fun `someone hidden is seen only by the stranger they write to`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val ravi = phone("Ravi")
        val hidden = phone("Priya", sharesProfile = false)
        aman.radio.meet(hidden.radio)
        ravi.radio.meet(hidden.radio)
        eventually("Priya sees both") { hidden.knows(aman)?.relayKey != null && hidden.knows(ravi)?.relayKey != null }
        delay(300)
        assertTrue(aman.users.getPeers().first().isEmpty())
        assertTrue(hidden.radio.sent.none { "Priya" in it || hidden.id in it || hidden.relay.publicKey in it })

        hidden.messages.sendDirect(aman.id, "Is this seat free?", MessageType.TEXT)
        assertEquals("Is this seat free?", eventually("arrival") { aman.chatWith(hidden) }.single().content)
        assertEquals("Priya", eventually("name") { aman.knows(hidden) }.name)
        aman.messages.sendDirect(hidden.id, "Yes", MessageType.TEXT)
        eventually("answer") { hidden.chatWith(aman).size == 2 }
        assertTrue(ravi.users.getPeers().first().isEmpty())
    }

    @Test
    fun `a message written while someone is away is sent when they come back`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)
        aman.messages.sendDirect(priya.id, "One", MessageType.TEXT)
        eventually("first") { priya.chatWith(aman) }

        aman.radio.part(priya.radio)
        eventually("out of range") { aman.knows(priya)?.endpointId == null }
        aman.messages.sendDirect(priya.id, "Two", MessageType.TEXT)
        aman.messages.sendDirect(priya.id, "Three", MessageType.TEXT)
        delay(200)
        assertEquals(DeliveryStatus.PENDING, aman.chatWith(priya).last().deliveryStatus)

        // Nobody opens a chat or taps anything.
        aman.radio.meet(priya.radio)
        eventually("resend") { priya.chatWith(aman).size == 3 }
        eventually("receipts") { aman.chatWith(priya).all { it.deliveryStatus == DeliveryStatus.DELIVERED } }
        assertEquals(listOf("One", "Two", "Three"), priya.chatWith(aman).map { it.content })
    }

    @Test
    fun `a waiting message survives closing the app`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)
        eventually("introduction") { aman.radio.connectionState.value.connectedPeerIds }
        aman.radio.part(priya.radio)
        eventually("out of range") { aman.knows(priya)?.endpointId == null }
        aman.messages.sendDirect(priya.id, "Still there?", MessageType.TEXT)

        val reopened = TestPhone("Aman", restartOf = aman)
        reopened.radio.meet(priya.radio)
        assertEquals("Still there?", eventually("arrival") { priya.chatWith(aman) }.single().content)
    }

    @Test
    fun `a message lost with the link is sent again, and arrives once`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)
        aman.messages.sendDirect(priya.id, "One", MessageType.TEXT)
        eventually("first") { priya.chatWith(aman) }

        aman.radio.losesMessages = true
        aman.messages.sendDirect(priya.id, "Two", MessageType.TEXT)
        eventually("sent") { aman.chatWith(priya).last().deliveryStatus == DeliveryStatus.SENT }
        aman.radio.part(priya.radio)
        eventually("out of range") { aman.knows(priya)?.endpointId == null }
        aman.radio.losesMessages = false

        meet(aman, priya)
        eventually("resend") { aman.chatWith(priya).last().deliveryStatus == DeliveryStatus.DELIVERED }
        assertEquals(listOf("One", "Two"), priya.chatWith(aman).map { it.content })
    }

    @Test
    fun `everyone in range is connected at the same time`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val others = listOf("Bina", "Chetan", "Divya", "Esha").map(::phone)
        others.forEach { aman.radio.meet(it.radio) }
        eventually("all links") { aman.radio.connectionState.value.connectedPeerIds.size == 4 }

        for (other in others) eventually("met ${other.name}") { aman.knows(other) }
        others.forEach { aman.messages.sendDirect(it.id, "Hi ${it.name}", MessageType.TEXT) }
        for (other in others) {
            assertEquals("Hi ${other.name}", eventually("arrival") { other.chatWith(aman) }.single().content)
        }
    }

    @Test
    fun `a group member who was away gets the message later`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val ravi = phone("Ravi")
        meet(aman, priya)
        meet(aman, ravi)
        val groupId = aman.messages.createGroup("Trek", setOf(priya.id, ravi.id))!!
        eventually("group appears") { ravi.groups.getGroup(groupId) }

        aman.radio.part(ravi.radio)
        eventually("out of range") { aman.knows(ravi)?.endpointId == null }
        aman.messages.sendToGroup(groupId, "Meet at 6", MessageType.TEXT)
        eventually("Priya has it") { priya.groupChat(groupId) }
        assertTrue(ravi.groupChat(groupId).isEmpty())

        meet(aman, ravi)
        assertEquals("Meet at 6", eventually("Ravi has it") { ravi.groupChat(groupId) }.single().content)
        assertEquals(1, priya.groupChat(groupId).size)
    }

    @Test
    fun `files keep their name and contents`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)
        val original = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "notes.txt")
        original.writeText("x".repeat(100_000))
        val stored = aman.media.import(Uri.fromFile(original))!!

        aman.messages.sendDirect(priya.id, stored.toString(), MessageType.FILE)
        val received = eventually("file") { priya.chatWith(aman) }.single()
        assertEquals("notes.txt", MediaStorage.originalName(received.content))
        assertEquals(100_000, File(Uri.parse(received.content).path!!).length())
    }

    @Test
    fun `deleting a chat deletes its files, and nothing else`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)
        val cache = ApplicationProvider.getApplicationContext<Application>().cacheDir
        val original = File(cache, "notes.txt").apply { writeText("notes") }
        fun file(content: String) = File(Uri.parse(content).path!!)
        suspend fun sendFile(send: suspend (String) -> Unit) =
            aman.media.import(Uri.fromFile(original))!!.toString().also { send(it) }

        val groupId = aman.messages.createGroup("Trek", setOf(priya.id))!!
        eventually("group appears") { priya.groups.getGroup(groupId) }
        val sent = sendFile { aman.messages.sendDirect(priya.id, it, MessageType.FILE) }
        val sentToGroup = sendFile { aman.messages.sendToGroup(groupId, it, MessageType.FILE) }
        val received = eventually("file") { priya.chatWith(aman) }.single().content
        val receivedInGroup = eventually("group file") { priya.groupChat(groupId) }.single().content
        // Another phone could name any file in a message.
        aman.media.delete(listOf(Uri.fromFile(original).toString(), "file:///", "", "https://example.com/a", "$sent/../../notes"))
        assertTrue(original.exists() && file(sent).exists())

        aman.messages.deleteDirectConversation(priya.id)
        assertFalse(file(sent).exists())
        assertTrue(file(sentToGroup).exists())
        assertTrue(file(received).exists())

        priya.messages.removePerson(aman.id)
        assertFalse(file(received).exists())
        assertTrue(file(receivedInGroup).exists())

        aman.messages.leaveGroup(groupId)
        assertFalse(file(sentToGroup).exists())
        assertTrue(original.exists())
    }

    @Test
    fun `group messages reach members and nobody else`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        val outsider = phone("Ravi")
        meet(aman, priya)
        meet(aman, outsider)
        aman.radio.connect(outsider.radio.endpointId)

        val groupId = aman.messages.createGroup("Trek", setOf(priya.id))!!
        eventually("group appears") { priya.groups.observeGroupsForUser(priya.id).first() }
        aman.messages.sendToGroup(groupId, "Meet at 6", MessageType.TEXT)
        assertEquals("Meet at 6", eventually("group message") { priya.groupChat(groupId) }.single().content)
        assertEquals("Trek", priya.groups.getGroup(groupId)?.name)

        aman.messages.updateGroupMembers(groupId, setOf(outsider.id))
        eventually("removal") { priya.id !in priya.groups.getGroupMemberIds(groupId) }
        eventually("addition") { outsider.groups.getGroup(groupId) }
        assertTrue(outsider.groupChat(groupId).isEmpty())
    }

    @Test
    fun `statuses are shared on connecting`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        aman.statuses.post("At the station")
        meet(aman, priya)
        priya.messages.connect(aman.id)
        val status = eventually("status") { priya.statuses.observeRecent().first() }.single()
        assertEquals("At the station" to aman.id, status.text to status.userId)
    }

    @Test
    fun `a peer cannot take over this phone's own identity`() = runBlocking<Unit> {
        val aman = phone("Aman")
        assertNull(aman.users.reconcilePeerIdentity("EP-X", stableId = aman.id, name = "Mallory"))
        delay(50)
        assertEquals("Aman", aman.users.getLocalUser()?.name)
    }
}
