package com.aman4india.backrow.ui.friend

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.Question
import com.aman4india.backrow.ui.theme.backRow
import com.journeyapps.barcodescanner.ScanContract

class AddFriendActions(
    val onScan: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onPaste: () -> Unit = {},
    val onNewCode: () -> Unit = {},
    val onAdd: () -> Unit = {},
    val onOpenChat: (String) -> Unit = {},
    val onDismiss: () -> Unit = {}
)

@Composable
fun AddFriendScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    viewModel: AddFriendViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbars = remember { SnackbarHostState() }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::onScanned)
    }
    LaunchedEffect(viewModel) { viewModel.notices.collect { snackbars.showSnackbar(it) } }
    LaunchedEffect(viewModel) { viewModel.openChat.collect(onOpenChat) }

    AddFriendContent(
        state = state,
        snackbars = snackbars,
        onBack = onBack,
        actions = AddFriendActions(
            onScan = {
                scanner.launch(scanOptions("Point the camera at your friend's BackRow code"))
            },
            onShare = { context.shareLink(state.myLink) },
            onPaste = { viewModel.onPasted(context.clipboardText()) },
            onNewCode = viewModel::makeNewCode,
            onAdd = viewModel::add,
            onOpenChat = {
                viewModel.dismiss()
                onOpenChat(it)
            },
            onDismiss = viewModel::dismiss
        )
    )
}

@Composable
fun AddFriendContent(
    state: AddFriendState,
    actions: AddFriendActions,
    onBack: () -> Unit = {},
    snackbars: SnackbarHostState = remember { SnackbarHostState() }
) {
    var confirmNewCode by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { FieldTopBar("Add a friend", onBack) },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            CodePanel(state.myLink, "Your friend code") {
                Text(
                    state.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.backRow.onField,
                    textAlign = TextAlign.Center
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp)
            ) {
                Button(onClick = actions.onScan, modifier = Modifier.fillMaxWidth()) {
                    ButtonLabel(Icons.Rounded.QrCodeScanner, "Scan a friend's code")
                }
                OutlinedButton(
                    onClick = actions.onShare,
                    enabled = state.myLink.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { ButtonLabel(Icons.Rounded.Share, "Send my link") }
                OutlinedButton(onClick = actions.onPaste, modifier = Modifier.fillMaxWidth()) {
                    ButtonLabel(Icons.Rounded.ContentPaste, "Paste a friend's link")
                }
                Text(
                    "Only one of you has to do this. Anyone with your code or link can add you and write to you, " +
                        "so send it only to people you know.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
                TextButton(onClick = { confirmNewCode = true }) { Text("Make a new code") }
            }
        }
    }

    when {
        state.found != null -> Question(
            title = "Add ${state.found.name}?",
            text = "You can chat as soon as their phone is online or nearby. " +
                "Only add them if the code or link came from them.",
            confirm = "Add friend",
            onConfirm = actions.onAdd,
            dismiss = "Cancel",
            onDismiss = actions.onDismiss
        )

        state.addedYou != null -> Question(
            title = "${state.addedYou.name} added you",
            text = "You can write to each other now.",
            confirm = "Open chat",
            onConfirm = { actions.onOpenChat(state.addedYou.id) },
            dismiss = "Later",
            onDismiss = actions.onDismiss
        )

        confirmNewCode -> Question(
            title = "Make a new code?",
            text = "Your old code and links stop working. Friends you already have stay.",
            confirm = "Make new code",
            onConfirm = {
                confirmNewCode = false
                actions.onNewCode()
            },
            dismiss = "Cancel",
            onDismiss = { confirmNewCode = false }
        )
    }
}

private fun Context.shareLink(link: String) = shareText(
    "Add me on BackRow: $link\n\n" +
        "If tapping the link does nothing, copy this message. Then in BackRow open People, Add a friend, Paste a friend's link."
)
