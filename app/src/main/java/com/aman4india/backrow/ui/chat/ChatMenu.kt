package com.aman4india.backrow.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.aman4india.backrow.ui.components.Question

@Composable
fun ChatMenu(name: String, isNearby: Boolean, onRemove: () -> Unit, onBlock: () -> Unit, onReport: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var blocking by rememberSaveable { mutableStateOf(false) }

    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Remove") },
                onClick = {
                    open = false
                    removing = true
                }
            )
            DropdownMenuItem(
                text = { Text("Block") },
                onClick = {
                    open = false
                    blocking = true
                }
            )
            DropdownMenuItem(
                text = { Text("Report") },
                onClick = {
                    open = false
                    onReport()
                }
            )
        }
    }

    if (removing) Question(
        title = "Remove $name?",
        text = "This deletes your chat. $name can't write to you until you meet or add each other again. " +
            "Groups you share stay as they are." +
            if (isNearby) " They stay in your list while they're nearby. To stop them now, block them." else "",
        confirm = "Remove",
        onConfirm = {
            removing = false
            onRemove()
        },
        dismiss = "Cancel",
        onDismiss = { removing = false }
    )
    if (blocking) Question(
        title = "Block $name?",
        text = "You won't get their messages, files or statuses, also not in groups you share. They aren't told. " +
            "Your texts to those groups still reach them. You can unblock them under People.",
        confirm = "Block",
        onConfirm = {
            blocking = false
            onBlock()
        },
        dismiss = "Cancel",
        onDismiss = { blocking = false }
    )
}
