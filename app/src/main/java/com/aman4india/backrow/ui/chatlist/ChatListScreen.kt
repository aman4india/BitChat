@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.aman4india.backrow.ui.chatlist

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.core.permissions.NearbyPermissions
import com.aman4india.backrow.core.permissions.hasPermission
import com.aman4india.backrow.domain.model.ClassCode
import com.aman4india.backrow.ui.components.Avatar
import com.aman4india.backrow.ui.components.Question
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.RADAR_CAPACITY
import com.aman4india.backrow.ui.components.Radar
import com.aman4india.backrow.ui.components.RadarPeer
import com.aman4india.backrow.ui.components.SelectablePersonRow
import com.aman4india.backrow.ui.components.arrivalSpring
import com.aman4india.backrow.ui.components.formatWhen
import com.aman4india.backrow.ui.components.sharedAvatar
import com.aman4india.backrow.ui.conversation.DeliveryMark
import com.aman4india.backrow.ui.theme.backRow

@Composable
fun ChatListScreen(
    onOpenPeerChat: (String) -> Unit,
    onOpenGroupChat: (String) -> Unit,
    onOpenUsers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStatus: () -> Unit,
    onAddFriend: () -> Unit,
    onOpenClasses: () -> Unit,
    viewModel: ChatListViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val requestPermissions = rememberPermissionFlow(viewModel::onPermissionsChanged)

    ChatListContent(
        state = state,
        onOpenPeerChat = onOpenPeerChat,
        onOpenGroupChat = onOpenGroupChat,
        onOpenUsers = onOpenUsers,
        onOpenSettings = onOpenSettings,
        onOpenStatus = onOpenStatus,
        onAddFriend = onAddFriend,
        onOpenClasses = onOpenClasses,
        onStopJoining = viewModel::stopJoining,
        onRequestPermissions = requestPermissions,
        onScanAgain = viewModel::scanAgain,
        onDelete = viewModel::delete,
        onCreateGroup = { name, members -> viewModel.createGroup(name, members, onOpenGroupChat) }
    )
}

/**
 * Asks once on first visit, notices when access is granted in system settings, and returns an
 * action that asks again. Android stops showing the prompt after two refusals, so then the action
 * opens the app's settings page.
 */
@Composable
private fun rememberPermissionFlow(onChanged: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val activity = context as? Activity
    var asked by rememberSaveable { mutableStateOf(false) }
    val wanted = remember {
        // Requested together, because Android drops a second request made while one is showing.
        val extra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        }
        (NearbyPermissions.required + extra).toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onChanged(NearbyPermissions.granted(context))
    }
    LifecycleResumeEffect(Unit) {
        onChanged(NearbyPermissions.granted(context))
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        if (!asked && wanted.any { !context.hasPermission(it) }) {
            asked = true
            launcher.launch(wanted)
        }
    }
    return {
        val missing = NearbyPermissions.required.filterNot(context::hasPermission)
        if (activity != null && missing.isNotEmpty() && missing.none { activity.canAskFor(it) }) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            )
        } else {
            launcher.launch(wanted)
        }
    }
}

private fun Activity.canAskFor(permission: String) = shouldShowRequestPermissionRationale(permission)

