package com.aman4india.backrow.ui.terms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aman4india.backrow.BuildConfig
import com.aman4india.backrow.ui.components.FieldTopBar

/** Asks for agreement if there is an [onAccept], and otherwise only shows the terms. */
@Composable
fun TermsScreen(onBack: (() -> Unit)? = null, onAccept: (() -> Unit)? = null, contactEmail: String = BuildConfig.REPORT_EMAIL) {
    var agreed by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (onBack != null) FieldTopBar("Terms of use", onBack) else FieldTopBar(title = { Text("Terms of use") })
        },
        bottomBar = {
            if (onAccept != null) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(
                    Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = agreed, role = Role.Checkbox, onValueChange = { agreed = it })
                            .padding(vertical = 12.dp)
                    ) {
                        Checkbox(checked = agreed, onCheckedChange = null)
                        Text("I'm 18 or older and I agree to these terms", style = MaterialTheme.typography.bodyLarge)
                    }
                    Button(
                        onClick = onAccept,
                        enabled = agreed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                    ) { Text("Continue") }
                }
            }
        }
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            terms(contactEmail).forEach { section ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        section.title,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(section.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
