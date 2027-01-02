@file:OptIn(ExperimentalMaterial3Api::class)

package com.aman4india.backrow.ui.report

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aman4india.backrow.BuildConfig
import com.aman4india.backrow.domain.model.User

/** [onBlocked] runs after the person was also blocked. */
@Composable
fun ReportSheet(
    target: ReportTarget,
    onDismiss: () -> Unit,
    onBlocked: () -> Unit = {},
    viewModel: ReportViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val person by produceState<User?>(null, target.userId) { value = viewModel.find(target.userId) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ReportContent(target, canBlock = person?.isBlocked == false) { reason, details, block ->
            context.emailReport(reportText(target, reason, details, person?.relayKey, BuildConfig.VERSION_NAME))
            if (block) viewModel.block(target.userId, onBlocked)
            onDismiss()
        }
    }
}

@Composable
fun ReportContent(
    target: ReportTarget,
    canBlock: Boolean,
    onReport: (ReportReason, details: String, block: Boolean) -> Unit
) {
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var details by rememberSaveable { mutableStateOf("") }
    var block by rememberSaveable { mutableStateOf(true) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (target.kind == null) "Report ${target.name}" else "Report this ${target.kind} from ${target.name}",
            style = MaterialTheme.typography.titleLarge
        )
        if (target.text != null) {
            Text("“${target.text}”", style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.selectableGroup()) {
            ReportReason.entries.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(selected = reason == option, role = Role.RadioButton) { reason = option }
                        .heightIn(min = 48.dp)
                ) {
                    RadioButton(selected = reason == option, onClick = null)
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        OutlinedTextField(
            value = details,
            onValueChange = { details = it.take(1_000) },
            label = { Text("What happened? (optional)") },
            minLines = 2,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        if (canBlock) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = block, role = Role.Switch, onValueChange = { block = it })
                    .padding(vertical = 8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Also block ${target.name}", style = MaterialTheme.typography.titleMedium)
                    Text("You can unblock them under People.", style = MaterialTheme.typography.bodyMedium, color = muted)
                }
                Switch(checked = block, onCheckedChange = null)
            }
        }
        Text(
            "Your email app opens with the report, and nothing is sent until you send it there. BackRow's developer " +
                "will see your email address. ${target.name} isn't told. If someone is in danger, contact the police first.",
            style = MaterialTheme.typography.bodyMedium,
            color = muted
        )
        Button(
            onClick = { reason?.let { onReport(it, details, canBlock && block) } },
            enabled = reason != null,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) { Text("Continue to email") }
    }
}

internal fun Context.emailReport(text: String, address: String = BuildConfig.REPORT_EMAIL) {
    val uri = Uri.parse("mailto:${Uri.encode(address, "@")}?subject=${Uri.encode("BackRow report")}&body=${Uri.encode(text)}")
    try {
        startActivity(Intent(Intent.ACTION_SENDTO, uri))
    } catch (_: ActivityNotFoundException) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("BackRow report", text))
        Toast.makeText(this, "No email app found. The report is copied. Send it to $address.", Toast.LENGTH_LONG).show()
    }
}
