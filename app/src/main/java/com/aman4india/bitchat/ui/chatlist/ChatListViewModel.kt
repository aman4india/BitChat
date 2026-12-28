package com.aman4india.bitchat.ui.chatlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.data.local.UnreadCount
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.bitchat.domain.model.DiscoveryProfile
import com.aman4india.bitchat.domain.model.DiscoveryProfileCodec
import com.aman4india.bitchat.domain.model.GroupPreview
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.model.messagePreview
import com.aman4india.bitchat.domain.repository.GroupRepository
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.P2pConnectionState
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChatListViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    private val messageRepository: MessageRepository,
    private val p2pConnectionManager: P2pConnectionManager
) : ViewModel() {

    private val _state = MutableStateFlow(ChatListState())
    val state: StateFlow<ChatListState> = _state.asStateFlow()

    private val permissionsGranted = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            val localUser = userRepository.observeLocalUser().filterNotNull()
            launch {
                localUser.collect { user ->
                    _state.update { it.copy(yourName = user.name, yourPhotoUri = user.profilePictureUri) }
                }
            }
            launch {
                localUser.map { it.id }.distinctUntilChanged().collect { id ->
                    messageRepository.startSync(id)
                }
            }
            launch {
                // Also re-advertises when the profile is edited, so others see the new name.
                combine(localUser.map(::endpointName).distinctUntilChanged(), permissionsGranted, ::Pair)
                    .collect { (name, granted) ->
                        if (granted) {
                            p2pConnectionManager.startAdvertising(name)
                            p2pConnectionManager.startDiscovery()
                        }
                    }
            }
            launch {
                p2pConnectionManager.connectionState.collect { connection ->
                    _state.update { it.copy(isScanning = connection.isDiscovering, radioError = connection.error) }
                }
            }
            observeConversations(localUserId = localUser.map { it.id }.distinctUntilChanged().first())
        }
    }

    private suspend fun observeConversations(localUserId: String) {
        combine(
            userRepository.getPeers(),
            groupRepository.observeGroupsForUser(localUserId),
            messageRepository.getLatestMessages(localUserId),
            messageRepository.getUnreadCounts(localUserId),
            p2pConnectionManager.connectionState
        ) { peers, groups, latest, unread, connection ->
            peers.map { it.toPerson(connection) } to
                buildConversations(localUserId, peers, groups, latest, unread, connection)
        }.collect { (people, conversations) ->
            _state.update { it.copy(people = people, conversations = conversations, isLoading = false) }
        }
    }

    fun onPermissionsChanged(granted: Boolean) {
        permissionsGranted.value = granted
        _state.update { it.copy(permissionsGranted = granted) }
    }

    fun scanAgain() {
        viewModelScope.launch {
            val user = userRepository.getLocalUser() ?: return@launch
            p2pConnectionManager.startAdvertising(endpointName(user))
            p2pConnectionManager.startDiscovery()
        }
    }

    fun createGroup(name: String, memberIds: Set<String>, onCreated: (String) -> Unit) {
        if (memberIds.isEmpty()) return
        val fallbackName = _state.value.people
            .filter { it.id in memberIds }
            .joinToString(", ") { it.name.substringBefore(' ') }
        viewModelScope.launch {
            messageRepository.createGroup(name.trim().ifBlank { fallbackName }, memberIds)?.let(onCreated)
        }
    }

    fun delete(conversations: List<ConversationItem>) {
        viewModelScope.launch {
            conversations.forEach {
                if (it.isGroup) messageRepository.leaveGroup(it.id) else messageRepository.deleteDirectConversation(it.id)
            }
        }
    }

    override fun onCleared() {
        p2pConnectionManager.stopAll()
    }

    private fun endpointName(user: User): String = DiscoveryProfileCodec.encode(
        if (user.shareProfileDuringDiscovery) {
            DiscoveryProfile(name = user.name, age = user.age, about = user.about, userId = user.id)
        } else {
            DiscoveryProfile(name = DEFAULT_DISPLAY_NAME, age = null, about = null)
        }
    )
}

private fun User.toPerson(connection: P2pConnectionState) = PersonItem(
    id = id,
    name = name,
    about = about,
    isInRange = endpointId != null,
    isConnected = endpointId != null && endpointId in connection.connectedPeerIds
)

/** Conversations with messages come first, newest on top; then people in range. */
internal fun buildConversations(
    localUserId: String,
    peers: List<User>,
    groups: List<GroupPreview>,
    latest: List<ChatMessage>,
    unread: List<UnreadCount>,
    connection: P2pConnectionState
): List<ConversationItem> {
    val latestById = latest.associateBy {
        it.groupId ?: if (it.senderId == localUserId) it.receiverId else it.senderId
    }
    val unreadById = unread.associate { it.conversationId to it.count }
    val names = peers.associate { it.id to it.name }

    // People who are away and never wrote are on the People screen.
    val direct = peers.filter { it.endpointId != null || it.id in latestById }.map { peer ->
        val message = latestById[peer.id]
        val person = peer.toPerson(connection)
        ConversationItem(
            id = peer.id,
            name = peer.name,
            isGroup = false,
            preview = message?.let { messagePreview(it.messageType, it.content) }
                ?: peer.about.ifBlank { if (person.isInRange) "In range" else "" },
            time = message?.timestamp ?: 0L,
            unreadCount = unreadById[peer.id] ?: 0,
            isInRange = person.isInRange,
            isConnected = person.isConnected,
            sentStatus = message?.takeIf { it.senderId == localUserId }?.deliveryStatus
        )
    }
    val grouped = groups.map { group ->
        val message = latestById[group.id]
        val isMine = message?.senderId == localUserId
        ConversationItem(
            id = group.id,
            name = group.name,
            isGroup = true,
            preview = message?.let {
                val text = messagePreview(it.messageType, it.content)
                if (isMine) text else names[it.senderId]?.let { name -> "${name.substringBefore(' ')}: $text" } ?: text
            } ?: "${group.memberCount} members",
            time = message?.timestamp ?: 0L,
            unreadCount = unreadById[group.id] ?: 0,
            sentStatus = message?.takeIf { isMine }?.deliveryStatus
        )
    }
    return (direct + grouped).sortedWith(
        compareByDescending<ConversationItem> { it.time }
            .thenByDescending { it.isConnected }
            .thenByDescending { it.isInRange }
            .thenBy { it.name.lowercase() }
    )
}
