package com.aman4india.backrow

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.data.nostr.KeyPair
import com.aman4india.backrow.domain.model.FriendLink
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real app opened from a link by someone who has only just installed it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = BackRowApplication::class, qualifiers = "w400dp-h860dp-xhdpi")
class FriendLinkAppTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun waitFor(text: String) {
        repeat(150) {
            compose.mainClock.advanceTimeBy(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(20)
        }
        throw AssertionError("Never showed: $text")
    }

    @Test
    fun `a link waits for the profile, then adds the friend and opens the chat`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Tests must never contact the public relays.
        app.getSharedPreferences("identity", Context.MODE_PRIVATE).edit().putBoolean("internet_enabled", false).commit()
        val link = FriendLink("0b9c1a52-6a35-4c0e-9a5c-0d5f1f9e2b11", "Priya", KeyPair.generate().publicHex, "cd".repeat(16))
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.toString()), app, MainActivity::class.java)
        // Scanning never settles, so step the clock by hand.
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch<MainActivity>(intent).use {
            waitFor("Name")
            compose.onNodeWithText("Name").performTextInput("Aman")
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithText("Create profile").performScrollTo().performClick()
            waitFor("Add Priya?")
            compose.onNodeWithText("Add friend").performClick()
            waitFor("Priya")
            waitFor("Waiting for their phone")
        }
    }
}
