package com.aman4india.backrow.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aman4india.backrow.ui.conversation.ConversationActions
import com.aman4india.backrow.ui.conversation.ConversationScreen
import com.aman4india.backrow.ui.conversation.LinkState
import com.aman4india.backrow.ui.report.ReportSheet
import com.aman4india.backrow.ui.report.ReportTarget
import com.aman4india.backrow.ui.report.toReportTarget

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var reporting by rememberSaveable { mutableStateOf<ReportTarget?>(null) }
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
    ConversationScreen(state, viewModel.notices, actions.copy(onReport = { reporting = it.toReportTarget(state.title) })) {
        if (state.canManage) {
            ChatMenu(
                name = state.title,
                isNearby = state.link != LinkState.OUT_OF_RANGE,
                onRemove = { viewModel.remove(onBack) },
                onBlock = { viewModel.block(onBack) },
                onReport = { reporting = ReportTarget(viewModel.currentId, state.title) }
            )
        }
    }
    reporting?.let { ReportSheet(it, onDismiss = { reporting = null }, onBlocked = onBack) }
}
