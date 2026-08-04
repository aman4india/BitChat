package com.aman4india.bitchat.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.aman4india.bitchat.data.local.MessageDao
import com.aman4india.bitchat.core.logging.P2pTraceLogger
import com.aman4india.bitchat.notifications.BitChatNotificationManager
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.TransportType
import com.aman4india.bitchat.domain.repository.GroupRepository
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.P2pConnectionState
import com.aman4india.bitchat.domain.repository.P2pEvent
import com.aman4india.bitchat.domain.repository.UserRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val messageDao: MessageDao,
    private val p2pConnectionManager: P2pConnectionManager,
    private val groupRepository: GroupRepository,
    private val userRepository: UserRepository,
    private val notificationManager: BitChatNotificationManager,
    @ApplicationContext private val context: Context
) : MessageRepository {

    private val firebaseAvailable: Boolean by lazy {
        FirebaseApp.getApps(context).isNotEmpty() || runCatching {
            FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)
    }
    private val firestore: FirebaseFirestore? by lazy {
        if (!firebaseAvailable) {
            null
        } else {
            runCatching { FirebaseFirestore.getInstance() }.getOrNull()
        }
    }
    private val connectivityManager: ConnectivityManager by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var directListener: ListenerRegistration? = null
    private var groupListener: ListenerRegistration? = null
    private var receiptListener: ListenerRegistration? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var p2pEventsJob: Job? = null
    private var syncStartedForUser: String? = null
    private val pendingIncomingMediaMeta = mutableMapOf<String, P2pPayloadEnvelope>()

    override fun getDirectMessages(userId: String, peerId: String): Flow<List<ChatMessage>> {
        return messageDao.getChatMessages(userId, peerId)
    }

    override fun getGroupMessages(groupId: String): Flow<List<ChatMessage>> {
        return messageDao.getGroupMessages(groupId)
    }

    override fun getAllDirectMessagesForUser(userId: String): Flow<List<ChatMessage>> {
        return messageDao.getAllDirectMessagesForUser(userId)
    }

    override fun startHybridSync(localUserId: String) {
        if (localUserId.isBlank()) return
        if (syncStartedForUser == localUserId && networkCallback != null) return

        syncStartedForUser = localUserId
        ensureFirestoreListeners(localUserId)
        startP2pEventCollector(localUserId)
        registerNetworkCallback(localUserId)
        repositoryScope.launch {
            retryUnsentMessages(localUserId)
        }
    }

    override suspend fun sendDirectMessage(message: ChatMessage, peerEndpointId: String) {
        val resolvedEndpointId = resolveEndpointId(peerEndpointId, message.receiverId)
        val useP2p = hasConnectedPeer(resolvedEndpointId)
        val selectedMessage = message.copy(
            transportType = TransportType.P2P,
            deliveryStatus = DeliveryStatus.PENDING
        )
        insertMessage(selectedMessage)

        if (selectedMessage.transportType == TransportType.P2P) {
            if (!useP2p) {
                // Try to establish a connection before first payload attempt.
                p2pConnectionManager.connect(resolvedEndpointId)
            }
            if (!ensurePeerConnected(resolvedEndpointId)) {
                P2pTraceLogger.warn(
                    "repo_direct_send_failed",
                    "messageId=${selectedMessage.id} endpointId=$resolvedEndpointId error=peer_not_connected"
                )
                updateDeliveryStatus(selectedMessage.id, DeliveryStatus.FAILED)
                return
            }
            val payload = P2pPayloadEnvelope(
                kind = P2pPayloadKind.DIRECT_MESSAGE,
                messageId = selectedMessage.id,
                senderId = selectedMessage.senderId,
                receiverId = selectedMessage.receiverId,
                content = selectedMessage.content,
                messageType = selectedMessage.messageType,
                timestamp = selectedMessage.timestamp
            )
            P2pTraceLogger.debug(
                "repo_direct_send_attempt",
                "messageId=${selectedMessage.id} endpointId=$resolvedEndpointId transport=${selectedMessage.transportType}"
            )
            p2pConnectionManager.sendMessage(resolvedEndpointId, P2pPayloadCodec.encode(payload)).onSuccess {
                P2pTraceLogger.info(
                    "repo_direct_send_success",
                    "messageId=${selectedMessage.id} endpointId=$resolvedEndpointId"
                )
                updateDeliveryStatus(selectedMessage.id, DeliveryStatus.SENT)
            }.onFailure {
                P2pTraceLogger.warn(
                    "repo_direct_send_failed",
                    "messageId=${selectedMessage.id} endpointId=$resolvedEndpointId error=${it.message}",
                    it
                )
                updateDeliveryStatus(selectedMessage.id, DeliveryStatus.FAILED)
            }
            return
        }
    }

    override suspend fun sendGroupMessage(message: ChatMessage) {
        val selectedMessage = message.copy(
            transportType = TransportType.P2P,
            deliveryStatus = DeliveryStatus.PENDING
        )
        insertMessage(selectedMessage)

        if (selectedMessage.transportType == TransportType.P2P) {
            if (!hasAnyConnectedPeers()) {
                P2pTraceLogger.warn(
                    "repo_group_send_failed",
                    "messageId=${selectedMessage.id} groupId=${selectedMessage.groupId} error=no_connected_peers"
                )
                updateDeliveryStatus(selectedMessage.id, DeliveryStatus.FAILED)
                return
            }
            val payload = P2pPayloadEnvelope(
                kind = P2pPayloadKind.GROUP_MESSAGE,
                messageId = selectedMessage.id,
                senderId = selectedMessage.senderId,
                groupId = selectedMessage.groupId,
                content = selectedMessage.content,
                messageType = selectedMessage.messageType,
                timestamp = selectedMessage.timestamp
            )
            P2pTraceLogger.debug(
                "repo_group_send_attempt",
                "messageId=${selectedMessage.id} groupId=${selectedMessage.groupId} transport=${selectedMessage.transportType}"
            )
            p2pConnectionManager.broadcastMessage(P2pPayloadCodec.encode(payload)).onSuccess {
                P2pTraceLogger.info(
                    "repo_group_send_success",
                    "messageId=${selectedMessage.id} groupId=${selectedMessage.groupId}"
                )
                updateDeliveryStatus(selectedMessage.id, DeliveryStatus.SENT)
            }.onFailure {
                P2pTraceLogger.warn(
                    "repo_group_send_failed",
                    "messageId=${selectedMessage.id} groupId=${selectedMessage.groupId} error=${it.message}",
                    it
                )
                updateDeliveryStatus(selectedMessage.id, DeliveryStatus.FAILED)
            }
            return
        }
    }

    override suspend fun deleteDirectConversation(localUserId: String, peerId: String) {
        messageDao.deleteDirectConversation(localUserId, peerId)
    }

    override suspend fun deleteGroupMessages(groupId: String) {
        messageDao.deleteGroupMessages(groupId)
    }

    override suspend fun insertMessage(message: ChatMessage) {
        messageDao.insertMessage(message)
    }

    override suspend fun updateDeliveryStatus(messageId: String, status: DeliveryStatus) {
        messageDao.updateMessageStatus(messageId, status)
    }

    private fun startFirestoreListeners(localUserId: String) {
        val firestore = firestore ?: return
        directListener?.remove()
        groupListener?.remove()
        receiptListener?.remove()

        directListener = firestore.collection(DIRECT_MESSAGES_COLLECTION)
            .whereEqualTo("receiverId", localUserId)
            .addSnapshotListener { snapshot, _ ->
                val docs = snapshot?.documents ?: return@addSnapshotListener
                repositoryScope.launch {
                    docs.mapNotNull(::chatMessageFromDirectDoc).forEach { message ->
                        insertMessage(message)
                        if (message.senderId != localUserId) {
                            Log.d(TAG, "Firebase direct message received id=${message.id} sender=${message.senderId}")
                            notificationManager.notifyIncomingFirebaseMessage(message)
                            sendFirestoreReceipt(
                                messageId = message.id,
                                senderId = message.senderId,
                                receiverId = localUserId,
                                groupId = null,
                                status = DeliveryStatus.DELIVERED,
                                isGroupMessage = false
                            )
                            sendFirestoreReceipt(
                                messageId = message.id,
                                senderId = message.senderId,
                                receiverId = localUserId,
                                groupId = null,
                                status = DeliveryStatus.READ,
                                isGroupMessage = false
                            )
                        }
                    }
                }
            }

        groupListener = firestore.collection(GROUP_MESSAGES_COLLECTION)
            .whereArrayContains("participantIds", localUserId)
            .addSnapshotListener { snapshot, _ ->
                val docs = snapshot?.documents ?: return@addSnapshotListener
                repositoryScope.launch {
                    docs.mapNotNull(::chatMessageFromGroupDoc)
                        .filter { it.senderId != localUserId }
                        .forEach { message ->
                            insertMessage(message)
                            Log.d(TAG, "Firebase group message received id=${message.id} sender=${message.senderId} group=${message.groupId}")
                            notificationManager.notifyIncomingFirebaseMessage(message)
                            sendFirestoreReceipt(
                                messageId = message.id,
                                senderId = message.senderId,
                                receiverId = localUserId,
                                groupId = message.groupId,
                                status = DeliveryStatus.DELIVERED,
                                isGroupMessage = true
                            )
                            sendFirestoreReceipt(
                                messageId = message.id,
                                senderId = message.senderId,
                                receiverId = localUserId,
                                groupId = message.groupId,
                                status = DeliveryStatus.READ,
                                isGroupMessage = true
                            )
                        }
                }
            }

        receiptListener = firestore.collection(MESSAGE_RECEIPTS_COLLECTION)
            .whereEqualTo("senderId", localUserId)
            .addSnapshotListener { snapshot, _ ->
                val docs = snapshot?.documents ?: return@addSnapshotListener
                repositoryScope.launch {
                    docs.groupByNotNull(
                        keySelector = { it.getString("messageId") },
                        valueTransform = { receiptStatusFromDoc(it) }
                    ).forEach { (messageId, statuses) ->
                        val bestStatus = statuses.maxByOrNull(::statusRank) ?: return@forEach
                        updateDeliveryStatus(messageId, bestStatus)
                    }
                }
            }
    }

    private fun registerNetworkCallback(localUserId: String) {
        if (networkCallback != null) return

        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                repositoryScope.launch {
                    ensureFirestoreListeners(localUserId)
                    retryUnsentMessages(localUserId)
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    repositoryScope.launch {
                        ensureFirestoreListeners(localUserId)
                        retryUnsentMessages(localUserId)
                    }
                }
            }
        }

        connectivityManager.registerDefaultNetworkCallback(networkCallback!!)
    }

    private suspend fun retryUnsentMessages(localUserId: String) {
        if (!canUseFirebaseTransport()) return

        val pending = messageDao.getOutgoingMessagesByStatus(localUserId, DeliveryStatus.PENDING)
        val failed = messageDao.getOutgoingMessagesByStatus(localUserId, DeliveryStatus.FAILED)

        (pending + failed)
            .filter { it.transportType == TransportType.INTERNET }
            .distinctBy { it.id }
            .forEach { message ->
            runCatching {
                val internetCopy = message.copy(transportType = TransportType.INTERNET)
                insertMessage(internetCopy)
                if (message.isGroupMessage) {
                    sendGroupViaFirebase(internetCopy)
                } else {
                    sendDirectViaFirebase(internetCopy)
                }
                updateDeliveryStatus(message.id, DeliveryStatus.SENT)
            }.onFailure {
                updateDeliveryStatus(message.id, DeliveryStatus.FAILED)
            }
            }
    }

    private suspend fun ensurePeerConnected(endpointId: String): Boolean {
        if (endpointId.isBlank()) return false
        if (hasConnectedPeer(endpointId)) return true
        p2pConnectionManager.connect(endpointId)
        return withTimeoutOrNull(CONNECTION_WAIT_TIMEOUT_MS) {
            p2pConnectionManager.connectionState
                .map { state -> (state as? P2pConnectionState.Active)?.connectedPeerIds?.contains(endpointId) == true }
                .first { connected -> connected }
        } ?: false
    }

    private suspend fun resolveEndpointId(preferredEndpointId: String, receiverUserId: String): String {
        val userEndpoint = userRepository.getUserById(receiverUserId)?.endpointId.orEmpty()
        return when {
            userEndpoint.isNotBlank() -> userEndpoint
            preferredEndpointId.isNotBlank() -> preferredEndpointId
            else -> receiverUserId
        }
    }

    private fun ensureFirestoreListeners(localUserId: String) {
        if (!canUseFirebaseTransport()) return
        if (directListener == null || groupListener == null || receiptListener == null) {
            startFirestoreListeners(localUserId)
        }
    }

    private fun startP2pEventCollector(localUserId: String) {
        p2pEventsJob?.cancel()
        p2pEventsJob = repositoryScope.launch {
            p2pConnectionManager.events.collect { event ->
                when (event) {
                    is P2pEvent.MessageReceived -> handleP2pMessageReceived(localUserId, event)
                    is P2pEvent.FileReceived -> handleP2pFileReceived(localUserId, event)
                    else -> Unit
                }
            }
        }
    }

    private suspend fun handleP2pMessageReceived(localUserId: String, event: P2pEvent.MessageReceived) {
        val payload = P2pPayloadCodec.decode(event.message) ?: return
        when (payload.kind) {
            P2pPayloadKind.DIRECT_MESSAGE -> handleIncomingDirectP2p(localUserId, event.endpointId, payload)
            P2pPayloadKind.DIRECT_MEDIA_FILE_META -> {
                val token = payload.fileToken.orEmpty()
                if (payload.receiverId == localUserId && token.isNotBlank()) {
                    pendingIncomingMediaMeta[token] = payload
                    P2pTraceLogger.debug(
                        "repo_media_meta_cached",
                        "endpointId=${event.endpointId} token=$token messageId=${payload.messageId} cacheSize=${pendingIncomingMediaMeta.size}"
                    )
                } else {
                    P2pTraceLogger.debug(
                        "repo_media_meta_ignored",
                        "endpointId=${event.endpointId} token=$token messageId=${payload.messageId} receiverId=${payload.receiverId} localUserId=$localUserId"
                    )
                }
            }
            P2pPayloadKind.GROUP_MESSAGE -> handleIncomingGroupP2p(localUserId, payload)
            P2pPayloadKind.DELIVERY_ACK -> updateDeliveryStatus(payload.messageId, DeliveryStatus.DELIVERED)
            P2pPayloadKind.READ_ACK -> updateDeliveryStatus(payload.messageId, DeliveryStatus.READ)
            P2pPayloadKind.PROFILE_SHARE -> Unit
        }
    }

    private suspend fun handleP2pFileReceived(localUserId: String, event: P2pEvent.FileReceived) {
        val meta = pendingIncomingMediaMeta.remove(event.token)
        if (meta == null) {
            P2pTraceLogger.warn(
                "repo_file_received_without_meta",
                "endpointId=${event.endpointId} token=${event.token}"
            )
            return
        }
        P2pTraceLogger.info(
            "repo_file_received_with_meta",
            "endpointId=${event.endpointId} token=${event.token} messageId=${meta.messageId}"
        )
        val sender = userRepository.reconcilePeerIdentity(
            endpointId = event.endpointId,
            stableId = meta.senderId,
            name = meta.displayName ?: "BitChat User",
            age = meta.age ?: 0,
            about = meta.about.orEmpty(),
            profilePictureUri = meta.profilePictureUri
        )

        val incoming = ChatMessage(
            id = meta.messageId,
            senderId = sender.id,
            receiverId = localUserId,
            content = event.fileUri,
            timestamp = meta.timestamp,
            messageType = meta.messageType,
            deliveryStatus = DeliveryStatus.DELIVERED,
            transportType = TransportType.P2P
        )
        insertMessage(incoming)
        sendP2pAcks(event.endpointId, localUserId, meta.senderId, meta.messageId)
    }

    private suspend fun handleIncomingDirectP2p(
        localUserId: String,
        endpointId: String,
        payload: P2pPayloadEnvelope
    ) {
        if (payload.receiverId != localUserId) return

        val sender = userRepository.reconcilePeerIdentity(
            endpointId = endpointId,
            stableId = payload.senderId,
            name = payload.displayName ?: "BitChat User",
            age = payload.age ?: 0,
            about = payload.about.orEmpty(),
            profilePictureUri = payload.profilePictureUri
        )

        val incoming = ChatMessage(
            id = payload.messageId,
            senderId = sender.id,
            receiverId = localUserId,
            content = payload.content.orEmpty(),
            timestamp = payload.timestamp,
            messageType = payload.messageType,
            deliveryStatus = DeliveryStatus.DELIVERED,
            transportType = TransportType.P2P
        )
        insertMessage(incoming)
        sendP2pAcks(endpointId, localUserId, payload.senderId, payload.messageId)
    }

    private suspend fun handleIncomingGroupP2p(localUserId: String, payload: P2pPayloadEnvelope) {
        val groupId = payload.groupId ?: return
        if (payload.senderId == localUserId) return
        val members = groupRepository.getGroupMemberIds(groupId)
        if (members.isNotEmpty() && localUserId !in members) return

        val incoming = ChatMessage(
            id = payload.messageId,
            senderId = payload.senderId,
            receiverId = groupId,
            content = payload.content.orEmpty(),
            timestamp = payload.timestamp,
            messageType = payload.messageType,
            deliveryStatus = DeliveryStatus.DELIVERED,
            transportType = TransportType.P2P,
            isGroupMessage = true,
            groupId = groupId
        )
        insertMessage(incoming)
    }

    private suspend fun sendP2pAcks(endpointId: String, localUserId: String, peerUserId: String, messageId: String) {
        val deliveredAck = P2pPayloadEnvelope(
            kind = P2pPayloadKind.DELIVERY_ACK,
            messageId = messageId,
            senderId = localUserId,
            receiverId = peerUserId
        )
        p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(deliveredAck)).onFailure {
            P2pTraceLogger.warn(
                "repo_delivery_ack_failed",
                "messageId=$messageId endpointId=$endpointId peerUserId=$peerUserId error=${it.message}",
                it
            )
        }

        val readAck = P2pPayloadEnvelope(
            kind = P2pPayloadKind.READ_ACK,
            messageId = messageId,
            senderId = localUserId,
            receiverId = peerUserId
        )
        p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(readAck)).onFailure {
            P2pTraceLogger.warn(
                "repo_read_ack_failed",
                "messageId=$messageId endpointId=$endpointId peerUserId=$peerUserId error=${it.message}",
                it
            )
        }
    }

    private suspend fun sendDirectViaFirebase(message: ChatMessage) {
        val firestore = firestore ?: return
        firestore.collection(DIRECT_MESSAGES_COLLECTION)
            .document(message.id)
            .set(
                mapOf(
                    "id" to message.id,
                    "senderId" to message.senderId,
                    "receiverId" to message.receiverId,
                    "content" to message.content,
                    "timestamp" to message.timestamp,
                    "messageType" to message.messageType.name,
                    "deliveryStatus" to DeliveryStatus.SENT.name,
                    "transportType" to TransportType.INTERNET.name
                )
            )
            .await()
    }

    private suspend fun sendGroupViaFirebase(message: ChatMessage) {
        val firestore = firestore ?: return
        val participants = message.groupId?.let { groupRepository.getGroupMemberIds(it) }.orEmpty()
        firestore.collection(GROUP_MESSAGES_COLLECTION)
            .document(message.id)
            .set(
                mapOf(
                    "id" to message.id,
                    "senderId" to message.senderId,
                    "receiverId" to message.receiverId,
                    "groupId" to message.groupId,
                    "content" to message.content,
                    "timestamp" to message.timestamp,
                    "messageType" to message.messageType.name,
                    "deliveryStatus" to DeliveryStatus.SENT.name,
                    "transportType" to TransportType.INTERNET.name,
                    "participantIds" to participants
                )
            )
            .await()
    }

    private suspend fun sendFirestoreReceipt(
        messageId: String,
        senderId: String,
        receiverId: String,
        groupId: String?,
        status: DeliveryStatus,
        isGroupMessage: Boolean
    ) {
        val firestore = firestore ?: return
        val receiptDocId = buildString {
            append(messageId)
            append('_')
            append(receiverId)
            append('_')
            append(status.name)
        }

        firestore.collection(MESSAGE_RECEIPTS_COLLECTION)
            .document(receiptDocId)
            .set(
                mapOf(
                    "messageId" to messageId,
                    "senderId" to senderId,
                    "receiverId" to receiverId,
                    "groupId" to groupId,
                    "status" to status.name,
                    "isGroupMessage" to isGroupMessage,
                    "timestamp" to System.currentTimeMillis()
                )
            )
            .await()
    }

    private fun chatMessageFromDirectDoc(doc: DocumentSnapshot): ChatMessage? {
        val id = doc.getString("id") ?: return null
        val senderId = doc.getString("senderId") ?: return null
        val receiverId = doc.getString("receiverId") ?: return null
        val content = doc.getString("content").orEmpty()
        val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()
        val messageType = runCatching {
            MessageType.valueOf(doc.getString("messageType") ?: MessageType.TEXT.name)
        }.getOrDefault(MessageType.TEXT)

        return ChatMessage(
            id = id,
            senderId = senderId,
            receiverId = receiverId,
            content = content,
            timestamp = timestamp,
            messageType = messageType,
            deliveryStatus = DeliveryStatus.DELIVERED,
            transportType = TransportType.INTERNET
        )
    }

    private fun chatMessageFromGroupDoc(doc: DocumentSnapshot): ChatMessage? {
        val id = doc.getString("id") ?: return null
        val senderId = doc.getString("senderId") ?: return null
        val groupId = doc.getString("groupId") ?: return null
        val content = doc.getString("content").orEmpty()
        val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()
        val messageType = runCatching {
            MessageType.valueOf(doc.getString("messageType") ?: MessageType.TEXT.name)
        }.getOrDefault(MessageType.TEXT)

        return ChatMessage(
            id = id,
            senderId = senderId,
            receiverId = groupId,
            content = content,
            timestamp = timestamp,
            messageType = messageType,
            deliveryStatus = DeliveryStatus.DELIVERED,
            transportType = TransportType.INTERNET,
            isGroupMessage = true,
            groupId = groupId
        )
    }

    private fun receiptStatusFromDoc(doc: DocumentSnapshot): DeliveryStatus? {
        return runCatching {
            DeliveryStatus.valueOf(doc.getString("status") ?: return null)
        }.getOrNull()
    }

    private fun statusRank(status: DeliveryStatus): Int = when (status) {
        DeliveryStatus.PENDING -> 0
        DeliveryStatus.SENT -> 1
        DeliveryStatus.DELIVERED -> 2
        DeliveryStatus.READ -> 3
        DeliveryStatus.FAILED -> -1
    }

    private fun isInternetAvailable(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun canUseFirebaseTransport(): Boolean {
        return firebaseAvailable && firestore != null && isInternetAvailable()
    }

    private fun hasConnectedPeer(endpointId: String): Boolean {
        return (p2pConnectionManager.connectionState.value as? P2pConnectionState.Active)
            ?.connectedPeerIds
            ?.contains(endpointId) == true
    }

    private fun hasAnyConnectedPeers(): Boolean {
        return ((p2pConnectionManager.connectionState.value as? P2pConnectionState.Active)
            ?.connectedPeerIds
            ?.isNotEmpty() == true)
    }

    private companion object {
        const val TAG = "MessageRepositoryImpl"
        const val DIRECT_MESSAGES_COLLECTION = "direct_messages"
        const val GROUP_MESSAGES_COLLECTION = "group_messages"
        const val MESSAGE_RECEIPTS_COLLECTION = "message_receipts"
        const val CONNECTION_WAIT_TIMEOUT_MS = 20_000L
    }
}

private inline fun <K, T, V> Iterable<T>.groupByNotNull(
    keySelector: (T) -> K?,
    valueTransform: (T) -> V?
): Map<K, List<V>> {
    return buildMap {
        for (item in this@groupByNotNull) {
            val key = keySelector(item) ?: continue
            val value = valueTransform(item) ?: continue
            put(key, (get(key).orEmpty() + value))
        }
    }
}

