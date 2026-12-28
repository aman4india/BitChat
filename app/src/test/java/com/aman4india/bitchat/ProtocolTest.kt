package com.aman4india.bitchat

import com.aman4india.bitchat.data.media.MediaStorage
import com.aman4india.bitchat.domain.model.DeliveryStatus.DELIVERED
import com.aman4india.bitchat.domain.model.DeliveryStatus.FAILED
import com.aman4india.bitchat.domain.model.DeliveryStatus.PENDING
import com.aman4india.bitchat.domain.model.DeliveryStatus.READ
import com.aman4india.bitchat.domain.model.DeliveryStatus.SENT
import com.aman4india.bitchat.domain.model.DiscoveryProfile
import com.aman4india.bitchat.domain.model.DiscoveryProfileCodec
import com.aman4india.bitchat.domain.model.canAdvanceTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun `endpoint names survive a round trip`() {
        val profile = DiscoveryProfile("Priya", 24, "At the cafe", "0f8fad5b-d9cb-469f-a165-70867728950e")
        assertEquals(profile, DiscoveryProfileCodec.decode(DiscoveryProfileCodec.encode(profile)))
    }

    @Test
    fun `endpoint names stay inside Nearby's 131 byte limit`() {
        val encoded = DiscoveryProfileCodec.encode(
            DiscoveryProfile("प्रिया ".repeat(20), 999, "नमस्ते 👋".repeat(20), "0f8fad5b-d9cb-469f-a165-70867728950e")
        )
        assertTrue(encoded.toByteArray().size <= 131)
        val decoded = DiscoveryProfileCodec.decode(encoded)!!
        assertEquals("0f8fad5b-d9cb-469f-a165-70867728950e", decoded.userId)
        assertFalse('\uFFFD' in decoded.name + decoded.about)
    }

    @Test
    fun `endpoint names from other apps are ignored`() {
        assertNull(DiscoveryProfileCodec.decode("Pixel 8"))
    }

    @Test
    fun `receipts never move a message backwards`() {
        assertTrue(PENDING.canAdvanceTo(SENT))
        assertTrue(FAILED.canAdvanceTo(DELIVERED))
        assertTrue(SENT.canAdvanceTo(READ))
        assertFalse(DELIVERED.canAdvanceTo(SENT))
        assertFalse(READ.canAdvanceTo(DELIVERED))
        assertFalse(SENT.canAdvanceTo(FAILED))
    }

    @Test
    fun `received file names cannot leave the media folder`() {
        assertEquals("passwd", MediaStorage.safeFileName("../../etc/passwd"))
        assertEquals("evil.txt", MediaStorage.safeFileName("..\\..\\evil.txt"))
        assertEquals("file", MediaStorage.safeFileName(".."))
        assertEquals("notes.pdf", MediaStorage.safeFileName("notes.pdf"))
    }
}
