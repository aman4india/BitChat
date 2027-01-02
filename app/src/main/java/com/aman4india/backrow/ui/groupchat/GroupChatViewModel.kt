package com.aman4india.backrow.ui.groupchat

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.backrow.data.media.MediaStorage
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.repository.GroupRepository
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GroupChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val groupRepository: GroupRepository,
    private val p2pConnectionManager: P2pConnectionManager,
    private val internetRelay: InternetRelay,
    private val mediaStorage: MediaStorage,
    private val notificationManager: BackRowNotificationManager
) : ViewModel() {

    private val groupId: String = savedStateHandle.get<String>("groupId").orEmpty()

    private val _state = MutableStateFlow(ConversationState(id = groupId, isGroup = true))
    val state: StateFlow<ConversationState> = _state.asStateFlow()

    private val _members = MutableStateFlow<List<GroupMemberItem>>(emptyList())
    val members: StateFlow<List<GroupMemberItem>> = _members.asStateFlow()

    /** People join a class by code, so its members aren't picked from a list. */
    val isClass: StateFlow<Boolean> = groupRepository.observeGroup(groupId).map { it?.classCode != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices: Flow<String> = _notices.receiveAsFlow()

    private var memberIds: Set<String> = emptySet()

    init {
        viewModelScope.launch {
            val localUserId = userRepository.getLocalUser()?.id
            if (localUserId == null) {
                _state.update { it.copy(blockedReason = "Create your profile before chatting.") }
                return@launch
            }
            launch { followGroup(localUserId) }
            launch { followMessages(localUserId) }
        }
    }

    private suspend fun followGroup(localUserId: String) {
        combine(
            groupRepository.observeGroup(groupId),
            groupRepository.observeGroupMemberIds(groupId),
            userRepository.getPeers(),
            combine(p2pConnectionManager.connectionState, internetRelay.state, ::Pair)
        ) { group, ids, peers, (connection, internet) ->
            memberIds = ids.toSet()
            _members.value = peers.filter { !it.isBlocked || it.id in memberIds }.map { GroupMemberItem(it.id, it.name, it.about, it.id in memberIds) }

            val others = peers.filter { it.id in memberIds }
            val connected = others.count { connection.linkTo(it) == LinkState.CONNECTED }
            val inRange = others.count { it.endpointId != null }
            val hasKeys = others.any { it.relayKey != null }
            val belongs = group != null && localUserId in memberIds
            _state.update {
                it.copy(
                    title = group?.name ?: it.title.ifBlank { "Group" },
                    subtitle = when {
                        connected > 0 -> "${ids.size} members, $connected connected"
                        inRange > 0 -> "${ids.size} members, $inRange in range"
                        hasKeys && internet.isOnline -> "${ids.size} members, over the internet"
                        hasKeys && connection.connectedPeerIds.isNotEmpty() -> "${ids.size} members, through people nearby"
                        ids.size == 1 -> "Only you so far. Share the class code."
                        else -> "${ids.size} members, no one in range"
                    },
                    canUseInternet = hasKeys && internet.isEnabled,
                    canUseBridge = hasKeys,
                    link = when {
                        connected > 0 -> LinkState.CONNECTED
                        others.any { peer -> connection.linkTo(peer) == LinkState.CONNECTING } -> LinkState.CONNECTING
                        inRange > 0 -> LinkState.IN_RANGE
                        else -> LinkState.OUT_OF_RANGE
                    },
                    isReady = belongs,
                    blockedReason = if (belongs) null else "You're no longer in this group."
                )
            }
        }.collect {}
    }

    private suspend fun followMessages(localUserId: String) {
        combine(messageRepository.getGroupMessages(groupId), userRepository.getPeers()) { messages, peers ->
            val names = peers.associate { it.id to it.name }
            messages.map { it.toItem(localUserId, senderName = names[it.senderId] ?: "Former member") }
        }.collect { messages -> _state.update { it.copy(messages = messages) } }
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value.take(MAX_MESSAGE_LENGTH)) }
    }

    fun sendText() {
        val text = _state.value.input.trim()
        if (text.isEmpty() || !_state.value.isReady) return
        _state.update { it.copy(input = "") }
        viewModelScope.launch { messageRepository.sendToGroup(groupId, text, MessageType.TEXT) }
    }

    fun sendMedia(uri: Uri, type: MessageType) {
        viewModelScope.launch {
            val stored = mediaStorage.import(uri)
            if (stored == null) {
                _notices.send("Couldn't open that file. Try picking it again.")
            } else {
                messageRepository.sendToGroup(groupId, stored.toString(), type)
            }
        }
    }

    fun retry(messageId: String) {
        viewModelScope.launch { messageRepository.retry(messageId) }
    }

    fun reconnect() {
        val ids = memberIds
        viewModelScope.launch { ids.forEach { messageRepository.connect(it) } }
    }

    fun updateMembers(selectedIds: Set<String>) {
        // The picker only lists people this phone has met. Keep members it can't show.
        val unlisted = memberIds - _members.value.map { it.id }.toSet()
        viewModelScope.launch { messageRepository.updateGroupMembers(groupId, selectedIds + unlisted) }
    }

    fun onVisible() {
        notificationManager.onConversationOpened(groupId)
        viewModelScope.launch { messageRepository.markGroupRead(groupId) }
    }

    fun onHidden() = notificationManager.onConversationClosed(groupId)
}
