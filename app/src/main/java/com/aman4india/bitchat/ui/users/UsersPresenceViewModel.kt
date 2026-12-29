package com.aman4india.bitchat.ui.users

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.UserRepository
import com.aman4india.bitchat.ui.conversation.LinkState
import com.aman4india.bitchat.ui.conversation.linkTo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class UsersPresenceViewModel @Inject constructor(
    userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    p2pConnectionManager: P2pConnectionManager
) : ViewModel() {

    val state: StateFlow<UsersPresenceState> =
        combine(userRepository.getPeers(), p2pConnectionManager.connectionState) { peers, connection ->
            fun List<User>.toItems() =
                map { UserPresenceItem(it.id, it.name, it.about, connection.linkTo(it), it.lastSeen, it.relayKeyFromOwner) }
            val (blocked, others) = peers.partition { it.isBlocked }
            val (inRange, outOfRange) = others.toItems().partition { it.link != LinkState.OUT_OF_RANGE }
            UsersPresenceState(
                inRange = inRange.sortedWith(
                    compareByDescending<UserPresenceItem> { it.link == LinkState.CONNECTED }.thenBy { it.name.lowercase() }
                ),
                blocked = blocked.toItems().sortedBy { it.name.lowercase() },
                outOfRange = outOfRange.sortedByDescending { it.lastSeen },
                isLoading = false
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsersPresenceState())

    fun unblock(id: String) {
        viewModelScope.launch { messageRepository.setBlocked(id, false) }
    }
}
