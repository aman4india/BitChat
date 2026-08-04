package com.aman4india.bitchat.ui.groupchat

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.TransportType
import com.aman4india.bitchat.domain.repository.GroupRepository
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class GroupChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val groupRepository: GroupRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _state = MutableStateFlow(GroupChatState())
    val state: StateFlow<GroupChatState> = _state.asStateFlow()

    private var localUserId: String = ""
    private var memberIds: Set<String> = emptySet()

    private val groupId: String = savedStateHandle.get<String>("groupId").orEmpty()

    init {
        initializeGroupChat()
    }

    fun onInputChange(newValue: String) {
        _state.update { it.copy(currentInput = newValue) }
    }

    fun sendTextMessage() {
        val text = state.value.currentInput.trim()
        if (text.isBlank()) return
        sendMessage(content = text, messageType = MessageType.TEXT)
        _state.update { it.copy(currentInput = "") }
    }

    fun sendMediaMessage(uriString: String, messageType: MessageType) {
        if (uriString.isBlank()) return
        viewModelScope.launch {
            val encoded = encodeMediaAsDataUri(uriString, messageType) ?: return@launch
            sendMessage(content = encoded, messageType = messageType)
        }
    }

    fun updateMembers(selectedMemberIds: Set<String>) {
        if (localUserId.isBlank() || groupId.isBlank()) return
        viewModelScope.launch {
            groupRepository.updateGroupMembers(
                groupId = groupId,
                ownerUserId = localUserId,
                memberIds = selectedMemberIds.toList()
            )
            memberIds = groupRepository.getGroupMemberIds(groupId).toSet()
            _state.update { current ->
                current.copy(
                    members = current.members.map { member ->
                        member.copy(selected = member.id in memberIds)
                    }
                )
            }
        }
    }

    private fun initializeGroupChat() {
        viewModelScope.launch {
            if (groupId.isBlank()) {
                _state.update { it.copy(error = "Missing group id") }
                return@launch
            }

            localUserId = userRepository.getLocalUser()?.id.orEmpty()
            if (localUserId.isBlank()) {
                _state.update { it.copy(error = "Create your profile before group chat") }
                return@launch
            }

            memberIds = groupRepository.getGroupMemberIds(groupId).toSet()
            _state.update { it.copy(groupId = groupId, isReady = true, error = null) }

            viewModelScope.launch {
                userRepository.getPeers().collect { peers ->
                    _state.update { current ->
                        current.copy(
                            members = peers.map { peer ->
                                GroupMemberItem(
                                    id = peer.id,
                                    name = peer.name,
                                    selected = peer.id in memberIds
                                )
                            }
                        )
                    }
                }
            }

            messageRepository.getGroupMessages(groupId).collect { messages ->
                _state.update { current ->
                    current.copy(
                        messages = messages.map { message ->
                            GroupChatUiMessage(
                                id = message.id,
                                senderId = message.senderId,
                                content = message.content,
                                messageType = message.messageType,
                                deliveryStatus = message.deliveryStatus,
                                transportType = message.transportType,
                                timestamp = message.timestamp,
                                isMine = message.senderId == localUserId
                            )
                        }
                    )
                }
            }
        }
    }

    private fun sendMessage(content: String, messageType: MessageType) {
        if (localUserId.isBlank() || groupId.isBlank()) return

        viewModelScope.launch {
            val pendingMessage = ChatMessage(
                id = UUID.randomUUID().toString(),
                senderId = localUserId,
                receiverId = groupId,
                content = content,
                messageType = messageType,
                deliveryStatus = DeliveryStatus.PENDING,
                transportType = TransportType.P2P,
                isGroupMessage = true,
                groupId = groupId
            )
            messageRepository.sendGroupMessage(pendingMessage)
        }
    }


    private fun encodeMediaAsDataUri(uriString: String, messageType: MessageType): String? {
        if (uriString.startsWith("data:")) return uriString
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return uriString
        val mime = context.contentResolver.getType(uri) ?: defaultMimeType(messageType)

        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_INLINE_MEDIA_BYTES) {
                        _state.update { it.copy(error = "Media is too large to send over current channel") }
                        return null
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        }.getOrNull() ?: return uriString

        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:$mime;base64,$encoded"
    }

    private fun defaultMimeType(messageType: MessageType): String = when (messageType) {
        MessageType.IMAGE -> "image/*"
        MessageType.VIDEO -> "video/*"
        MessageType.AUDIO -> "audio/*"
        MessageType.FILE -> "application/octet-stream"
        MessageType.TEXT -> "text/plain"
    }

    private companion object {
        const val MAX_INLINE_MEDIA_BYTES = 4 * 1024 * 1024
    }
}

