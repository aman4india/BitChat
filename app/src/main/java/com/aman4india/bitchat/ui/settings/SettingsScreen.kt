package com.aman4india.bitchat.ui.settings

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.bitchat.domain.repository.InternetRelayState
import com.aman4india.bitchat.ui.components.FieldTopBar
import com.aman4india.bitchat.ui.profile.ProfileFields
import com.aman4india.bitchat.ui.profile.ProfileHeader
import com.aman4india.bitchat.ui.profile.ProfileViewModel
import com.aman4india.bitchat.ui.profile.actions

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
    internetViewModel: InternetDeliveryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val internet by internetViewModel.state.collectAsStateWithLifecycle()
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
        }
    }
}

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
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .toggleable(value = state.isEnabled, role = Role.Switch, onValueChange = onEnabledChange)
                .padding(vertical = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("Reach people out of range", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !state.isEnabled -> "Off. Messages wait until people are in range."
                        state.connectedRelays == 0 -> "Waiting for an internet connection."
                        state.connectedRelays == 1 -> "Connected to 1 relay."
                        else -> "Connected to ${state.connectedRelays} relays."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = state.isEnabled, onCheckedChange = null)
        }
        Text(
            "Texts go through public relays run by volunteers, encrypted so only the person you write to can " +
                "read them. Relays can see your internet address and who a message is for. " +
                "Photos and files are sent only in range.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
