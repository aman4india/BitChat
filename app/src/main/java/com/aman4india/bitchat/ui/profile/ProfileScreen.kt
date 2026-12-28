package com.aman4india.bitchat.ui.profile

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.bitchat.ui.theme.bitChat

@Composable
fun ProfileScreen(
    onProfileSaved: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.saved.collect { onProfileSaved() } }
    ProfileContent(state, remember(viewModel) { viewModel.actions() }, viewModel::onPictureSelected)
}

@Composable
fun ProfileContent(state: ProfileState, actions: ProfileActions, onPictureSelected: (Uri) -> Unit = {}) {
    val colors = MaterialTheme.bitChat
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.imePadding()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.field)
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(top = 24.dp)
            ) {
                Text(
                    "Chat with people around you, no internet needed",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.onField
                )
            }
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
            ) {
                ProfileHeader(state, onPictureSelected, height = 220.dp)
                ProfileFields(state, actions, saveLabel = "Create profile")
            }
        }
    }
}