@Composable
fun ChatListContent(
    state: ChatListState,
    onOpenPeerChat: (String) -> Unit = {},
    onOpenGroupChat: (String) -> Unit = {},
    onOpenUsers: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenStatus: () -> Unit = {},
    onAddFriend: () -> Unit = {},
    onOpenClasses: () -> Unit = {},
    onStopJoining: (String) -> Unit = {},
    onRequestPermissions: () -> Unit = {},
    onScanAgain: () -> Unit = {},
    onDelete: (List<ConversationItem>) -> Unit = {},
    onCreateGroup: (String, Set<String>) -> Unit = { _, _ -> }
) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var stoppingCode by rememberSaveable { mutableStateOf<String?>(null) }
    var newGroupOpen by rememberSaveable { mutableStateOf(false) }

    val selected = state.conversations.filter { it.id in selectedIds }
    val selecting = selected.isNotEmpty()
    val closeSearch = {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching) { closeSearch() }
    BackHandler(enabled = selecting) { selectedIds = emptyList() }

    val shown = remember(state.conversations, query) {
        val wanted = query.trim()
        state.conversations.filter {
            wanted.isEmpty() || it.name.contains(wanted, ignoreCase = true) || it.preview.contains(wanted, ignoreCase = true)
        }
    }
    val listState = rememberLazyListState()
    val atTop by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val mode = if (selecting) BarMode.SELECTION else if (searching) BarMode.SEARCH else BarMode.TITLE
            Box(Modifier.background(MaterialTheme.backRow.field)) {
                AnimatedContent(
                    targetState = mode,
                    transitionSpec = {
                        (slideInVertically { -it / 3 } + fadeIn()) togetherWith (slideOutVertically { it / 3 } + fadeOut())
                    },
                    label = "top bar"
                ) { shownMode ->
                    when (shownMode) {
                        BarMode.TITLE -> TitleBar(
                            onSearch = { searching = true },
                            onOpenUsers = onOpenUsers,
                            onOpenStatus = onOpenStatus,
                            onOpenSettings = onOpenSettings
                        )

                        BarMode.SEARCH -> SearchBar(query, { query = it }, closeSearch)
                        BarMode.SELECTION -> SelectionBar(
                            count = selected.size,
                            onDelete = { confirmDelete = true },
                            onClose = { selectedIds = emptyList() }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !state.isLoading && !selecting,
                enter = scaleIn(arrivalSpring()) + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                Box {
                    ExtendedFloatingActionButton(
                        onClick = { menuOpen = true },
                        expanded = atTop,
                        icon = { Icon(Icons.Rounded.Add, contentDescription = "New") },
                        text = { Text("New", style = MaterialTheme.typography.labelLarge) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        fun choose(action: () -> Unit) = {
                            menuOpen = false
                            action()
                        }
                        DropdownMenuItem(text = { Text("Join or start a class") }, onClick = choose(onOpenClasses))
                        DropdownMenuItem(text = { Text("Add a friend") }, onClick = choose(onAddFriend))
                        if (state.people.isNotEmpty()) {
                            DropdownMenuItem(text = { Text("New group") }, onClick = choose { newGroupOpen = true })
                        }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 96.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
        ) {
            item(key = "radar", contentType = "radar") {
                AnimatedVisibility(
                    visible = !searching,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    RadarField(
                        state = state,
                        onPeerClick = onOpenPeerChat,
                        onSeeAll = onOpenUsers,
                        onRequestPermissions = onRequestPermissions,
                        onScanAgain = onScanAgain,
                        modifier = Modifier.graphicsLayer {
                            // Slides away slower than the list, as if it sat behind it.
                            if (listState.firstVisibleItemIndex == 0) {
                                translationY = listState.firstVisibleItemScrollOffset * 0.4f
                                alpha = 1f - (listState.firstVisibleItemScrollOffset / size.height.coerceAtLeast(1f)) * 0.6f
                            }
                        }
                    )
                }
            }
            if (!searching) items(state.joining, key = { "joining ${it.code}" }, contentType = { "joining" }) { joining ->
                JoiningRow(joining, { stoppingCode = joining.code }, Modifier.animateItem())
            }
            if (!state.isLoading && shown.isEmpty() && (query.isNotBlank() || state.joining.isEmpty())) {
                item(key = "empty") {
                    EmptyNote(
                        if (query.isNotBlank()) "No chats match \"${query.trim()}\"."
                        else "Join your class with its code, and your classmates show up here.",
                        action = if (query.isBlank()) "Join or start a class" else null,
                        onAction = onOpenClasses
                    )
                }
            }
            items(shown, key = { it.id }, contentType = { "conversation" }) { conversation ->
                val isSelected = conversation.id in selectedIds
                val toggle = {
                    selectedIds = if (isSelected) selectedIds - conversation.id else selectedIds + conversation.id
                }
                ConversationRow(
                    conversation = conversation,
                    selected = isSelected,
                    onClick = {
                        when {
                            selecting -> toggle()
                            conversation.isGroup -> onOpenGroupChat(conversation.id)
                            else -> onOpenPeerChat(conversation.id)
                        }
                    },
                    onLongClick = toggle,
                    modifier = Modifier
                        .animateItem()
                        .background(MaterialTheme.colorScheme.background)
                )
            }
        }
    }

    if (confirmDelete && selecting) {
        DeleteDialog(
            conversations = selected,
            onConfirm = {
                onDelete(selected)
                selectedIds = emptyList()
                confirmDelete = false
            },
            onDismiss = { confirmDelete = false }
        )
    }
    state.joining.find { it.code == stoppingCode }?.let { joining ->
        Question(
            title = "Stop joining ${joining.title()}?",
            text = "You can enter the code again at any time.",
            confirm = "Stop joining",
            onConfirm = {
                stoppingCode = null
                onStopJoining(joining.code)
            },
            dismiss = "Keep waiting",
            onDismiss = { stoppingCode = null }
        )
    }
    if (newGroupOpen) {
        NewGroupSheet(
            people = state.people,
            onCreate = { name, members ->
                newGroupOpen = false
                onCreateGroup(name, members)
            },
            onDismiss = { newGroupOpen = false }
        )
    }
}

private enum class BarMode { TITLE, SEARCH, SELECTION }

@Composable
private fun TitleBar(
    onSearch: () -> Unit,
    onOpenUsers: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenSettings: () -> Unit
) {
    FieldTopBar(
        title = { Text("BackRow", style = MaterialTheme.typography.headlineMedium) },
        actions = {
            IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, contentDescription = "Search chats") }
            IconButton(onClick = onOpenStatus) { Icon(Icons.Rounded.DonutLarge, contentDescription = "Status") }
            IconButton(onClick = onOpenUsers) { Icon(Icons.Rounded.Group, contentDescription = "People") }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Settings") }
        }
    )
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.backRow
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    FieldTopBar(
        title = {
            Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text("Search chats", style = MaterialTheme.typography.bodyLarge, color = colors.onFieldMuted)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onField),
                    cursorBrush = SolidColor(colors.live),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics { contentDescription = "Search chats" }
                )
            }
        },
        navigationIcon = { Icon(Icons.Rounded.Search, null, Modifier.padding(12.dp)) },
        actions = {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close search") }
        }
    )
}

