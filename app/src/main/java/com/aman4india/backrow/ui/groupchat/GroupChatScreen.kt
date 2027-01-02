@file:OptIn(ExperimentalMaterial3Api::class)

package com.aman4india.backrow.ui.groupchat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.ui.components.SelectablePersonRow
import com.aman4india.backrow.ui.conversation.ConversationActions
import com.aman4india.backrow.ui.conversation.ConversationScreen
import com.aman4india.backrow.ui.report.ReportSheet
import com.aman4india.backrow.ui.report.ReportTarget
import com.aman4india.backrow.ui.report.toReportTarget

@Composable
fun GroupChatScreen(
    onBack: () -> Unit,
    onOpenClassInfo: () -> Unit,
    viewModel: GroupChatViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val isClass by viewModel.isClass.collectAsStateWithLifecycle()
    var membersOpen by rememberSaveable { mutableStateOf(false) }
    var reporting by rememberSaveable { mutableStateOf<ReportTarget?>(null) }
    val actions = remember(viewModel, onBack) {
        ConversationActions(
            onBack = onBack,
            onInputChange = viewModel::onInputChange,
            onSend = viewModel::sendText,
            onAttach = viewModel::sendMedia,
            onRetry = viewModel::retry,
            onReconnect = viewModel::reconnect,
            onVisible = viewModel::onVisible,
            onHidden = viewModel::onHidden,
            onReport = { reporting = it.toReportTarget("Unknown person") }
        )
    }

    ConversationScreen(state, viewModel.notices, actions) {
        if (isClass) {
            IconButton(onClick = onOpenClassInfo) {
                Icon(Icons.Rounded.QrCode2, contentDescription = "Class code and members")
            }
        } else {
            IconButton(onClick = { membersOpen = true }, enabled = state.isReady) {
                Icon(Icons.Rounded.GroupAdd, contentDescription = "Manage members")
            }
        }
    }

    reporting?.let { ReportSheet(it, onDismiss = { reporting = null }) }
    if (membersOpen) {
        MembersSheet(
            members = members,
            onSave = {
                viewModel.updateMembers(it)
                membersOpen = false
            },
            onDismiss = { membersOpen = false }
        )
    }
}

@Composable
private fun MembersSheet(
    members: List<GroupMemberItem>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    // Taken once when the sheet opens, so people coming into range don't undo your choices.
    var selected by remember { mutableStateOf(members.filter { it.selected }.map { it.id }.toSet()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column {
            Text(
                "Members",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(members, key = { it.id }) { member ->
                    SelectablePersonRow(
                        id = member.id,
                        name = member.name,
                        detail = member.about,
                        selected = member.id in selected,
                        onSelectedChange = { selected = if (it) selected + member.id else selected - member.id }
                    )
                }
            }
            Button(
                onClick = { onSave(selected) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text("Save members")
            }
        }
    }
}
