package com.aman4india.backrow.ui.chat

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.data.media.MediaStorage
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.isPermanentId
import com.aman4india.backrow.domain.repository.InternetRelay
import com.aman4india.backrow.domain.repository.MessageRepository
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.UserRepository
import com.aman4india.backrow.notifications.BackRowNotificationManager
import com.aman4india.backrow.ui.conversation.ConversationState
import com.aman4india.backrow.ui.conversation.LinkState
import com.aman4india.backrow.ui.conversation.MAX_MESSAGE_LENGTH
import com.aman4india.backrow.ui.conversation.linkTo
import com.aman4india.backrow.ui.conversation.toItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val p2pConnectionManager: P2pConnectionManager,
    private val internetRelay: InternetRelay,
    private val mediaStorage: MediaStorage,
    private val notificationManager: BackRowNotificationManager
) : ViewModel() {

    private val peerId: String = savedStateHandle.get<String>("peerId").orEmpty()

    private val _state = MutableStateFlow(ConversationState(id = peerId))
    val state: StateFlow<ConversationState> = _state.asStateFlow()

    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices: Flow<String> = _notices.receiveAsFlow()

    // The peer's id changes from an endpoint id to a permanent one the first time they connect.
    private val currentPeerId = MutableStateFlow(peerId)
    val currentId: String get() = currentPeerId.value

    init {
        viewModelScope.launch {
            val localUserId = userRepository.getLocalUser()?.id
            if (localUserId == null) {
                _state.update { it.copy(blockedReason = "Create your profile before chatting.") }
                return@launch
            }
            _state.update { it.copy(isReady = true) }
            launch { followPeer() }
            launch { followMessages(localUserId) }
            messageRepository.connect(peerId)
        }
    }

    private suspend fun followPeer() {
        combine(
            userRepository.observePeer(peerId),
            p2pConnectionManager.connectionState,
            internetRelay.state
        ) { peer, connection, internet ->
            val around = when {
                peer?.relayKey == null -> "Out of range"
                peer.pendingInvite != null -> "Waiting for their phone"
                internet.isOnline -> "Over the internet"
                connection.connectedPeerIds.isNotEmpty() -> "Through people nearby"
                else -> "Out of range"
            }
            Triple(peer, connection.linkTo(peer), around to internet.isEnabled)
        }.collect { (peer, link, remote) ->
            val (around, internetEnabled) = remote
            val hasKey = peer?.relayKey != null
            peer?.let { currentPeerId.value = it.id }
            _state.update {
                it.copy(
                    title = peer?.name ?: it.title.ifBlank { "Unknown person" },
                    blockedReason = if (peer?.isBlocked == true) "You blocked ${peer.name}. You can unblock them under People." else null,
                    canManage = peer != null && !peer.isBlocked && isPermanentId(peer.id),
                    subtitle = if (peer?.isBlocked == true) "Blocked" else when (link) {
                        LinkState.CONNECTED -> "Connected"
                        LinkState.CONNECTING -> "Connecting"
                        LinkState.IN_RANGE -> "In range"
                        LinkState.OUT_OF_RANGE -> around
                    },
                    canUseInternet = hasKey && internetEnabled,
                    canUseBridge = hasKey,
                    link = link
                )
            }
        }
    }

    private suspend fun followMessages(localUserId: String) {
        currentPeerId.flatMapLatest { messageRepository.getDirectMessages(localUserId, it) }
            .map { messages -> messages.map { it.toItem(localUserId) } }
            .distinctUntilChanged()
            .collect { messages -> _state.update { it.copy(messages = messages) } }
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value.take(MAX_MESSAGE_LENGTH)) }
    }

    fun sendText() {
        val text = _state.value.input.trim()
        if (text.isEmpty() || !_state.value.isReady) return
        _state.update { it.copy(input = "") }
        viewModelScope.launch { messageRepository.sendDirect(currentPeerId.value, text, MessageType.TEXT) }
    }

    fun sendMedia(uri: Uri, type: MessageType) {
        viewModelScope.launch {
            val stored = mediaStorage.import(uri)
            if (stored == null) {
                _notices.send("Couldn't open that file. Try picking it again.")
            } else {
                messageRepository.sendDirect(currentPeerId.value, stored.toString(), type)
            }
        }
    }

    fun retry(messageId: String) {
        viewModelScope.launch { messageRepository.retry(messageId) }
    }

    fun reconnect() {
        viewModelScope.launch { messageRepository.connect(currentPeerId.value) }
    }

    fun remove(onDone: () -> Unit) {
        viewModelScope.launch {
            messageRepository.removePerson(currentPeerId.value)
            onDone()
        }
    }

    fun block(onDone: () -> Unit) {
        viewModelScope.launch {
            messageRepository.setBlocked(currentPeerId.value, true)
            onDone()
        }
    }

    fun onVisible() {
        notificationManager.onConversationOpened(currentPeerId.value)
        viewModelScope.launch { messageRepository.markDirectRead(currentPeerId.value) }
    }

    fun onHidden() = notificationManager.onConversationClosed(currentPeerId.value)
}