@Composable
private fun SelectionBar(count: Int, onDelete: () -> Unit, onClose: () -> Unit) {
    FieldTopBar(
        title = { Text("$count selected", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Clear selection") }
        },
        actions = {
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, contentDescription = "Delete selected chats") }
        }
    )
}

@Composable
private fun RadarField(
    state: ChatListState,
    onPeerClick: (String) -> Unit,
    onSeeAll: () -> Unit,
    onRequestPermissions: () -> Unit,
    onScanAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.backRow
    val inRange = state.people.filter { it.isInRange }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(colors.field)
            .padding(bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Radar(
            you = state.yourName,
            yourPhotoUri = state.yourPhotoUri,
            peers = remember(inRange) { inRange.map { RadarPeer(it.id, it.name, it.isConnected) } },
            isScanning = state.isScanning,
            onPeerClick = onPeerClick
        )
        val (message, action) = when {
            !state.permissionsGranted ->
                "BackRow finds people over Bluetooth and Wi-Fi. Allow access to see who is around." to
                    ("Allow access" to onRequestPermissions)

            state.radioError != null -> state.radioError to ("Scan again" to onScanAgain)
            inRange.size > RADAR_CAPACITY -> "${inRange.size} people in range" to ("See everyone" to onSeeAll)
            inRange.isNotEmpty() -> {
                val people = if (inRange.size == 1) "1 person in range" else "${inRange.size} people in range"
                val connected = inRange.count { it.isConnected }
                (if (connected > 0) "$people, $connected connected" else people) to null
            }

            state.isScanning -> "Looking for people nearby" to null
            else -> "Getting ready to look for people nearby" to null
        }
        AnimatedContent(
            targetState = message to action?.first,
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith fadeOut() },
            label = "range status",
            modifier = Modifier.padding(top = 14.dp)
        ) { (text, actionLabel) ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onField,
                    textAlign = TextAlign.Center
                )
                if (actionLabel != null) {
                    Button(
                        onClick = { action?.second?.invoke() },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.onField, contentColor = colors.field)
                    ) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String, action: String?, onAction: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 36.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) Button(onClick = onAction) { Text(action, style = MaterialTheme.typography.labelLarge) }
    }
}

