package com.aman4india.bitchat

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.aman4india.bitchat.data.nostr.KeyPair
import com.aman4india.bitchat.domain.model.AddFriendResult
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.FriendLink
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.ui.friend.qrMatrix
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** People who have never been near each other, and only have a code or link. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FriendTest {
    private val internet = FakeInternet()
    private val phones = mutableListOf<TestPhone>()

    private fun phone(name: String, isOnline: Boolean = true) =
        TestPhone(name, internet = internet.takeIf { isOnline }).also { phones += it }

    @After
    fun tearDown() = phones.forEach { it.close() }

    private suspend fun scan(by: TestPhone, code: TestPhone) =
        by.messages.addFriend(FriendLink.find(code.link.toString())!!)

    @Test
    fun `scanning one code makes both friends, who can then chat`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        assertEquals(AddFriendResult.ADDED, scan(by = aman, code = priya))
        eventually("Priya has Aman") { priya.knows(aman)?.relayKey == aman.relay.publicKey }
        assertEquals("Aman", priya.knows(aman)?.name)
        assertEquals("Priya", aman.knows(priya)?.name)
        eventually("confirmed") { aman.knows(priya)?.pendingInvite == null }

        priya.messages.sendDirect(aman.id, "Got you!", MessageType.TEXT)
        eventually("arrives") { aman.chatWith(priya) }
        aman.messages.sendDirect(priya.id, "Hi!", MessageType.TEXT)
        eventually("delivered") { aman.chatWith(priya).any { it.content == "Hi!" && it.deliveryStatus == DeliveryStatus.DELIVERED } }
        assertEquals(AddFriendResult.ALREADY_FRIENDS, scan(by = aman, code = priya))
    }

    @Test
    fun `a text written before the friend is online arrives with the introduction`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        priya.relay.goOnline(false)
        aman.relay.goOnline(false)
        scan(by = aman, code = priya)
        aman.messages.sendDirect(priya.id, "It's me", MessageType.TEXT)
        aman.relay.goOnline(true)
        eventually("on the relay") { aman.chatWith(priya).single().deliveryStatus == DeliveryStatus.SENT }
        // Relays promise nothing about order or keeping everything.
        internet.items.value = internet.items.value.map {
            if ("DIRECT_MESSAGE" in it.body) it else FakeInternet.Item(it.from, "lost", it.body)
        }
        priya.relay.goOnline(true)
        assertEquals("It's me", eventually("arrives") { priya.chatWith(aman) }.single().content)
        assertTrue(eventually("confirmed") { aman.knows(priya)?.pendingInvite == null })
    }

    @Test
    fun `works through a phone in between, without internet`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val bela = phone("Bela", isOnline = false)
        val chandra = phone("Chandra", isOnline = false)
        aman.radio.meet(bela.radio)
        bela.radio.meet(chandra.radio)
        eventually("line is up") { aman.knows(bela)?.relayKey != null && chandra.knows(bela)?.relayKey != null }
        scan(by = aman, code = chandra)
        eventually("Chandra has Aman") { chandra.knows(aman)?.relayKey == aman.relay.publicKey }
        assertTrue(eventually("confirmed") { aman.knows(chandra)?.pendingInvite == null })
    }

    @Test
    fun `both scanning each other is fine too`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        aman.relay.goOnline(false)
        priya.relay.goOnline(false)
        scan(by = aman, code = priya)
        scan(by = priya, code = aman)
        aman.relay.goOnline(true)
        priya.relay.goOnline(true)
        assertTrue(eventually("confirmed") {
            aman.knows(priya)?.pendingInvite == null && priya.knows(aman)?.pendingInvite == null
        })
    }

    @Test
    fun `strangers without a valid code are ignored`() = runBlocking<Unit> {
        val priya = phone("Priya")
        val oldLink = priya.link
        val aman = phone("Aman")
        // Knows the key, for example from carrying messages, but guessed the invite.
        aman.messages.addFriend(oldLink.copy(invite = "0".repeat(32)))
        val ravi = phone("Ravi")
        priya.identity.renewInvite()
        ravi.messages.addFriend(oldLink)
        aman.messages.sendDirect(priya.id, "Hi", MessageType.TEXT)
        delay(400)
        assertNull(priya.knows(aman))
        assertNull(priya.knows(ravi))
        assertTrue(priya.chatWith(aman).isEmpty())
        // The new code gets through where the old one didn't.
        assertEquals(AddFriendResult.ADDED, ravi.messages.addFriend(priya.link))
        assertNotNull(eventually("added") { priya.knows(ravi) })
    }

    @Test
    fun `nobody can take the place of a friend`() = runBlocking<Unit> {
        val aman = phone("Aman")
        val priya = phone("Priya")
        scan(by = aman, code = priya)
        eventually("friends") { priya.knows(aman) }
        val impostor = KeyPair.generate().publicHex
        assertEquals(AddFriendResult.DIFFERENT_KEY, aman.messages.addFriend(priya.link.copy(key = impostor)))

        val claim = P2pPayloadEnvelope(
            P2pPayloadKind.FRIEND_REQUEST, "x", aman.id, displayName = "Aman", invite = priya.link.invite
        )
        internet.items.value += FakeInternet.Item(impostor, priya.relay.publicKey, P2pPayloadCodec.encode(claim))
        // Not even as Priya herself, or under an id that Nearby will hand to someone else.
        for (id in listOf(priya.id, "EP12")) internet.items.value += FakeInternet.Item(
            impostor, priya.relay.publicKey, P2pPayloadCodec.encode(claim.copy(senderId = id))
        )
        delay(300)
        assertEquals(priya.relay.publicKey, aman.knows(priya)?.relayKey)
        assertEquals(aman.relay.publicKey, priya.knows(aman)?.relayKey)
        assertEquals(1, priya.users.getPeers().first().size)
        assertNull(priya.users.getLocalUser()?.relayKey)
        assertEquals(AddFriendResult.YOURSELF, aman.messages.addFriend(aman.link))
    }

    @Test
    fun `friends found by code also recognise each other nearby`() = runBlocking<Unit> {
        val aman = phone("Aman", isOnline = false)
        val priya = phone("Priya", isOnline = false)
        scan(by = aman, code = priya)
        aman.messages.sendDirect(priya.id, "See you there", MessageType.TEXT)
        aman.radio.meet(priya.radio)
        eventually("arrives") { priya.chatWith(aman) }
        eventually("confirmed") { aman.knows(priya)?.pendingInvite == null }
        assertEquals(1, aman.users.getPeers().first().size)
    }

    @Test
    fun `a link survives messengers, and rubbish is refused`() {
        val link = FriendLink("0b9c1a52-6a35-4c0e-9a5c-0d5f1f9e2b11", "प्रिया & Co + 100%", "ab".repeat(32), "cd".repeat(16))
        assertEquals(link, FriendLink.find("Add me on BitChat: $link.\n\nThanks!"))
        assertEquals(link, FriendLink.find("($link)"))
        assertEquals("A B", FriendLink.find(link.copy(name = "A\nB").toString())?.name)
        for (bad in listOf("", "https://example.com", "bitchat-friend://add?n=x", link.copy(id = "AB12").toString(),
            link.copy(key = "xyz").toString(), link.copy(invite = "12").toString())) assertNull(bad, FriendLink.find(bad))
    }

    @Test
    fun `the code on screen can be read back`() {
        val link = FriendLink("0b9c1a52-6a35-4c0e-9a5c-0d5f1f9e2b11", "ि".repeat(40), "ab".repeat(32), "cd".repeat(16)).toString()
        val code = qrMatrix(link)
        val scale = 4
        val border = 4
        val side = (code.width + 2 * border) * scale
        val pixels = IntArray(side * side) { i ->
            val x = (i % side) / scale - border
            val y = (i / side) / scale - border
            if (x in 0 until code.width && y in 0 until code.height && code[x, y]) 0xFF14163A.toInt() else -1
        }
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
        assertEquals(link, QRCodeReader().decode(image).text)
    }

    @Test
    fun `tapping a link opens BitChat`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val link = FriendLink("a".repeat(36), "Aman", "ab".repeat(32), "cd".repeat(16))
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.toString())).addCategory(Intent.CATEGORY_BROWSABLE)
        assertEquals(MainActivity::class.java.name, app.packageManager.resolveActivity(intent, 0)?.activityInfo?.name)
    }
}
