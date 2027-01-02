package com.aman4india.backrow

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.ui.chatlist.ChatListContent
import com.aman4india.backrow.ui.classes.ClassInfoContent
import com.aman4india.backrow.ui.classes.ClassInfoState
import com.aman4india.backrow.ui.classes.ClassMember
import com.aman4india.backrow.ui.chatlist.ChatListState
import com.aman4india.backrow.ui.chatlist.ConversationItem
import com.aman4india.backrow.ui.chatlist.PersonItem
import com.aman4india.backrow.ui.conversation.ConversationActions
import com.aman4india.backrow.ui.conversation.ConversationScreen
import com.aman4india.backrow.ui.conversation.ConversationState
import com.aman4india.backrow.ui.conversation.LinkState
import com.aman4india.backrow.ui.conversation.MessageItem
import com.aman4india.backrow.ui.status.StatusContent
import com.aman4india.backrow.ui.status.StatusState
import com.aman4india.backrow.ui.status.StatusThread
import com.aman4india.backrow.ui.theme.BackRowTheme
import java.io.File
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Classroom scenes for the Play Store screenshots. Saves pictures only when SHOTS is set. See play-store/README.md. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-420dpi")
class StoreShotsTest {
    @get:Rule
    val compose = createComposeRule()
    private val now = System.currentTimeMillis()

    // Robolectric's clock starts in 1970, which makes messages from today show a weekday.
    @Before
    fun setClock() {
        SystemClock.setCurrentTimeMillis(now)
    }

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        // Scanning never settles, so step the clock by hand.
        compose.mainClock.autoAdvance = false
        compose.setContent { BackRowTheme(darkTheme = dark, content = content) }
        settle()
    }

    private fun settle(ms: Long = 1_600) = compose.mainClock.advanceTimeBy(ms)

    private fun shot(name: String) {
        val folder = System.getenv("SHOTS") ?: return
        // captureToImage() waits for a frame, which never comes while the clock is stopped.
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(folder).mkdirs()
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val home = ChatListState(
        people = listOf(
            PersonItem("p1", "Priya Sharma", "Library, 2nd floor", isInRange = true, isConnected = true),
            PersonItem("p2", "Ravi Kumar", "", isInRange = true, isConnected = true),
            PersonItem("p3", "Meera Iyer", "", isInRange = true, isConnected = true),
            PersonItem("p5", "Divya Rao", "", isInRange = true, isConnected = false)
        ),
        conversations = listOf(
            ConversationItem("g1", "BSc CS, 2nd year", true, "Ravi: Normal forms are on page 42", now - 60_000, 3, true, true),
            ConversationItem("p1", "Priya Sharma", false, "Saved you a seat in the back row", now - 240_000, 1, true, true),
            ConversationItem("p2", "Ravi Kumar", false, "Lab moved to room 204", now - 1_500_000, 0, true, true, DeliveryStatus.READ),
            ConversationItem("g2", "Tech fest crew", true, "Meera: Posters are up in block C", now - 5_400_000),
            ConversationItem("p4", "Kabir Singh", false, "Can I get your lecture notes?", now - 90_000_000, sentStatus = DeliveryStatus.DELIVERED)
        ),
        yourName = "Ananya Das", isScanning = true, isLoading = false
    )
    private fun m(id: String, who: String?, text: String, ago: Long, st: DeliveryStatus = DeliveryStatus.READ, type: MessageType = MessageType.TEXT) =
        MessageItem(id, who ?: "me", who, text, type, st, now - ago * 60_000, who == null)

    @Test
    fun home() { show { ChatListContent(home) }; shot("1-home") }
    @Test
    fun group() {
        show { ConversationScreen(ConversationState(id = "g1", title = "BSc CS, 2nd year", subtitle = "6 members, 4 connected",
            link = LinkState.CONNECTED, isReady = true, isGroup = true, messages = listOf(
                m("1", "Priya Sharma", "Is the campus wifi down again?", 14),
                m("2", null, "Whole block. This still works though", 13),
                m("3", "Ravi Kumar", "Normal forms are on page 42", 9),
                m("4", "Meera Iyer", "I'll explain BCNF after class. Library, 2nd floor?", 6),
                m("5", "Priya Sharma", "Works for me. Bring the lab file", 4),
                m("6", null, "See you at 4", 1, DeliveryStatus.DELIVERED)
            )), emptyFlow(), ConversationActions()) }
        shot("2-group")
    }
    @Test
    fun waiting() {
        show { ConversationScreen(ConversationState(id = "p1", title = "Priya Sharma", subtitle = "Over the internet",
            link = LinkState.OUT_OF_RANGE, isReady = true, canUseInternet = true, canUseBridge = true, messages = listOf(
                m("1", "x", "Left already, bus was early", 42).copy(senderName = null),
                m("2", null, "No problem. Sir moved the quiz to Monday", 40),
                m("3", "x", "Really? Best news today", 38).copy(senderName = null),
                m("4", null, "Chapters 3 and 4 only", 37),
                m("5", "x", "Can you send me what I missed?", 5).copy(senderName = null),
                m("6", null, "Typing up my notes now", 1, DeliveryStatus.PENDING)
            )), emptyFlow(), ConversationActions()) }
        shot("3-waiting")
    }
    @Test
    fun classCode() {
        val name = "BSc CS, 2nd year"
        val members = listOf("Ananya Das", "Divya Rao", "Kabir Singh", "Meera Iyer", "Priya Sharma", "Ravi Kumar")
            .mapIndexed { i, member -> ClassMember("p$i", member, if (i == 0) "You" else "") }
        show { ClassInfoContent(ClassInfoState(name, "K7M 2QX PD4", ClassLink("K7M2QXPD4", name, "a".repeat(36), "b".repeat(64)).toString(), members)) }
        shot("4-class")
    }
    @Test
    fun status() {
        fun t(id: String, n: String, s: String, ago: Long) = StatusThread(id, n, null, false, listOf(Status(id, id, s, now - ago * 60_000)))
        show { StatusContent(StatusState(mine = StatusThread("me", "Ananya Das", null, true, emptyList()),
            others = listOf(t("p1", "Priya Sharma", "Seats free in the library, 2nd floor", 12), t("p2", "Ravi Kumar", "Lab is in room 204 today", 33),
                t("p3", "Meera Iyer", "Anyone up for chai after class?", 58)), isLoading = false), {}) }
        shot("5-status")
        compose.onNodeWithText("Priya Sharma").performClick()
        settle(900)
        shot("5-status-open")
    }
    @Test
    fun dark() { show(dark = true) { ChatListContent(home) }; shot("6-dark") }
}
