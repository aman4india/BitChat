package com.aman4india.backrow

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.FriendLink
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.domain.repository.InternetRelayState
import com.aman4india.backrow.ui.chat.ChatMenu
import com.aman4india.backrow.ui.chatlist.ChatListContent
import com.aman4india.backrow.ui.chatlist.ChatListState
import com.aman4india.backrow.ui.chatlist.ConversationItem
import com.aman4india.backrow.ui.chatlist.JoiningItem
import com.aman4india.backrow.ui.classes.ClassInfoContent
import com.aman4india.backrow.ui.classes.ClassInfoState
import com.aman4india.backrow.ui.classes.ClassMember
import com.aman4india.backrow.ui.classes.ClassesActions
import com.aman4india.backrow.ui.classes.ClassesContent
import com.aman4india.backrow.ui.classes.ClassesState
import com.aman4india.backrow.ui.chatlist.PersonItem
import com.aman4india.backrow.ui.conversation.ConversationActions
import com.aman4india.backrow.ui.conversation.ConversationScreen
import com.aman4india.backrow.ui.conversation.ConversationState
import com.aman4india.backrow.ui.conversation.LinkState
import com.aman4india.backrow.ui.conversation.MessageItem
import com.aman4india.backrow.ui.friend.AddFriendActions
import com.aman4india.backrow.ui.friend.AddFriendContent
import com.aman4india.backrow.ui.friend.AddFriendState
import com.aman4india.backrow.ui.profile.ProfileActions
import com.aman4india.backrow.ui.profile.ProfileContent
import com.aman4india.backrow.ui.profile.ProfileState
import com.aman4india.backrow.ui.settings.InternetDelivery
import com.aman4india.backrow.ui.settings.RunInBackground
import com.aman4india.backrow.ui.report.ReportContent
import com.aman4india.backrow.ui.report.ReportTarget
import com.aman4india.backrow.ui.settings.LegalLinks
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.aman4india.backrow.ui.status.StatusContent
import com.aman4india.backrow.ui.terms.TermsScreen
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.getOrNull
import com.aman4india.backrow.ui.status.StatusState
import com.aman4india.backrow.ui.status.StatusThread
import com.aman4india.backrow.ui.theme.BackRowTheme
import com.aman4india.backrow.ui.users.UserPresenceItem
import com.aman4india.backrow.ui.users.UsersPresenceContent
import com.aman4india.backrow.ui.users.UsersPresenceState
import java.io.File
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives each screen with sample data. Set SHOTS to a folder to also save what they look like. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h860dp-xhdpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = System.currentTimeMillis()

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

    private val people = listOf(
        PersonItem("p1", "Priya Sharma", "At the cafe till 6", isInRange = true, isConnected = true),
        PersonItem("p2", "Ravi Kumar", "Trekking this weekend", isInRange = true, isConnected = false),
        PersonItem("p3", "Meera Iyer", "", isInRange = true, isConnected = false),
        PersonItem("p4", "Kabir Singh", "Busy", isInRange = false, isConnected = false)
    )
    private val home = ChatListState(
        people = people,
        conversations = listOf(
            ConversationItem("p1", "Priya Sharma", false, "Saved you a seat by the window", now - 60_000, 2, true, true),
            ConversationItem("g1", "Weekend trek", true, "Ravi: I'll bring the stove", now - 900_000),
            ConversationItem("p2", "Ravi Kumar", false, "See you at the gate", now - 4_000_000, 0, true, false, DeliveryStatus.READ),
            ConversationItem("p3", "Meera Iyer", false, "In range", isInRange = true),
            ConversationItem("p4", "Kabir Singh", false, "Photo", now - 90_000_000, sentStatus = DeliveryStatus.FAILED)
        ),
        yourName = "Aman Singh",
        isScanning = true,
        isLoading = false
    )

    @Test
    fun `home shows who is around and opens chats`() {
        var opened = ""
        show { ChatListContent(home, onOpenPeerChat = { opened = it }) }
        compose.onNodeWithText("3 people in range, 1 connected").assertIsDisplayed()
        shot("home")
        compose.onNodeWithContentDescription("Meera Iyer, in range").performClick()
        assertEquals("p3", opened)
        compose.onNodeWithText("Priya Sharma").performClick()
        assertEquals("p1", opened)
    }

    @Test
    fun `home in dark theme`() {
        show(dark = true) { ChatListContent(home) }
        shot("home-dark")
    }

    @Test
    fun `selected chats are deleted only after confirming`() {
        var deleted = emptyList<String>()
        show { ChatListContent(home, onDelete = { items -> deleted = items.map { it.id } }) }
        compose.onNodeWithText("Weekend trek").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        shot("home-selection")
        compose.onNodeWithContentDescription("Delete selected chats").performClick()
        settle()
        assertEquals(emptyList<String>(), deleted)
        compose.onNodeWithText("Delete").performClick()
        settle()
        assertEquals(listOf("g1"), deleted)
    }

    @Test
    fun `search narrows the list`() {
        show { ChatListContent(home) }
        compose.onNodeWithContentDescription("Search chats").performClick()
        settle()
        compose.onNodeWithContentDescription("Search chats").performTextInput("stove")
        settle()
        compose.onNodeWithText("Weekend trek").assertIsDisplayed()
        compose.onNodeWithText("Priya Sharma").assertDoesNotExist()
        shot("home-search")
    }

    @Test
    fun `home explains missing permissions`() {
        var asked = false
        show {
            ChatListContent(
                ChatListState(yourName = "Aman", isLoading = false, permissionsGranted = false),
                onRequestPermissions = { asked = true }
            )
        }
        shot("home-permissions")
        compose.onNodeWithText("Allow access").performClick()
        assertEquals(true, asked)
    }

    private fun message(id: String, text: String, minutesAgo: Long, mine: Boolean, status: DeliveryStatus = DeliveryStatus.READ) =
        MessageItem(id, if (mine) "me" else "p1", null, text, MessageType.TEXT, status, now - minutesAgo * 60_000, mine)

    private val chat = ConversationState(
        id = "p1",
        title = "Priya Sharma",
        subtitle = "Connected",
        link = LinkState.CONNECTED,
        isReady = true,
        messages = listOf(
            message("1", "Is the wifi down for you too?", 24, false),
            message("2", "Whole building", 23, true),
            message("3", "Good thing this doesn't need it", 23, true),
            message("4", "Saved you a seat by the window. Come up when you're done, they close the kitchen at six.", 5, false),
            message("5", "On my way", 2, true, DeliveryStatus.DELIVERED),
            message("6", "Want anything from downstairs?", 1, true, DeliveryStatus.FAILED)
        )
    )

    @Test
    fun `chat sends, retries and animates new messages in`() {
        var state by mutableStateOf(chat)
        var retried = ""
        var sent = 0
        show {
            ConversationScreen(
                state,
                emptyFlow(),
                ConversationActions(
                    onInputChange = { state = state.copy(input = it) },
                    onSend = { sent++ },
                    onRetry = { retried = it }
                )
            )
        }
        shot("chat")
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        compose.onNodeWithText("Not sent. Tap to try again.").performClick()
        assertEquals("6", retried)
        compose.onNodeWithContentDescription("Message").performTextInput("Two chai please")
        settle()
        compose.onNodeWithContentDescription("Send").performClick()
        assertEquals(1, sent)
        compose.onNodeWithContentDescription("Attach").performClick()
        settle()
        shot("chat-attach")
        state = state.copy(messages = chat.messages!! + message("7", "Two chai please", 0, true, DeliveryStatus.PENDING))
        settle(90)
        shot("chat-arriving")
        settle()
        compose.onNodeWithContentDescription("Waiting to send").assertIsDisplayed()
        state = state.copy(link = LinkState.OUT_OF_RANGE, subtitle = "Out of range")
        settle()
        compose.onNodeWithText("Saved. Sends when Priya is back in range.").assertIsDisplayed()
        shot("chat-waiting")
        state = state.copy(canUseInternet = true, canUseBridge = true, subtitle = "Over the internet")
        settle()
        shot("chat-internet")
        compose.onNodeWithText("Saved. Sends when you're online or someone in range can pass it on.").assertIsDisplayed()
    }

    @Test
    fun `internet delivery can be switched off`() {
        var state by mutableStateOf(InternetRelayState(connectedRelays = 4))
        show { Surface { InternetDelivery(state, { state = state.copy(isEnabled = it) }) } }
        compose.onNodeWithText("Connected to 4 relays.", substring = true).assertIsDisplayed()
        shot("internet-delivery")
        compose.onNodeWithText("Reach people out of range", substring = true).performClick()
        settle()
        compose.onNodeWithText("Off. Messages wait until people are in range.", substring = true).assertIsDisplayed()
    }

    @Test
    fun `background mode explains battery limits`() {
        var enabled by mutableStateOf(true)
        show { Surface { RunInBackground(enabled, batteryRestricted = true) { enabled = it } } }
        compose.onNodeWithText("Open app settings").assertIsDisplayed()
        shot("background")
        compose.onNodeWithText("Keep BackRow running", substring = true).performClick()
        settle()
        compose.onNodeWithText("Off. BackRow disconnects", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open app settings").assertDoesNotExist()
    }

    @Test
    fun `friend code offers every way to add someone`() {
        var state by mutableStateOf(AddFriendState("Aman Singh", FriendLink("a".repeat(36), "Aman Singh", "b".repeat(64), "c".repeat(32)).toString()))
        val used = mutableListOf<String>()
        show {
            AddFriendContent(
                state,
                AddFriendActions({ used += "scan" }, { used += "share" }, {
                    used += "paste"
                    state = state.copy(found = FriendLink("p".repeat(36), "Priya", "b".repeat(64), "c".repeat(32)))
                }, { used += "new" }, { used += "add" })
            )
        }
        compose.onNodeWithContentDescription("Your friend code").assertIsDisplayed()
        shot("friend")
        compose.onNodeWithText("Scan a friend's code").performClick()
        compose.onNodeWithText("Send my link").performClick()
        compose.onNodeWithText("Paste a friend's link").performClick()
        settle()
        compose.onNodeWithText("Add Priya?").assertIsDisplayed()
        compose.onNodeWithText("Add friend").performClick()
        assertEquals(listOf("scan", "share", "paste", "add"), used)
    }

    @Test
    fun `friend code in dark theme`() {
        val link = FriendLink("a".repeat(36), "Aman Singh", "b".repeat(64), "c".repeat(32)).toString()
        show(dark = true) { AddFriendContent(AddFriendState("Aman Singh", link), AddFriendActions()) }
        shot("friend-dark")
    }

    @Test
    fun `an empty home points to joining a class, and to adding a friend`() {
        val opened = mutableListOf<String>()
        show {
            ChatListContent(ChatListState(isLoading = false), onAddFriend = { opened += "friend" }, onOpenClasses = { opened += "class" })
        }
        shot("home-empty")
        compose.onNodeWithText("Join or start a class").performClick()
        compose.onNodeWithContentDescription("New").performClick()
        settle()
        compose.onNodeWithText("New group").assertDoesNotExist()
        compose.onNodeWithText("Add a friend").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("class", "friend"), opened)
    }

    @Test
    fun `a class that is still being joined can be given up`() {
        var state by mutableStateOf(home.copy(joining = listOf(
            JoiningItem("K7M2QXPD4", "", canWaitAnywhere = false), JoiningItem("ABCDEFGHJ", "BSc Physics", canWaitAnywhere = true)
        )))
        show { ChatListContent(state, onStopJoining = { code -> state = state.copy(joining = state.joining.filter { it.code != code }) }) }
        compose.onNodeWithText("Joining BSc Physics").assertIsDisplayed()
        shot("home-joining")
        compose.onNodeWithContentDescription("Stop joining class K7M 2QX PD4").performClick()
        settle()
        compose.onNodeWithText("Stop joining").performClick()
        settle()
        compose.onNodeWithText("Joining class K7M 2QX PD4").assertDoesNotExist()
        compose.onNodeWithText("Joining BSc Physics").assertIsDisplayed()
    }

    @Test
    fun `classes are joined by code or started`() {
        var state by mutableStateOf(ClassesState())
        val used = mutableListOf<String>()
        show {
            ClassesContent(
                state,
                ClassesActions(
                    { state = state.copy(code = it) }, { used += "join" }, { used += "scan" },
                    { state = state.copy(found = ClassLink("K7M2QXPD4", "BSc Physics")) },
                    { state = state.copy(newName = it) }, { used += "create" }, { used += "found" }
                )
            )
        }
        compose.onNodeWithText("Join class").assertIsNotEnabled()
        compose.onNodeWithText("Class code").performTextInput("K7M 2QX PD4")
        settle()
        shot("classes")
        compose.onNodeWithText("Join class").performClick()
        compose.onNodeWithText("Scan a class code").performClick()
        compose.onNodeWithText("Class name").performScrollTo().performTextInput("DBMS lab")
        settle()
        compose.onNodeWithText("Start class").performScrollTo().performClick()
        compose.onNodeWithText("Paste a class link").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Join BSc Physics?").assertIsDisplayed()
        compose.onAllNodesWithText("Join class").onLast().performClick()
        assertEquals(listOf("join", "scan", "create", "found"), used)
    }

    private val physics = ClassInfoState(
        "BSc Physics", "K7M 2QX PD4", ClassLink("K7M2QXPD4", "BSc Physics", "a".repeat(36), "b".repeat(64)).toString(),
        listOf(ClassMember("me", "Aman Singh", "You"), ClassMember("p1", "Priya Sharma", canRemove = true)), canManage = true
    )

    @Test
    fun `whoever started a class can remove people and change the code`() {
        val done = mutableListOf<String>()
        show { ClassInfoContent(physics, onShare = { done += "share" }, onNewCode = { done += "code" }, onRemove = { done += it }) }
        compose.onNodeWithContentDescription("Class code K 7 M", substring = true).assertIsDisplayed()
        shot("class-info")
        compose.onNodeWithText("Send class link").performClick()
        compose.onNodeWithText("Make a new code").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Make new code").performClick()
        settle()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
        settle()
        shot("class-members")
        compose.onNodeWithContentDescription("Remove Priya Sharma").performClick()
        settle()
        compose.onNodeWithText("Remove Priya Sharma?").assertIsDisplayed()
        compose.onAllNodesWithText("Remove").onLast().performClick()
        assertEquals(listOf("share", "code", "p1"), done)
    }

    @Test
    fun `other members can only share the code`() {
        show(dark = true) { ClassInfoContent(physics.copy(canManage = false, members = physics.members.map { it.copy(canRemove = false) })) }
        shot("class-info-dark")
        compose.onNodeWithText("Send class link").assertIsDisplayed()
        compose.onNodeWithText("Make a new code").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
        settle()
        compose.onNodeWithText("Priya Sharma").assertIsDisplayed()
        compose.onNodeWithText("Remove").assertDoesNotExist()
    }

    @Test
    fun `removing and blocking ask first`() {
        val done = mutableListOf<String>()
        show {
            ConversationScreen(chat, emptyFlow(), ConversationActions()) {
                ChatMenu("Priya Sharma", isNearby = false, onRemove = { done += "remove" }, onBlock = { done += "block" }, onReport = {})
            }
        }
        for (choice in listOf("Remove", "Block")) {
            compose.onNodeWithContentDescription("More").performClick()
            settle()
            // The menu is a window of its own, which can't be touched here.
            compose.onNodeWithText(choice).performSemanticsAction(SemanticsActions.OnClick)
            settle()
            compose.onNodeWithText("$choice Priya Sharma?").assertIsDisplayed()
            val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
            compose.onNode(hasText(choice) and isButton).performClick()
            settle()
        }
        assertEquals(listOf("remove", "block"), done)
        shot("chat-menu")
    }

    @Test
    fun `terms have to be agreed to`() {
        var accepted = false
        show { TermsScreen(onAccept = { accepted = true }, contactEmail = "help@example.com") }
        shot("terms")
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        repeat(4) {
            compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).performTouchInput { swipeUp() }
            settle()
        }
        compose.onNodeWithText("Questions about these terms: help@example.com").assertIsDisplayed()
        compose.onNodeWithText("I'm 18 or older and I agree to these terms").performClick()
        settle()
        compose.onNodeWithText("Continue").performClick()
        assertEquals(true, accepted)
    }

    @Test
    fun `holding a message offers to report it, unless it is yours`() {
        val reported = mutableListOf<String>()
        val messages = listOf(
            MessageItem("a", "p1", null, "Send me money", MessageType.TEXT, DeliveryStatus.READ, now, false),
            MessageItem("b", "me", null, "No", MessageType.TEXT, DeliveryStatus.READ, now, true),
            MessageItem("c", "p1", null, "content://photo", MessageType.IMAGE, DeliveryStatus.READ, now, false)
        )
        show { ConversationScreen(chat.copy(messages = messages), emptyFlow(), ConversationActions(onReport = { reported += it.id })) }
        compose.onNodeWithText("No").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Copy").assertIsDisplayed()
        compose.onNodeWithText("Report").assertDoesNotExist()
        compose.onNodeWithText("Copy").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText("Send me money").performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Report").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        // A photo takes touches itself.
        val photo = SemanticsMatcher("opens the photo") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "View photo" }
        compose.onNode(photo).performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Copy").assertDoesNotExist()
        compose.onNodeWithText("Report").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("a", "c"), reported)
    }

    @Test
    fun `a report needs a reason, and blocking is a choice`() {
        val sent = mutableListOf<String>()
        val target = ReportTarget("p1", "Priya Sharma", "text", "Send me money", now)
        show {
            Surface { ReportContent(target, canBlock = true) { reason, details, block -> sent += "$reason/$details/$block" } }
        }
        compose.onNodeWithText("Continue to email").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Spam or scam").performScrollTo().performClick()
        settle()
        shot("report")
        compose.onNodeWithText("Continue to email").performScrollTo().performClick()
        compose.onNodeWithText("What happened? (optional)").performScrollTo().performTextInput("Twice")
        compose.onNodeWithText("Also block Priya Sharma").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Continue to email").performScrollTo().performClick()
        assertEquals(listOf("SPAM//true", "SPAM/Twice/false"), sent)
    }

    @Test
    fun `someone else's status can be reported`() {
        var reported: ReportTarget? = null
        val status = Status("s1", "p1", "Buy my coins", now)
        show {
            StatusContent(
                StatusState(StatusThread("me", "Aman", null, true, emptyList()), listOf(StatusThread("p1", "Priya", null, false, listOf(status))), false),
                onBack = {}, onReport = { reported = it }
            )
        }
        compose.onNodeWithText("Priya").performClick()
        settle(900)
        compose.onNodeWithContentDescription("Report status").performClick()
        assertEquals(ReportTarget("p1", "Priya", "status", "Buy my coins", now), reported)
    }

    @Test
    fun `settings link to the terms, privacy policy and child safety page`() {
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        show { CompositionLocalProvider(LocalUriHandler provides browser) { LegalLinks { opened += "terms" } } }
        for (link in listOf("Terms of use", "Privacy policy", "Child safety")) compose.onNodeWithText(link).performClick()
        val site = "https://bpsctre.com/apps/backrow"
        assertEquals(listOf("terms", "$site/privacy-policy", "$site/child-safety"), opened)
    }

    @Test
    fun `blocked people can be unblocked`() {
        var unblocked = ""
        show {
            UsersPresenceContent(
                UsersPresenceState(
                    outOfRange = listOf(UserPresenceItem("p1", "Priya Sharma", "", LinkState.OUT_OF_RANGE, now - 60_000)),
                    blocked = listOf(UserPresenceItem("p2", "Ravi Kumar", "", LinkState.OUT_OF_RANGE, 0L)),
                    isLoading = false
                ),
                onBack = {}, onOpenChat = {}, onUnblock = { unblocked = it }
            )
        }
        shot("blocked")
        compose.onNodeWithContentDescription("Unblock Ravi Kumar").performClick()
        assertEquals("p2", unblocked)
    }

    @Test
    fun `group chat in dark theme names senders`() {
        show(dark = true) {
            ConversationScreen(
                chat.copy(
                    id = "g1",
                    title = "Weekend trek",
                    subtitle = "4 members, connecting",
                    link = LinkState.CONNECTING,
                    isGroup = true,
                    messages = chat.messages!!.map { it.copy(senderName = if (it.isMine) null else "Ravi Kumar") }
                ),
                emptyFlow(),
                ConversationActions()
            )
        }
        shot("group-dark")
    }

    @Test
    fun `onboarding needs a name`() {
        show { ProfileContent(ProfileState(), ProfileActions()) }
        compose.onNodeWithText("Create profile").assertIsNotEnabled()
    }

    @Test
    fun `onboarding with a name`() {
        show { ProfileContent(ProfileState(name = "Aman Singh"), ProfileActions()) }
        shot("onboarding")
    }

    @Test
    fun `people are grouped by range`() {
        show {
            UsersPresenceContent(
                UsersPresenceState(
                    inRange = listOf(
                        UserPresenceItem("p1", "Priya Sharma", "At the cafe till 6", LinkState.CONNECTED, now),
                        UserPresenceItem("p2", "Ravi Kumar", "Trekking this weekend", LinkState.IN_RANGE, now)
                    ),
                    outOfRange = listOf(
                        UserPresenceItem("p4", "Kabir Singh", "Busy", LinkState.OUT_OF_RANGE, now - 7_200_000),
                        UserPresenceItem("p5", "Divya Rao", "", LinkState.OUT_OF_RANGE, 0)
                    ),
                    isLoading = false
                ),
                {}, {}
            )
        }
        shot("people")
    }

    @Test
    fun `statuses open and advance`() {
        fun status(id: String, user: String, text: String, minutesAgo: Long) = Status(id, user, text, now - minutesAgo * 60_000)
        show {
            StatusContent(
                StatusState(
                    mine = StatusThread("me", "Aman Singh", null, true, emptyList()),
                    others = listOf(
                        StatusThread("p1", "Priya Sharma", null, false, listOf(
                            status("s1", "p1", "Platform 4 has the shortest queue", 40),
                            status("s2", "p1", "Train's here", 12)
                        ))
                    ),
                    isLoading = false
                ),
                {}
            )
        }
        shot("status")
        compose.onNodeWithText("Priya Sharma").performClick()
        settle(900)
        compose.onNodeWithText("Platform 4 has the shortest queue").assertIsDisplayed()
        shot("status-viewer")
        settle(5_000)
        compose.onNodeWithText("Train's here").assertIsDisplayed()
    }
}
