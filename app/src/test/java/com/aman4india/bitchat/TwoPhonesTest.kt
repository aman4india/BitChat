package com.aman4india.bitchat

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aman4india.bitchat.data.media.MediaStorage
import com.aman4india.bitchat.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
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
    fun `the first message to a private profile arrives in one conversation`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val hidden = phone("Priya", sharesProfile = false)
        meet(aman, hidden)
        assertEquals(hidden.radio.endpointId, aman.users.getPeers().first().single().id)

        // The chat was opened while only the endpoint id was known.
        aman.messages.sendDirect(hidden.radio.endpointId, "Who's this?", MessageType.TEXT)
        assertEquals("Who's this?", eventually("arrival") { hidden.chatWith(aman) }.single().content)
        eventually("conversation moved") { aman.chatWith(hidden) }
        val peer = aman.users.getPeers().first().single()
        assertEquals(hidden.id, peer.id)
        assertEquals(DEFAULT_DISPLAY_NAME, peer.name)
        assertEquals(hidden.id, aman.users.observePeer(hidden.radio.endpointId).first()?.id)
    }

    @Test
    fun `a message that failed out of range is sent when they meet again`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        meet(aman, priya)
        aman.messages.sendDirect(priya.id, "One", MessageType.TEXT)
        eventually("first") { priya.chatWith(aman) }

        aman.radio.part(priya.radio)
        eventually("out of range") { aman.knows(priya)?.endpointId == null }
        aman.messages.sendDirect(priya.id, "Two", MessageType.TEXT)
        eventually("failure") { aman.chatWith(priya).last().deliveryStatus == DeliveryStatus.FAILED }

        meet(aman, priya)
        priya.messages.connect(aman.id)
        eventually("resend") { priya.chatWith(aman).size == 2 }
        assertEquals(listOf("One", "Two"), priya.chatWith(aman).map { it.content })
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
