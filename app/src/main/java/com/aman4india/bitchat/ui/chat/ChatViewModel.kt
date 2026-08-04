package com.aman4india.bitchat.ui.chat

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.TransportType
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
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
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
    private val messageRepository: MessageRepository,
    private val p2pConnectionManager: P2pConnectionManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()

    private var localUserId: String = ""
    private var peerEndpointId: String = ""
    private var localDisplayName: String = "BitChat User"
    private var localAbout: String = ""
    private var localProfilePictureUri: String? = null

    private val peerId: String = savedStateHandle.get<String>("peerId").orEmpty()

    init {
        initializeChat()
    }

    fun onInputChange(newValue: String) {
        _state.update { it.copy(currentInput = newValue) }
    }

    fun sendTextMessage() {
        val text = state.value.currentInput.trim()
        if (text.isEmpty()) return
        sendMessage(content = text, messageType = MessageType.TEXT)
        _state.update { it.copy(currentInput = "") }
    }

    fun sendMediaMessage(uriString: String, messageType: MessageType) {
        if (uriString.isBlank()) return
        viewModelScope.launch {
            val encoded = encodeMediaAsDataUri(uriString, messageType)
            if (encoded == null) return@launch
            if (encoded.inlineContent != null) {
                sendMessage(content = encoded.inlineContent, messageType = messageType)
            } else {
                sendLargeMediaMessage(uriString, messageType, encoded)
            }
        }
    }

    private fun initializeChat() {
        viewModelScope.launch {
            if (peerId.isBlank()) {
                _state.update { it.copy(error = "Missing peer id") }
                return@launch
            }

            val localUser = userRepository.getLocalUser()
            val peer = userRepository.getUserById(peerId)

            localUserId = localUser?.id.orEmpty()
            localDisplayName = localUser?.name ?: "BitChat User"
            localAbout = localUser?.about.orEmpty()
            localProfilePictureUri = localUser?.profilePictureUri
            if (localUserId.isBlank()) {
                _state.update { it.copy(error = "Create your profile before chatting") }
                return@launch
            }

            _state.update {
                it.copy(
                    peerId = peerId,
                    peerDisplayName = peer?.name ?: peerId,
                    isReady = true,
                    error = null
                )
            }

            peerEndpointId = peer?.endpointId ?: peerId

            // Ensure we attempt a Nearby connection to this peer endpoint for direct P2P delivery.
            p2pConnectionManager.connect(peerEndpointId)

            messageRepository.getDirectMessages(localUserId, peerId).collect { messages ->
                _state.update { current ->
                    current.copy(
                        messages = messages.map { message ->
                            ChatUiMessage(
                                id = message.id,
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
        if (localUserId.isBlank() || peerId.isBlank() || peerEndpointId.isBlank()) return

        viewModelScope.launch {
            val pendingMessage = ChatMessage(
                id = UUID.randomUUID().toString(),
                senderId = localUserId,
                receiverId = peerId,
                content = content,
                messageType = messageType,
                deliveryStatus = DeliveryStatus.PENDING,
                transportType = TransportType.P2P
            )
            messageRepository.sendDirectMessage(
                message = pendingMessage.copy(content = content),
                peerEndpointId = peerEndpointId
            )
        }
    }


    private suspend fun sendLargeMediaMessage(
        uriString: String,
        messageType: MessageType,
        mediaEncoding: MediaEncodingResult
    ) {
        if (localUserId.isBlank() || peerId.isBlank() || peerEndpointId.isBlank()) return

        val messageId = UUID.randomUUID().toString()
        val fileToken = UUID.randomUUID().toString()
        val localMessage = ChatMessage(
            id = messageId,
            senderId = localUserId,
            receiverId = peerId,
            content = uriString,
            messageType = messageType,
            deliveryStatus = DeliveryStatus.PENDING,
            transportType = TransportType.P2P
        )
        messageRepository.insertMessage(localMessage)

        val metadata = P2pPayloadEnvelope(
            kind = P2pPayloadKind.DIRECT_MEDIA_FILE_META,
            messageId = messageId,
            senderId = localUserId,
            receiverId = peerId,
            displayName = localDisplayName,
            about = localAbout,
            profilePictureUri = localProfilePictureUri,
            fileToken = fileToken,
            fileName = mediaEncoding.fileName,
            mimeType = mediaEncoding.mimeType,
            messageType = messageType
        )
        val metadataResult = p2pConnectionManager.sendMessage(peerEndpointId, P2pPayloadCodec.encode(metadata))
        if (metadataResult.isFailure) {
            messageRepository.updateDeliveryStatus(messageId, DeliveryStatus.FAILED)
            return
        }

        val fileResult = p2pConnectionManager.sendFile(peerEndpointId, uriString, fileToken)
        if (fileResult.isSuccess) {
            messageRepository.updateDeliveryStatus(messageId, DeliveryStatus.SENT)
        } else {
            messageRepository.updateDeliveryStatus(messageId, DeliveryStatus.FAILED)
        }
    }

    private fun encodeMediaAsDataUri(uriString: String, messageType: MessageType): MediaEncodingResult? {
        if (uriString.startsWith("data:")) return MediaEncodingResult(inlineContent = uriString, fileName = null, mimeType = null)
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val mime = context.contentResolver.getType(uri) ?: defaultMimeType(messageType)
        val fileName = uri.lastPathSegment

        val size = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L

        if (size > MAX_INLINE_MEDIA_BYTES) {
            return MediaEncodingResult(
                inlineContent = null,
                fileName = fileName,
                mimeType = mime
            )
        }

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
                        return MediaEncodingResult(
                            inlineContent = null,
                            fileName = fileName,
                            mimeType = mime
                        )
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        }.getOrNull() ?: return null

        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return MediaEncodingResult(
            inlineContent = "data:$mime;base64,$encoded",
            fileName = fileName,
            mimeType = mime
        )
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

    private data class MediaEncodingResult(
        val inlineContent: String?,
        val fileName: String?,
        val mimeType: String?
    )
}

