@file:OptIn(ExperimentalFoundationApi::class)

package com.aman4india.backrow.ui.conversation

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.ui.components.Avatar
import com.aman4india.backrow.ui.components.BackButton
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.arrivalSpring
import com.aman4india.backrow.ui.components.formatDay
import com.aman4india.backrow.ui.components.sharedAvatar
import com.aman4india.backrow.ui.theme.backRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

data class ConversationActions(
    val onBack: () -> Unit = {},
    val onInputChange: (String) -> Unit = {},
    val onSend: () -> Unit = {},
    val onAttach: (Uri, MessageType) -> Unit = { _, _ -> },
    val onRetry: (String) -> Unit = {},
    val onReconnect: () -> Unit = {},
    val onVisible: () -> Unit = {},
    val onHidden: () -> Unit = {},
    val onReport: (MessageItem) -> Unit = {}
)

@Composable
fun ConversationScreen(
    state: ConversationState,
    notices: Flow<String>,
    actions: ConversationActions,
    topBarActions: @Composable RowScope.() -> Unit = {}
) {
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(notices) { notices.collect { snackbars.showSnackbar(it) } }

    // Re-runs for each new message, so anything that arrives while you're looking counts as read.
    val newestId = state.messages?.lastOrNull()?.id
    LifecycleResumeEffect(newestId) {
        actions.onVisible()
        onPauseOrDispose { actions.onHidden() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            Column {
                FieldTopBar(
                    title = { ConversationTitle(state, actions.onReconnect) },
                    navigationIcon = { BackButton(actions.onBack) },
                    actions = topBarActions
                )
                LinkLine(state.link)
            }
        },
        bottomBar = {
            if (state.blockedReason == null) {
                Composer(
                    input = state.input,
                    enabled = state.isReady,
                    onInputChange = actions.onInputChange,
                    onSend = actions.onSend,
                    onAttach = actions.onAttach,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .imePadding()
                )
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.messages != null) {
                MessageList(state.messages, state::waitingNote, actions.onRetry, actions.onReport)
                if (state.messages.isEmpty()) CenteredNote(state.blockedReason ?: state.emptyNote())
            } else if (state.blockedReason != null) {
                CenteredNote(state.blockedReason)
            }
        }
    }
}

private fun ConversationState.emptyNote(): String = when {
    isGroup -> "No messages yet. People who are away get your messages when they can be reached."
    link != LinkState.OUT_OF_RANGE -> "Say hello to $title. Messages go straight from your phone to theirs."
    canUseInternet -> "$title is out of range. Texts go over the internet or through people nearby, encrypted so only the two of you can read them."
    canUseBridge -> "$title is out of range. People nearby pass your texts on, encrypted so only the two of you can read them."
    else -> "$title is out of range. Write now and it will be sent when they're back."
}

/** Explains a waiting message, but only while there is nobody to send it to. */
private fun ConversationState.waitingNote(type: MessageType): String? {
    if (link != LinkState.OUT_OF_RANGE) return null
    if (canUseBridge && type == MessageType.TEXT) {
        val online = if (canUseInternet) "you're online or " else ""
        return "Saved. Sends when ${online}someone in range can pass it on."
    }
    val who = if (isGroup) "a member" else title.substringBefore(' ')
    return "Saved. Sends when $who is back in range."
}

@Composable
private fun ConversationTitle(state: ConversationState, onReconnect: () -> Unit) {
    val canReconnect = state.link == LinkState.IN_RANGE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = if (canReconnect) Modifier.clickable(onClickLabel = "Connect", onClick = onReconnect) else Modifier
    ) {
        Avatar(
            id = state.id,
            name = state.title,
            isGroup = state.isGroup,
            isLive = state.link == LinkState.CONNECTED,
            modifier = Modifier.sharedAvatar(state.id)
        )
        Column {
            Text(
                state.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            AnimatedContent(
                targetState = if (canReconnect && !state.isGroup) "In range. Tap to connect." else state.subtitle,
                transitionSpec = {
                    (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                },
                label = "link status",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            ) { subtitle ->
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.backRow.onFieldMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CenteredNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 40.dp)
        )
    }
}

@Composable
private fun MessageList(
    messages: List<MessageItem>,
    waitingNote: (MessageType) -> String?,
    onRetry: (String) -> Unit,
    onReport: (MessageItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val newestFirst = remember(messages) { messages.asReversed() }
    // Messages already here when the chat opens don't animate; later ones do.
    val alreadyShown = remember { messages.mapTo(mutableSetOf()) { it.id } }
    val awayFromNewest by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    val newest = newestFirst.firstOrNull()
    val newestWaitingId = newestFirst.firstOrNull { it.isMine && it.status == DeliveryStatus.PENDING }?.id
    LaunchedEffect(newest?.id) {
        if (newest != null && (newest.isMine || !awayFromNewest)) listState.animateScrollToItem(0)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(newestFirst, key = { _, message -> message.id }) { index, message ->
                val older = newestFirst.getOrNull(index + 1)
                val newer = newestFirst.getOrNull(index - 1)
                val startsDay = older == null || !sameDay(older.timestamp, message.timestamp)
                Column(Modifier.animateItem(fadeInSpec = null)) {
                    if (startsDay) DayLabel(formatDay(context, message.timestamp))
                    MessageBubble(
                        message = message,
                        startsRun = startsDay || older?.senderId != message.senderId,
                        endsRun = newer?.senderId != message.senderId || !sameDay(newer.timestamp, message.timestamp),
                        animateArrival = remember { alreadyShown.add(message.id) },
                        onRetry = { onRetry(message.id) },
                        onReport = { onReport(message) },
                        waitingNote = if (message.id == newestWaitingId) waitingNote(message.type) else null
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = awayFromNewest,
            enter = scaleIn(arrivalSpring()) + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Go to newest message")
            }
        }
    }
}

@Composable
private fun DayLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 4.dp)
    )
}

private fun sameDay(first: Long, second: Long): Boolean {
    val zone = java.time.ZoneId.systemDefault()
    fun day(time: Long) = java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    return day(first) == day(second)
}
