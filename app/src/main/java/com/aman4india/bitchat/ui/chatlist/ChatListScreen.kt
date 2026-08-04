package com.aman4india.bitchat.ui.chatlist

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatListScreen(
    onOpenPeerChat: (String) -> Unit,
    onOpenGroupChat: (String) -> Unit,
    onOpenUsers: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStatus: () -> Unit,
    viewModel: ChatListViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var menuExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var createGroupDialogOpen by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var selectedPeerIdsForGroup by remember { mutableStateOf(setOf<String>()) }
    var selectedPeerChatIds by remember { mutableStateOf(setOf<String>()) }
    var selectedGroupChatIds by remember { mutableStateOf(setOf<String>()) }

    val isSelectionMode = selectedPeerChatIds.isNotEmpty() || selectedGroupChatIds.isNotEmpty()
    val filteredPeers = state.peers.filter { peer ->
        if (searchQuery.isBlank()) return@filter true
        val query = searchQuery.trim().lowercase()
        peer.name.lowercase().contains(query) ||
            peer.about.lowercase().contains(query) ||
            peer.lastMessage.lowercase().contains(query)
    }

    val context = LocalContext.current
    var notificationPermissionGranted by remember { mutableStateOf(hasNotificationPermission(context)) }

    val nearbyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = requiredNearbyPermissions().all { permission -> grants[permission] == true }
        viewModel.onNearbyPermissionsChanged(allGranted)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionGranted = granted
    }

    LaunchedEffect(Unit) {
        val granted = hasNearbyPermissions(context)
        viewModel.onNearbyPermissionsChanged(granted)
        if (!granted) {
            nearbyPermissionLauncher.launch(requiredNearbyPermissions())
        }
        if (requiresNotificationPermission() && !notificationPermissionGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (createGroupDialogOpen) {
            AlertDialog(
                onDismissRequest = { createGroupDialogOpen = false },
                title = { Text("Create Group") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newGroupName,
                            onValueChange = { newGroupName = it },
                            label = { Text("Group name") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Select members")
                        state.peers.forEach { peer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            selectedPeerIdsForGroup = if (peer.id in selectedPeerIdsForGroup) {
                                                selectedPeerIdsForGroup - peer.id
                                            } else {
                                                selectedPeerIdsForGroup + peer.id
                                            }
                                        },
                                        onLongClick = {}
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(peer.name)
                                Checkbox(
                                    checked = peer.id in selectedPeerIdsForGroup,
                                    onCheckedChange = { checked ->
                                        selectedPeerIdsForGroup = if (checked) {
                                            selectedPeerIdsForGroup + peer.id
                                        } else {
                                            selectedPeerIdsForGroup - peer.id
                                        }
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.createGroup(newGroupName, selectedPeerIdsForGroup)
                        createGroupDialogOpen = false
                        newGroupName = ""
                        selectedPeerIdsForGroup = emptySet()
                    }) {
                        Text("Create")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { createGroupDialogOpen = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (!state.nearbyPermissionsGranted) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Nearby discovery needs Bluetooth and Location permissions.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { nearbyPermissionLauncher.launch(requiredNearbyPermissions()) }) {
                        Text("Grant Permissions")
                    }
                }
            }
        }

        if (requiresNotificationPermission() && !notificationPermissionGranted) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Enable notifications to be alerted for incoming messages.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }) {
                        Text("Enable Notifications")
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search chats") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = if (isSelectionMode) {
                    "Selected ${selectedPeerChatIds.size + selectedGroupChatIds.size}"
                } else {
                    "Chats"
                },
                style = MaterialTheme.typography.headlineSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isSelectionMode) {
                    Button(onClick = {
                        selectedPeerChatIds.forEach(viewModel::deleteDirectChat)
                        selectedGroupChatIds.forEach(viewModel::deleteGroupChat)
                        selectedPeerChatIds = emptySet()
                        selectedGroupChatIds = emptySet()
                    }) {
                        Text("Delete")
                    }
                    TextButton(onClick = {
                        selectedPeerChatIds = emptySet()
                        selectedGroupChatIds = emptySet()
                    }) {
                        Text("Cancel")
                    }
                } else {
                    TextButton(onClick = { createGroupDialogOpen = true }) {
                        Text("New Group")
                    }
                    TextButton(onClick = onOpenUsers) {
                        Text("Users")
                    }
                }
                IconButton(onClick = { menuExpanded = true }) {
                    Text("⋮")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Status") },
                        onClick = {
                            menuExpanded = false
                            onOpenStatus()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Profile Settings") },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        }
                    )
                }
            }
        }

        if (state.isLoading) {
            CircularProgressIndicator()
        } else if (filteredPeers.isEmpty() && state.groups.isEmpty()) {
            Text(
                text = "No peers yet. Once devices are discovered, chats will show here.",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.groups.isNotEmpty()) {
                    item {
                        Text(text = "Groups", style = MaterialTheme.typography.titleMedium)
                    }
                    items(state.groups, key = { it.id }) { group ->
                        val selected = group.id in selectedGroupChatIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectionMode) {
                                            selectedGroupChatIds = if (selected) selectedGroupChatIds - group.id else selectedGroupChatIds + group.id
                                        } else {
                                            onOpenGroupChat(group.id)
                                        }
                                    },
                                    onLongClick = {
                                        selectedGroupChatIds = selectedGroupChatIds + group.id
                                    }
                                )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(text = group.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${group.memberCount} members",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                if (state.peers.isNotEmpty()) {
                    item {
                        Text(text = "Direct", style = MaterialTheme.typography.titleMedium)
                    }
                }
                items(filteredPeers, key = { it.id }) { peer ->
                    val selected = peer.id in selectedPeerChatIds
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (isSelectionMode) {
                                        selectedPeerChatIds = if (selected) selectedPeerChatIds - peer.id else selectedPeerChatIds + peer.id
                                    } else {
                                        viewModel.connectToPeer(peer.id)
                                        onOpenPeerChat(peer.id)
                                    }
                                },
                                onLongClick = {
                                    selectedPeerChatIds = selectedPeerChatIds + peer.id
                                }
                            )
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AsyncImage(
                                model = peer.profilePictureUri,
                                contentDescription = "${peer.name} profile",
                                modifier = Modifier
                                    .height(46.dp)
                                    .fillMaxWidth(0.15f)
                                    .clip(CircleShape)
                            )
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = peer.name, style = MaterialTheme.typography.titleMedium)
                                    if (peer.lastMessageTime > 0L) {
                                        Text(
                                            text = formatChatTime(peer.lastMessageTime),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                Text(
                                    text = if (peer.lastMessage.isNotBlank()) peer.lastMessage else peer.about,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.error != null) {
            Text(
                text = state.error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun formatChatTime(timestamp: Long): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
}

private fun hasNearbyPermissions(context: Context): Boolean {
    return requiredNearbyPermissions().all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}

private fun requiredNearbyPermissions(): Array<String> {
    val permissions = mutableListOf(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        permissions += Manifest.permission.BLUETOOTH_SCAN
        permissions += Manifest.permission.BLUETOOTH_CONNECT
        permissions += Manifest.permission.BLUETOOTH_ADVERTISE
    }


    return permissions.toTypedArray()
}

private fun requiresNotificationPermission(): Boolean {
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

private fun hasNotificationPermission(context: Context): Boolean {
    if (!requiresNotificationPermission()) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
}

