package com.aman4india.backrow.ui.classes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.PersonRow
import com.aman4india.backrow.ui.components.Question
import com.aman4india.backrow.ui.friend.ButtonLabel
import com.aman4india.backrow.ui.friend.CodePanel
import com.aman4india.backrow.ui.friend.shareText
import com.aman4india.backrow.ui.theme.backRow

@Composable
fun ClassInfoScreen(onBack: () -> Unit, viewModel: ClassInfoViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    ClassInfoContent(
        state = state,
        onBack = onBack,
        onShare = {
            context.shareText(
                "Join ${state.name} on BackRow: ${state.link}\n\n" +
                    "If tapping the link does nothing, copy this message. Then in BackRow tap New, Join or start a class, " +
                    "Paste a class link. Near a classmate you can also type the code: ${state.code}"
            )
        },
        onNewCode = viewModel::makeNewCode,
        onRemove = viewModel::remove
    )
}

@Composable
fun ClassInfoContent(
    state: ClassInfoState,
    onBack: () -> Unit = {},
    onShare: () -> Unit = {},
    onNewCode: () -> Unit = {},
    onRemove: (String) -> Unit = {}
) {
    var confirmNewCode by rememberSaveable { mutableStateOf(false) }
    var removingId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { FieldTopBar(state.name, onBack) }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
        ) {
            if (state.code.isEmpty()) return@LazyColumn
            item(key = "code") {
                CodePanel(state.link, "Class QR code") {
                    SelectionContainer {
                        Text(
                            state.code,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.backRow.onField,
                            textAlign = TextAlign.Center,
                            // Read out one by one, not as a word.
                            modifier = Modifier.semantics { contentDescription = "Class code " + state.code.toList().joinToString(" ") }
                        )
                    }
                }
            }
            item(key = "actions") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 24.dp)
                ) {
                    Button(onClick = onShare, modifier = Modifier.fillMaxWidth()) {
                        ButtonLabel(Icons.Rounded.Share, "Send class link")
                    }
                    Text(
                        "Anyone with the code or link can join, read new messages and see who is in the class, " +
                            "so share it only with classmates.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.canManage) TextButton(onClick = { confirmNewCode = true }) { Text("Make a new code") }
                }
            }
            item(key = "title") {
                Text(
                    if (state.members.size == 1) "1 member" else "${state.members.size} members",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)
                )
            }
            items(state.members, key = { it.id }) { member ->
                PersonRow(
                    id = member.id,
                    name = member.name,
                    detail = member.detail,
                    modifier = Modifier.animateItem(),
                    trailing = {
                        if (member.canRemove) {
                            TextButton(
                                onClick = { removingId = member.id },
                                modifier = Modifier.semantics { contentDescription = "Remove ${member.name}" }
                            ) { Text("Remove") }
                        }
                    }
                )
            }
        }
    }

    state.members.find { it.id == removingId }?.let { member ->
        Question(
            title = "Remove ${member.name}?",
            text = "They get no more messages from the class. The class gets a new code, so the old one stops working.",
            confirm = "Remove",
            onConfirm = {
                removingId = null
                onRemove(member.id)
            },
            dismiss = "Cancel",
            onDismiss = { removingId = null }
        )
    }
    if (confirmNewCode) Question(
        title = "Make a new code?",
        text = "The old code and links stop working. Everyone who is in the class stays.",
        confirm = "Make new code",
        onConfirm = {
            confirmNewCode = false
            onNewCode()
        },
        dismiss = "Cancel",
        onDismiss = { confirmNewCode = false }
    )
}
