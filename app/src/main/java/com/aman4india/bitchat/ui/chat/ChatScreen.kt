package com.aman4india.bitchat.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.bitchat.ui.conversation.ConversationActions
import com.aman4india.bitchat.ui.conversation.ConversationScreen
import com.aman4india.bitchat.ui.conversation.LinkState

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onBack) {
        ConversationActions(
            onBack = onBack,
            onInputChange = viewModel::onInputChange,
            onSend = viewModel::sendText,
            onAttach = viewModel::sendMedia,
            onRetry = viewModel::retry,
            onReconnect = viewModel::reconnect,
            onVisible = viewModel::onVisible,
            onHidden = viewModel::onHidden
        )
    }
    ConversationScreen(state, viewModel.notices, actions) {
        if (state.canManage) {
            ChatMenu(
                name = state.title,
                isNearby = state.link != LinkState.OUT_OF_RANGE,
                onRemove = { viewModel.remove(onBack) },
                onBlock = { viewModel.block(onBack) }
            )
        }
    }
}
