package com.aman4india.backrow.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.domain.repository.InternetRelayState
import com.aman4india.backrow.ui.components.FieldTopBar
import com.aman4india.backrow.ui.profile.ProfileFields
import com.aman4india.backrow.ui.profile.ProfileHeader
import com.aman4india.backrow.ui.profile.ProfileViewModel
import com.aman4india.backrow.ui.profile.actions

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenTerms: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
    internetViewModel: InternetDeliveryViewModel = hiltViewModel(),
    backgroundViewModel: BackgroundViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val internet by internetViewModel.state.collectAsStateWithLifecycle()
    val background by backgroundViewModel.enabled.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.saved.collect { snackbars.showSnackbar("Profile saved") } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { FieldTopBar("Your profile", onBack) },
        snackbarHost = { SnackbarHost(snackbars) }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
        ) {
            ProfileHeader(state, viewModel::onPictureSelected, height = 188.dp)
            ProfileFields(state, remember(viewModel) { viewModel.actions() }, saveLabel = "Save profile")
            InternetDelivery(internet, internetViewModel::setEnabled)
            RunInBackground(background, isBatteryRestricted(), backgroundViewModel::setEnabled)
            LegalLinks(onOpenTerms)
        }
    }
}

@Composable
internal fun LegalLinks(onOpenTerms: () -> Unit) {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    fun open(page: String) {
        runCatching { browser.openUri("$WEBSITE/$page") }
            .onFailure { Toast.makeText(context, "No browser found. The page is at $WEBSITE/$page", Toast.LENGTH_LONG).show() }
    }
    Column(Modifier.padding(start = 8.dp, bottom = 24.dp)) {
        TextButton(onClick = onOpenTerms) { Text("Terms of use") }
        TextButton(onClick = { open("privacy-policy") }) { Text("Privacy policy") }
        TextButton(onClick = { open("child-safety") }) { Text("Child safety") }
    }
}

private const val WEBSITE = "https://bpsctre.com/apps/backrow"

/** Takes effect at once, unlike the profile above it, which has its own save button. */
@Composable
fun InternetDelivery(state: InternetRelayState, onEnabledChange: (Boolean) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)
    ) {
        Text("Internet delivery", style = MaterialTheme.typography.titleLarge)
        SettingSwitch(
            title = "Reach people out of range",
            detail = when {
                !state.isEnabled -> "Off. Messages wait until people are in range."
                state.connectedRelays == 0 -> "Waiting for an internet connection."
                state.connectedRelays == 1 -> "Connected to 1 relay."
                else -> "Connected to ${state.connectedRelays} relays."
            },
            checked = state.isEnabled,
            onCheckedChange = onEnabledChange
        )
        Text(
            "Texts go through public relays run by volunteers, encrypted so only the person you write to can " +
                "read them. Relays can see your internet address and who a message is for. " +
                "Photos and files are sent only in range.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun RunInBackground(enabled: Boolean, batteryRestricted: Boolean, onEnabledChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)
    ) {
        Text("Background", style = MaterialTheme.typography.titleLarge)
        SettingSwitch(
            title = "Keep BackRow running",
            detail = if (enabled) {
                "On. You get messages, and pass on texts for others, when the app is closed. Uses some battery."
            } else {
                "Off. BackRow disconnects a minute after you leave it."
            },
            checked = enabled,
            onCheckedChange = onEnabledChange
        )
        if (enabled && batteryRestricted) {
            Text(
                "Your phone may still stop BackRow to save battery. To prevent that, open Battery on the next " +
                    "screen and choose Unrestricted.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                    )
                }
            ) { Text("Open app settings") }
        }
    }
}

/** Checked again whenever the screen comes back, for example from the system settings. */
@Composable
private fun isBatteryRestricted(): Boolean {
    val context = LocalContext.current
    var restricted by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val power = context.getSystemService(PowerManager::class.java)
        restricted = !power.isIgnoringBatteryOptimizations(context.packageName)
        onPauseOrDispose {}
    }
    return restricted
}

@Composable
private fun SettingSwitch(title: String, detail: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
