package com.aman4india.bitchat.ui.friend

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.data.nostr.IdentityStore
import com.aman4india.bitchat.domain.model.AddFriendResult
import com.aman4india.bitchat.domain.model.FriendLink
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NewFriend(val id: String, val name: String)

data class AddFriendState(
    val name: String = "",
    /** Empty until the profile is read. */
    val myLink: String = "",
    /** Someone whose code was scanned or link opened, waiting for a yes. */
    val found: FriendLink? = null,
    /** Someone who used your code while you were showing it. */
    val addedYou: NewFriend? = null
)

@HiltViewModel
class AddFriendViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val identity: IdentityStore
) : ViewModel() {
    private val _state = MutableStateFlow(AddFriendState())
    val state: StateFlow<AddFriendState> = _state.asStateFlow()

    private val _notices = Channel<String>(Channel.BUFFERED)
    val notices: Flow<String> = _notices.receiveAsFlow()

    private val _openChat = Channel<String>(Channel.BUFFERED)
    val openChat: Flow<String> = _openChat.receiveAsFlow()

    init {
        viewModelScope.launch {
            combine(userRepository.observeLocalUser().filterNotNull(), identity.invite) { me, invite ->
                me.name to FriendLink(me.id, me.name, identity.keys.publicHex, invite).toString()
            }.collect { (name, link) -> _state.update { it.copy(name = name, myLink = link) } }
        }
        viewModelScope.launch {
            messageRepository.newFriends.collect { friend ->
                _state.update { it.copy(addedYou = NewFriend(friend.id, friend.name)) }
            }
        }
        savedStateHandle.get<String>("link")?.takeIf { it.isNotBlank() }?.let(::onScanned)
    }

    fun onScanned(text: String) = lookUp(text, "That isn't a BitChat friend code.")

    fun onPasted(text: String) =
        lookUp(text, "No friend link copied. Copy the message your friend sent you, then try again.")

    private fun lookUp(text: String, notFound: String) {
        val link = FriendLink.find(text)
        if (link == null) _notices.trySend(notFound) else _state.update { it.copy(found = link) }
    }

    fun add() {
        val link = _state.value.found ?: return
        dismiss()
        viewModelScope.launch {
            when (messageRepository.addFriend(link)) {
                AddFriendResult.ADDED, AddFriendResult.ALREADY_FRIENDS -> _openChat.send(link.id)
                AddFriendResult.YOURSELF -> _notices.send("That's your own code. Send it to a friend instead.")
                AddFriendResult.DIFFERENT_KEY -> _notices.send(
                    "Not added. This code has a different key from the one you have for ${link.name}, " +
                        "so it may come from someone else."
                )
                AddFriendResult.INVALID -> _notices.send("That code is damaged. Ask your friend for a new one.")
            }
        }
    }

    fun dismiss() = _state.update { it.copy(found = null, addedYou = null) }

    fun makeNewCode() {
        identity.renewInvite()
        _notices.trySend("New code made. The old one no longer works.")
    }
}
