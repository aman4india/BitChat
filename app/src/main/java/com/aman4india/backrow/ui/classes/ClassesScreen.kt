package com.aman4india.backrow.ui.classes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.components.Question
import com.aman4india.backrow.ui.friend.ButtonLabel
import com.aman4india.backrow.ui.friend.clipboardText
import com.aman4india.backrow.ui.friend.scanOptions
import com.journeyapps.barcodescanner.ScanContract

class ClassesActions(
    val onCodeChange: (String) -> Unit = {},
    val onJoin: () -> Unit = {},
    val onScan: () -> Unit = {},
    val onPaste: () -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onJoinFound: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)

/** [onDone] gets the class to open, or null when we still have to wait for a classmate. */
@Composable
fun ClassesScreen(onBack: () -> Unit, onDone: (String?) -> Unit, viewModel: ClassesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbars = remember { SnackbarHostState() }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::onScanned)
    }
    LaunchedEffect(viewModel) { viewModel.notices.collect { snackbars.showSnackbar(it) } }
    LaunchedEffect(viewModel) { viewModel.done.collect(onDone) }

    ClassesContent(
        state = state,
        snackbars = snackbars,
        onBack = onBack,
        actions = ClassesActions(
            onCodeChange = viewModel::onCodeChange,
            onJoin = viewModel::joinTyped,
            onScan = { scanner.launch(scanOptions("Point the camera at a classmate's class code")) },
            onPaste = { viewModel.onPasted(context.clipboardText()) },
            onNameChange = viewModel::onNameChange,
            onCreate = viewModel::create,
            onJoinFound = viewModel::joinFound,
            onDismiss = viewModel::dismiss
        )
    )
}

@Composable
fun ClassesContent(
    state: ClassesState,
    actions: ClassesActions,
    onBack: () -> Unit = {},
    snackbars: SnackbarHostState = remember { SnackbarHostState() }
) {
    val shape = RoundedCornerShape(16.dp)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { FieldTopBar("Classes", onBack) },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            Text("Join your class", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = state.code,
                onValueChange = actions.onCodeChange,
                label = { Text("Class code") },
                singleLine = true,
                shape = shape,
                textStyle = MaterialTheme.typography.headlineMedium,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(onGo = { actions.onJoin() }),
                modifier = Modifier.fillMaxWidth()
            )
            Note("A typed code works when someone from the class is near you. Their QR code or link works from anywhere.")
            Button(onClick = actions.onJoin, enabled = state.code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Join class", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(onClick = actions.onScan, modifier = Modifier.fillMaxWidth()) {
                ButtonLabel(Icons.Rounded.QrCodeScanner, "Scan a class code")
            }
            OutlinedButton(onClick = actions.onPaste, modifier = Modifier.fillMaxWidth()) {
                ButtonLabel(Icons.Rounded.ContentPaste, "Paste a class link")
            }

            Text("Start a class", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 28.dp))
            OutlinedTextField(
                value = state.newName,
                onValueChange = actions.onNameChange,
                label = { Text("Class name") },
                placeholder = { Text("BSc Physics, 2nd year") },
                singleLine = true,
                shape = shape,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )
            Note("You get a code to share. Only you can remove people or change the code.")
            Button(onClick = actions.onCreate, enabled = state.newName.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Start class", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    state.found?.let { link ->
        Question(
            title = if (link.name.isBlank()) "Join this class?" else "Join ${link.name}?",
            text = "Everyone in the class will see your name and can write to you.",
            confirm = "Join class",
            onConfirm = actions.onJoinFound,
            dismiss = "Cancel",
            onDismiss = actions.onDismiss
        )
    }
}

@Composable
private fun Note(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)