private fun JoiningItem.title() = name.ifBlank { "class ${ClassCode.display(code)}" }

@Composable
private fun JoiningRow(joining: JoiningItem, onStop: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Avatar(id = joining.code, name = joining.name, size = 54.dp, isGroup = true)
        Column(Modifier.weight(1f)) {
            Text("Joining ${joining.title()}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (joining.canWaitAnywhere) "Waiting for a classmate's phone to let you in"
                else "Waiting for a classmate nearby. Check the code if this takes long.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onStop) { Icon(Icons.Rounded.Close, contentDescription = "Stop joining ${joining.title()}") }
    }
}

@Composable
private fun ConversationRow(
    conversation: ConversationItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val background by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "row selection"
    )
    val unread = conversation.unreadCount > 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .combinedClickable(onLongClickLabel = "Select", onLongClick = onLongClick, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box {
            Avatar(
                id = conversation.id,
                name = conversation.name,
                size = 54.dp,
                isGroup = conversation.isGroup,
                isLive = conversation.isConnected,
                modifier = Modifier.sharedAvatar(conversation.id)
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = scaleIn(arrivalSpring()),
                exit = scaleOut(),
                modifier = Modifier.align(Alignment.BottomEnd)
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .size(22.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(3.dp)
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                conversation.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                conversation.sentStatus?.let { DeliveryMark(it) }
                Text(
                    conversation.preview,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (conversation.time > 0L) {
                Text(
                    formatWhen(context, conversation.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = unread,
                enter = scaleIn(arrivalSpring()),
                exit = scaleOut() + fadeOut()
            ) {
                // Holds the last count while it shrinks away.
                var count by remember { mutableStateOf(conversation.unreadCount) }
                if (unread) count = conversation.unreadCount
                Text(
                    if (count > 99) "99+" else count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(min = 22.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                        .semantics { contentDescription = "$count unread" }
                )
            }
        }
    }
}

@Composable
private fun DeleteDialog(conversations: List<ConversationItem>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val hasGroup = conversations.any { it.isGroup }
    val subject = if (conversations.size == 1) "the chat with ${conversations.first().name}" else "${conversations.size} chats"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $subject?") },
        text = {
            Text(
                "Messages, photos and files are removed from this phone only and can't be restored." +
                    if (hasGroup) " You'll also leave any selected group." else ""
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun NewGroupSheet(
    people: List<PersonItem>,
    onCreate: (String, Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var members by rememberSaveable { mutableStateOf(emptyList<String>()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column {
            Text(
                "New group",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("Group name") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            )
            Box(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(people, key = { it.id }) { person ->
                    SelectablePersonRow(
                        id = person.id,
                        name = person.name,
                        detail = if (person.isInRange) "In range" else person.about,
                        selected = person.id in members,
                        onSelectedChange = { members = if (it) members + person.id else members - person.id }
                    )
                }
            }
            Button(
                onClick = { onCreate(name, members.toSet()) },
                enabled = members.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text("Create group")
            }
        }
    }
}
