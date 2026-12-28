package com.aman4india.bitchat.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.bitchat.ui.components.FieldTopBar
import com.aman4india.bitchat.ui.profile.ProfileFields
import com.aman4india.bitchat.ui.profile.ProfileHeader
import com.aman4india.bitchat.ui.profile.ProfileViewModel
import com.aman4india.bitchat.ui.profile.actions

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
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
        }
    }
}
