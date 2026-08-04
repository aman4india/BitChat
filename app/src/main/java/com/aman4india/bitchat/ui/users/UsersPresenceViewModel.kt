package com.aman4india.bitchat.ui.users

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.P2pConnectionState
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class UsersPresenceViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val p2pConnectionManager: P2pConnectionManager
) : ViewModel() {

    private val _state = MutableStateFlow(UsersPresenceState())
    val state: StateFlow<UsersPresenceState> = _state.asStateFlow()

    init {
        observeUsers()
    }

    private fun observeUsers() {
        viewModelScope.launch {
            combine(userRepository.getPeers(), p2pConnectionManager.connectionState) { peers, connectionState ->
                val onlineIds = when (connectionState) {
                    is P2pConnectionState.Active -> connectionState.connectedPeerIds
                    else -> emptySet()
                }

                peers
                    .filter { peer -> peer.id.isNotBlank() }
                    .distinctBy { peer -> peer.id }
                    .map { peer ->
                        UserPresenceItem(
                            id = peer.id,
                            name = peer.name,
                            about = peer.about,
                            isOnline = (peer.endpointId != null && peer.endpointId in onlineIds) || peer.id in onlineIds
                        )
                    }
            }.collect { users ->
                _state.update {
                    it.copy(
                        onlineUsers = users
                            .filter { user -> user.isOnline }
                            .sortedBy { user -> user.name.lowercase() },
                        offlineUsers = users
                            .filterNot { user -> user.isOnline }
                            .sortedBy { user -> user.name.lowercase() },
                        isLoading = false
                    )
                }
            }
        }
    }
}

