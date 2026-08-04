package com.aman4india.bitchat.ui.chatlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.domain.model.DiscoveryProfile
import com.aman4india.bitchat.domain.model.DiscoveryProfileCodec
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.GroupRepository
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.P2pConnectionState
import com.aman4india.bitchat.domain.repository.P2pEvent
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    private var groupsJob: Job? = null
    private var p2pEventsJob: Job? = null
    private var discoveryJob: Job? = null
    private var connectionStateJob: Job? = null
    private var localUser: User? = null
    private var nearbyPermissionsGranted: Boolean = false
    private var nearbyStarted: Boolean = false

    init {
        bootstrap()
    }

    fun createGroup(name: String, selectedMemberIds: Set<String>) {
        viewModelScope.launch {
            val state = _state.value
            if (state.localUserId.isBlank()) return@launch
            val peerIds = selectedMemberIds.toList()
            if (peerIds.isEmpty()) {
                _state.update { it.copy(error = "No peers available for a group yet") }
                return@launch
            }

            groupRepository.createGroup(
                name = name.ifBlank { "Group ${state.groups.size + 1}" },
                createdByUserId = state.localUserId,
                memberIds = peerIds
            )
            _state.update { it.copy(error = null) }
        }
    }

    fun connectToPeer(peerId: String) {
        if (peerId.isBlank()) return
        viewModelScope.launch {
            val endpointId = userRepository.getUserById(peerId)?.endpointId ?: peerId
            p2pConnectionManager.connect(endpointId)
        }
    }

    fun deleteDirectChat(peerId: String) {
        val localUserId = _state.value.localUserId
        if (localUserId.isBlank() || peerId.isBlank()) return
        viewModelScope.launch {
            messageRepository.deleteDirectConversation(localUserId, peerId)
        }
    }

    fun deleteGroupChat(groupId: String) {
        if (groupId.isBlank()) return
        viewModelScope.launch {
            messageRepository.deleteGroupMessages(groupId)
            groupRepository.deleteGroup(groupId)
        }
    }

    private fun bootstrap() {
        viewModelScope.launch {
            val local = userRepository.getLocalUser()
            val localUserId = local?.id.orEmpty()
            if (localUserId.isBlank()) {
                _state.update { it.copy(isLoading = false, error = "Create profile to load chats") }
                return@launch
            }
            localUser = local
            _state.update { it.copy(localUserId = localUserId) }
            messageRepository.startHybridSync(localUserId)
            observeNearbyConnectionState()
            maybeStartLocalDiscovery()
            observeP2pProfiles()
            observePeersAndGroups(localUserId)
        }
    }

    private fun observeNearbyConnectionState() {
        connectionStateJob?.cancel()
        connectionStateJob = viewModelScope.launch {
            p2pConnectionManager.connectionState.collect { connectionState ->
                if (connectionState is P2pConnectionState.Error) {
                    _state.update { it.copy(error = connectionState.reason) }
                }
            }
        }
    }

    fun onNearbyPermissionsChanged(granted: Boolean) {
        nearbyPermissionsGranted = granted
        _state.update { it.copy(nearbyPermissionsGranted = granted) }
        if (granted) {
            maybeStartLocalDiscovery()
        } else {
            nearbyStarted = false
            _state.update { it.copy(error = "Grant Nearby and Location permissions to discover peers") }
        }
    }

    private fun maybeStartLocalDiscovery() {
        val user = localUser ?: return
        if (!nearbyPermissionsGranted || nearbyStarted) return
        startLocalDiscovery(user)
        nearbyStarted = true
        _state.update { it.copy(error = null) }
    }

    private fun startLocalDiscovery(user: User) {
        val endpointName = if (user.shareProfileDuringDiscovery == true) {
            DiscoveryProfileCodec.encode(
                DiscoveryProfile(
                    name = user.name,
                    age = user.age,
                    about = user.about
                )
            )
        } else {
            DiscoveryProfileCodec.encode(DiscoveryProfile(name = "BitChat User", age = null, about = null))
        }

        p2pConnectionManager.startAdvertising(endpointName)
        p2pConnectionManager.startDiscovery()
    }

    private fun observeP2pProfiles() {
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch {
            p2pConnectionManager.discoveredPeers.collect { peers ->
                peers.forEach { peer ->
                    val profile = DiscoveryProfileCodec.decode(peer.endpointName)
                    userRepository.reconcilePeerIdentity(
                        endpointId = peer.endpointId,
                        stableId = null,
                        name = profile?.name ?: peer.endpointName,
                        age = profile?.age ?: 0,
                        about = profile?.about.orEmpty(),
                        profilePictureUri = null
                    )
                }
            }
        }

        p2pEventsJob?.cancel()
        p2pEventsJob = viewModelScope.launch {
            p2pConnectionManager.events.collect { event ->
                when (event) {
                    is P2pEvent.Connected -> shareLocalProfile(event.endpointId)
                    is P2pEvent.MessageReceived -> handlePossibleProfileShare(event)
                    is P2pEvent.Disconnected -> userRepository.handlePeerDisconnected(event.endpointId)
                    is P2pEvent.PeerLost -> userRepository.handlePeerDisconnected(event.endpointId)
                    else -> Unit
                }
            }
        }
    }

    private fun shareLocalProfile(endpointId: String) {
        val user = localUser ?: return
        if (!user.shareProfileDuringDiscovery) return

        val payload = P2pPayloadEnvelope(
            kind = P2pPayloadKind.PROFILE_SHARE,
            messageId = "profile-${user.id}",
            senderId = user.id,
            displayName = user.name,
            age = user.age,
            about = user.about,
            profilePictureUri = user.profilePictureUri
        )
        viewModelScope.launch {
            p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(payload))
                .onFailure {
                    _state.update { state ->
                        state.copy(error = it.message ?: "Unable to share profile with peer")
                    }
                }
        }
    }

    private suspend fun handlePossibleProfileShare(event: P2pEvent.MessageReceived) {
        val payload = P2pPayloadCodec.decode(event.message) ?: return
        if (payload.kind != P2pPayloadKind.PROFILE_SHARE) return

        userRepository.reconcilePeerIdentity(
            endpointId = event.endpointId,
            stableId = payload.senderId,
            name = payload.displayName ?: "BitChat User",
            age = payload.age ?: 0,
            about = payload.about.orEmpty(),
            profilePictureUri = payload.profilePictureUri
        )
    }

    override fun onCleared() {
        super.onCleared()
        p2pConnectionManager.stopAll()
    }

    private fun observePeersAndGroups(localUserId: String) {
        groupsJob?.cancel()
        groupsJob = viewModelScope.launch {
            combine(
                userRepository.getPeers(),
                groupRepository.observeGroupsForUser(localUserId),
                messageRepository.getAllDirectMessagesForUser(localUserId)
            ) { peers, groups, directMessages ->
                Triple(peers, groups, directMessages)
            }.collect { (peers, groups, directMessages) ->
                val lastMessageByPeer = directMessages
                    .groupBy { message ->
                        if (message.senderId == localUserId) message.receiverId else message.senderId
                    }
                    .mapValues { (_, messages) ->
                        messages.maxByOrNull { message -> message.timestamp }
                    }

                val peerItems = peers
                    .filter { peer -> peer.id.isNotBlank() }
                    .map { peer ->
                        val lastMessage = lastMessageByPeer[peer.id]
                        PeerListItem(
                            id = peer.id,
                            name = peer.name,
                            about = peer.about,
                            profilePictureUri = peer.profilePictureUri,
                            lastMessage = when (lastMessage?.messageType) {
                                MessageType.IMAGE -> "Photo"
                                MessageType.VIDEO -> "Video"
                                MessageType.AUDIO -> "Audio"
                                MessageType.FILE -> "File"
                                MessageType.TEXT, null -> lastMessage?.content.orEmpty()
                            },
                            lastMessageTime = lastMessage?.timestamp ?: 0L,
                            lastSeen = peer.lastSeen
                        )
                    }

                val dedupedPeers = peerItems
                    .distinctBy { peer -> peer.id }
                    .sortedByDescending { peer ->
                        maxOf(peer.lastMessageTime, peer.lastSeen)
                    }

                _state.update {
                    it.copy(
                        peers = dedupedPeers,
                        groups = groups.map { group ->
                            GroupListItem(
                                id = group.id,
                                name = group.name,
                                memberCount = group.memberCount
                            )
                        },
                        isLoading = false
                    )
                }
            }
        }
    }
}

