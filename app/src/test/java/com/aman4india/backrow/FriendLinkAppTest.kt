package com.aman4india.backrow

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.data.nostr.KeyPair
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.FriendLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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

    private fun agreeToTerms() {
        waitFor("Terms of use")
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.onNodeWithText("I'm 18 or older and I agree to these terms").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Continue").performClick()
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
            agreeToTerms()
            waitFor("Name")
            compose.onNodeWithText("Name").performTextInput("Aman")
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithText("Create profile").performScrollTo().performClick()
            waitFor("Add Priya?")
            compose.onNodeWithText("Add friend").performClick()
            waitFor("Priya")
            waitFor("Waiting for their phone")
            compose.mainClock.advanceTimeBy(1_000)

            // Report her, and block her with it.
            compose.onNodeWithContentDescription("More").performClick()
            waitFor("Report")
            compose.onNodeWithText("Report").performSemanticsAction(SemanticsActions.OnClick)
            waitFor("Also block Priya")
            compose.onNodeWithText("Spam or scam").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithText("Continue to email").performSemanticsAction(SemanticsActions.OnClick)
            waitFor("BackRow")
            val email = shadowOf(app).nextStartedActivity
            assertEquals(Intent.ACTION_SENDTO, email.action)
            val body = Uri.decode(email.dataString)
            assertTrue(body, body.startsWith("mailto:") && "Spam or scam" in body && link.id in body && link.key in body)
            compose.onNodeWithContentDescription("People").performClick()
            waitFor("Blocked")
        }
        // Agreeing once is enough.
        compose.mainClock.advanceTimeBy(1_000)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
            waitFor("BackRow")
            compose.onNodeWithText("Terms of use").assertDoesNotExist()
        }
    }

    @Test
    fun `a class link leads to waiting for a classmate, and a class can be started`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("identity", Context.MODE_PRIVATE).edit().putBoolean("internet_enabled", false).commit()
        val link = ClassLink("K7M2QXPD4", "BSc Physics", "0b9c1a52-6a35-4c0e-9a5c-0d5f1f9e2b11", KeyPair.generate().publicHex)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.toString()), app, MainActivity::class.java)
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch<MainActivity>(intent).use {
            agreeToTerms()
            waitFor("Name")
            compose.onNodeWithText("Name").performTextInput("Aman")
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithText("Create profile").performScrollTo().performClick()
            waitFor("Join BSc Physics?")
            compose.onAllNodesWithText("Join class").onLast().performClick()
            waitFor("Joining BSc Physics")
            // Touches are ignored while the screens are still changing places.
            compose.mainClock.advanceTimeBy(1_000)

            compose.onNodeWithContentDescription("New").performClick()
            waitFor("Join or start a class")
            compose.onNodeWithText("Join or start a class").performSemanticsAction(SemanticsActions.OnClick)
            waitFor("Class name")
            compose.onNodeWithText("Class name").performScrollTo().performTextInput("DBMS lab")
            compose.mainClock.advanceTimeBy(300)
            compose.onNodeWithText("Start class").performScrollTo().performClick()
            waitFor("Only you so far. Share the class code.")
            compose.onNodeWithContentDescription("Class code and members").performClick()
            waitFor("Send class link")
            compose.mainClock.advanceTimeBy(1_000)
            compose.onNodeWithText("DBMS lab").assertIsDisplayed()
        }
    }
}
