@file:OptIn(ExperimentalFoundationApi::class)

package com.aman4india.backrow.ui.users

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.PersonRow
import com.aman4india.backrow.ui.conversation.LinkState

@Composable
fun UsersPresenceScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onAddFriend: () -> Unit,
    viewModel: UsersPresenceViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    UsersPresenceContent(state, onBack, onOpenChat, onAddFriend, viewModel::unblock)
}

@Composable
fun UsersPresenceContent(
    state: UsersPresenceState,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onAddFriend: () -> Unit = {},
    onUnblock: (String) -> Unit = {}
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FieldTopBar("People", onBack) {
                IconButton(onClick = onAddFriend) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = "Add a friend")
                }
            }
        }
    ) { padding ->
        if (!state.isLoading && state.inRange.isEmpty() && state.outOfRange.isEmpty() && state.blocked.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "No one here yet. Classmates show up once you join a class, and friends when you add them with the button above.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp)
        ) {
            section("In range", state.inRange, onOpenChat)
            val (met, others) = state.outOfRange.partition { it.lastSeen > 0 }
            val (added, introduced) = others.partition { it.isFriend }
            section("Added by code or link", added, onOpenChat)
            section("Met before", met, onOpenChat)
            section("From your classes and groups", introduced, onOpenChat)
            blockedSection(state.blocked, onUnblock)
        }
    }
}

private fun LazyListScope.title(title: String) {
    item(key = title) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .animateItem()
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp)
        )
    }
}

private fun LazyListScope.blockedSection(people: List<UserPresenceItem>, onUnblock: (String) -> Unit) {
    if (people.isEmpty()) return
    title("Blocked")
    items(people, key = { it.id }) { person ->
        PersonRow(
            id = person.id,
            name = person.name,
            detail = "",
            modifier = Modifier.animateItem(),
            trailing = {
                TextButton(
                    onClick = { onUnblock(person.id) },
                    modifier = Modifier.semantics { contentDescription = "Unblock ${person.name}" }
                ) { Text("Unblock") }
            }
        )
    }
}

private fun LazyListScope.section(title: String, people: List<UserPresenceItem>, onOpenChat: (String) -> Unit) {
    if (people.isEmpty()) return
    title(title)
    // Keys are shared between sections, so someone coming into range glides up to their new place.
    items(people, key = { it.id }) { person ->
        PersonRow(
            id = person.id,
            name = person.name,
            detail = person.about,
            isLive = person.link == LinkState.CONNECTED,
            modifier = Modifier
                .animateItem()
                .clickable(onClickLabel = "Open chat") { onOpenChat(person.id) },
            trailing = {
                AnimatedContent(person.presence(), label = "presence") {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}

private fun UserPresenceItem.presence(): String = when (link) {
    LinkState.CONNECTED -> "Connected"
    LinkState.CONNECTING -> "Connecting"
    LinkState.IN_RANGE -> "In range"
    LinkState.OUT_OF_RANGE -> if (lastSeen == 0L) "" else DateUtils.getRelativeTimeSpanString(
        lastSeen,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE
    ).toString()
}
