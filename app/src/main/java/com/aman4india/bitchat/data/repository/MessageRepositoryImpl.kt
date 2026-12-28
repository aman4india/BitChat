package com.aman4india.bitchat.data.repository

import android.net.Uri
import com.aman4india.bitchat.core.logging.P2pTraceLogger
import com.aman4india.bitchat.data.local.MessageDao
import com.aman4india.bitchat.data.local.UnreadCount
import com.aman4india.bitchat.data.media.MediaStorage
import com.aman4india.bitchat.domain.model.ChatGroup
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.DiscoveryProfileCodec
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.Status
import com.aman4india.bitchat.domain.model.TransportType
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.model.canAdvanceTo
import com.aman4india.bitchat.domain.model.messagePreview
import com.aman4india.bitchat.domain.repository.GroupRepository
import com.aman4india.bitchat.domain.repository.MessageRepository
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.P2pEvent
import com.aman4india.bitchat.domain.repository.StatusRepository
import com.aman4india.bitchat.domain.repository.UserRepository
import com.aman4india.bitchat.notifications.BitChatNotificationManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores conversations and speaks the BitChat protocol with directly connected devices: identity,
 * messages, receipts, group membership and statuses.
 */
@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val messageDao: MessageDao,
    private val p2pConnectionManager: P2pConnectionManager,
    private val groupRepository: GroupRepository,
    private val userRepository: UserRepository,
    private val statusRepository: StatusRepository,
    private val internetSync: InternetMessageSync,
    private val mediaStorage: MediaStorage,
    private val notificationManager: BitChatNotificationManager
) : MessageRepository {

    // Sends belong to the app rather than a screen, so leaving a chat doesn't abandon them.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            P2pTraceLogger.warn("repository_error", "", error)
        }
    )
    private var syncJob: Job? = null
    private var syncedUserId: String? = null
    private val expectedFiles = ConcurrentHashMap<String, P2pPayloadEnvelope>()

    override fun getDirectMessages(userId: String, peerId: String): Flow<List<ChatMessage>> =
        messageDao.getChatMessages(userId, peerId)

    override fun getGroupMessages(groupId: String): Flow<List<ChatMessage>> =
        messageDao.getGroupMessages(groupId)

    override fun getLatestMessages(userId: String): Flow<List<ChatMessage>> =
        messageDao.getLatestMessages(userId)

    override fun getUnreadCounts(userId: String): Flow<List<UnreadCount>> =
        messageDao.getUnreadCounts(userId)

    override fun startSync(localUserId: String) {
        if (localUserId.isBlank() || syncedUserId == localUserId) return
        syncedUserId = localUserId
        val previous = syncJob
        syncJob = scope.launch {
            previous?.cancelAndJoin()
            messageDao.failInterruptedSends(localUserId)
            userRepository.forgetAllEndpoints()
            statusRepository.removeExpired()
            launch { p2pConnectionManager.events.collect { handleEvent(localUserId, it) } }
            launch { trackPeersInRange() }
        }
        internetSync.start(localUserId) { message -> receive(message) }
    }

    // region Sending

    override suspend fun sendDirect(peerId: String, content: String, type: MessageType) {
        val localUser = userRepository.getLocalUser() ?: return
        deliver(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                senderId = localUser.id,
                receiverId = userRepository.findPeer(peerId)?.id ?: peerId,
                content = content,
                messageType = type
            )
        )
    }

    override suspend fun sendToGroup(groupId: String, content: String, type: MessageType) {
        val localUser = userRepository.getLocalUser() ?: return
        deliver(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                senderId = localUser.id,
                receiverId = groupId,
                content = content,
                messageType = type,
                isGroupMessage = true,
                groupId = groupId
            )
        )
    }

    override suspend fun retry(messageId: String) {
        val message = messageDao.getMessage(messageId) ?: return
        if (message.deliveryStatus == DeliveryStatus.FAILED) deliver(message)
    }

    private suspend fun deliver(message: ChatMessage) {
        val pending = message.copy(
            deliveryStatus = DeliveryStatus.PENDING,
            transportType = TransportType.P2P
        )
        messageDao.insertMessage(pending)
        scope.launch {
            val sent = runCatching {
                if (pending.groupId != null) deliverToGroup(pending, pending.groupId) else deliverToPeer(pending)
            }.getOrDefault(false)
            messageDao.advanceStatus(pending.id, if (sent) DeliveryStatus.SENT else DeliveryStatus.FAILED)
        }
    }

    private suspend fun deliverToPeer(message: ChatMessage): Boolean {
        val endpointId = userRepository.findPeer(message.receiverId)?.endpointId ?: return false
        if (!ensureConnected(endpointId)) return false
        // The other device ignores messages that aren't addressed to its permanent id.
        val peer = awaitIdentity(endpointId) ?: return false
        val addressed = message.copy(receiverId = peer.id)
        if (addressed != message) messageDao.insertMessage(addressed)
        return send(endpointId, addressed, P2pPayloadKind.DIRECT_MESSAGE, group = null, memberIds = emptyList())
    }

    private suspend fun deliverToGroup(message: ChatMessage, groupId: String): Boolean {
        val group = groupRepository.getGroup(groupId) ?: return false
        val memberIds = groupRepository.getGroupMemberIds(groupId)
        return memberIds
            .filter { it != message.senderId }
            .mapNotNull { userRepository.findPeer(it)?.endpointId }
            .map { endpointId ->
                scope.async {
                    ensureConnected(endpointId) &&
                        send(endpointId, message, P2pPayloadKind.GROUP_MESSAGE, group, memberIds)
                }
            }
            .awaitAll()
            .any { it }
    }

    private suspend fun send(
        endpointId: String,
        message: ChatMessage,
        kind: P2pPayloadKind,
        group: ChatGroup?,
        memberIds: List<String>
    ): Boolean {
        val payload = P2pPayloadEnvelope(
            kind = kind,
            messageId = message.id,
            senderId = message.senderId,
            receiverId = message.receiverId,
            groupId = group?.id,
            groupName = group?.name,
            memberIds = memberIds,
            content = message.content,
            displayName = sharedProfile()?.name,
            messageType = message.messageType,
            timestamp = message.timestamp
        )
        if (message.messageType == MessageType.TEXT) {
            return p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(payload)).isSuccess
        }

        val uri = when {
            message.content.startsWith("data:") -> mediaStorage.importInline(message.content)
            message.content.isBlank() -> null
            else -> Uri.parse(message.content)
        } ?: return false
        val file = File(uri.path.orEmpty()).takeIf { it.isFile } ?: return false
        return p2pConnectionManager.sendFile(endpointId, file) { token ->
            P2pPayloadCodec.encode(
                payload.copy(
                    kind = P2pPayloadKind.DIRECT_MEDIA_FILE_META,
                    content = null,
                    fileToken = token,
                    fileName = MediaStorage.originalName(message.content),
                    mimeType = mediaStorage.mimeType(uri)
                )
            )
        }.isSuccess
    }

    override suspend fun connect(peerId: String) {
        userRepository.findPeer(peerId)?.endpointId?.let(p2pConnectionManager::connect)
    }

    private suspend fun ensureConnected(endpointId: String): Boolean {
        p2pConnectionManager.connect(endpointId)
        return withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            p2pConnectionManager.connectionState.first { endpointId in it.connectedPeerIds }
        } != null
    }

    private suspend fun awaitIdentity(endpointId: String): User? = withTimeoutOrNull(IDENTITY_TIMEOUT_MS) {
        userRepository.getPeers()
            .mapNotNull { peers -> peers.find { it.endpointId == endpointId && it.id != endpointId } }
            .first()
    }

    // endregion

    // region Receiving

    /** Mirrors who is reachable right now into the stored peers. */
    private suspend fun trackPeersInRange() {
        var known = emptyMap<String, String>()
        combine(
            p2pConnectionManager.discoveredPeers,
            p2pConnectionManager.connectionState.map { it.connectedPeerIds }.distinctUntilChanged()
        ) { discovered, connected -> discovered to connected }.collect { (discovered, connected) ->
            val names = discovered.associate { it.endpointId to it.endpointName }
            // Someone who is no longer discoverable but still connected is still in range.
            val current = connected.associateWith { known[it].orEmpty() } + names
            (known.keys - current.keys).forEach { userRepository.handlePeerOutOfRange(it) }
            names.filter { (endpointId, name) -> known[endpointId] != name }.forEach { (endpointId, name) ->
                val profile = DiscoveryProfileCodec.decode(name)
                userRepository.reconcilePeerIdentity(
                    endpointId = endpointId,
                    stableId = profile?.userId,
                    // A private profile carries the default name, which must not replace a real one.
                    name = if (profile == null) name else profile.name.takeIf { it != DEFAULT_DISPLAY_NAME }.orEmpty(),
                    age = profile?.age ?: 0,
                    about = profile?.about.orEmpty()
                )
            }
            known = current
        }
    }

    private suspend fun handleEvent(localUserId: String, event: P2pEvent) {
        runCatching {
            when (event) {
                is P2pEvent.Connected -> sendIdentity(event.endpointId)
                is P2pEvent.MessageReceived -> handlePayload(localUserId, event)
                is P2pEvent.FileReceived -> handleFile(localUserId, event)
            }
        }.onFailure { P2pTraceLogger.warn("p2p_event_failed", "event=${event::class.simpleName}", it) }
    }

    private fun sendIdentity(endpointId: String) {
        scope.launch {
            val localUser = userRepository.getLocalUser() ?: return@launch
            // The id is needed to address messages, so it is sent even when the profile is private.
            val profile = sharedProfile()
            p2pConnectionManager.sendMessage(
                endpointId,
                P2pPayloadCodec.encode(
                    P2pPayloadEnvelope(
                        kind = P2pPayloadKind.PROFILE_SHARE,
                        messageId = "profile-${localUser.id}",
                        senderId = localUser.id,
                        displayName = profile?.name,
                        age = profile?.age,
                        about = profile?.about
                    )
                )
            )
        }
    }

    private suspend fun sharedProfile(): User? =
        userRepository.getLocalUser()?.takeIf { it.shareProfileDuringDiscovery }

    private suspend fun handlePayload(localUserId: String, event: P2pEvent.MessageReceived) {
        val payload = P2pPayloadCodec.decode(event.message) ?: return
        if (payload.senderId.isBlank() || payload.senderId == localUserId) return

        when (payload.kind) {
            P2pPayloadKind.DIRECT_MESSAGE, P2pPayloadKind.GROUP_MESSAGE -> {
                identify(event.endpointId, payload)
                val content = payload.content.orEmpty()
                val stored = if (content.startsWith("data:") && payload.messageType != MessageType.TEXT) {
                    mediaStorage.importInline(content)?.toString().orEmpty()
                } else {
                    content
                }
                acceptMessage(localUserId, event.endpointId, payload, stored)
            }

            P2pPayloadKind.DIRECT_MEDIA_FILE_META ->
                payload.fileToken?.let { expectedFiles[fileKey(event.endpointId, it)] = payload }

            P2pPayloadKind.DELIVERY_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.DELIVERED)
            P2pPayloadKind.READ_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.READ)
            P2pPayloadKind.PROFILE_SHARE -> {
                val peer = identify(event.endpointId, payload) ?: return
                catchUp(localUserId, peer.id, event.endpointId)
            }

            P2pPayloadKind.GROUP_SYNC -> handleGroupSync(payload)
            P2pPayloadKind.STATUS -> {
                identify(event.endpointId, payload)
                statusRepository.receive(
                    Status(payload.messageId, payload.senderId, payload.content.orEmpty(), payload.timestamp)
                )
            }
        }
    }

    private suspend fun handleFile(localUserId: String, event: P2pEvent.FileReceived) {
        val payload = expectedFiles.remove(fileKey(event.endpointId, event.token)) ?: return
        val uri = mediaStorage.importReceived(event.fileUri, payload.fileName) ?: return
        identify(event.endpointId, payload)
        acceptMessage(localUserId, event.endpointId, payload, uri.toString())
    }

    private fun fileKey(endpointId: String, token: String) = "$endpointId/$token"

    private suspend fun identify(endpointId: String, payload: P2pPayloadEnvelope): User? =
        userRepository.reconcilePeerIdentity(
            endpointId = endpointId,
            stableId = payload.senderId,
            name = payload.displayName.orEmpty(),
            age = payload.age ?: 0,
            about = payload.about.orEmpty()
        )

    private suspend fun acceptMessage(
        localUserId: String,
        endpointId: String,
        payload: P2pPayloadEnvelope,
        content: String
    ) {
        val groupId = payload.groupId
        if (groupId == null) {
            if (payload.receiverId != localUserId) return
        } else if (!isGroupMessageForUs(localUserId, groupId, payload)) {
            return
        }

        receive(
            ChatMessage(
                id = payload.messageId,
                senderId = payload.senderId,
                receiverId = groupId ?: localUserId,
                content = content,
                timestamp = payload.timestamp,
                messageType = payload.messageType,
                deliveryStatus = DeliveryStatus.DELIVERED,
                transportType = TransportType.P2P,
                isGroupMessage = groupId != null,
                groupId = groupId
            )
        )
        if (groupId == null) sendReceipt(endpointId, localUserId, payload.messageId, P2pPayloadKind.DELIVERY_ACK)
    }

    private suspend fun isGroupMessageForUs(
        localUserId: String,
        groupId: String,
        payload: P2pPayloadEnvelope
    ): Boolean {
        if (groupRepository.getGroup(groupId) != null) {
            val members = groupRepository.getGroupMemberIds(groupId)
            return localUserId in members && payload.senderId in members
        }
        // First we've heard of this group: someone added us while we were out of range.
        if (localUserId !in payload.memberIds || payload.senderId !in payload.memberIds) return false
        groupRepository.saveGroup(
            ChatGroup(id = groupId, name = payload.groupName ?: "Group", createdByUserId = payload.senderId),
            payload.memberIds
        )
        return true
    }

    private suspend fun receive(message: ChatMessage) {
        if (messageDao.insertIfNew(message) == -1L) return
        val sender = userRepository.findPeer(message.senderId)?.name ?: "New message"
        val group = message.groupId?.let { groupRepository.getGroup(it) }
        val preview = messagePreview(message.messageType, message.content)
        notificationManager.notifyIncoming(
            conversationId = message.groupId ?: message.senderId,
            isGroup = message.groupId != null,
            title = if (message.groupId != null) group?.name ?: "Group" else sender,
            body = if (message.groupId != null) "$sender: $preview" else preview
        )
    }

    private suspend fun handleReceipt(localUserId: String, payload: P2pPayloadEnvelope, status: DeliveryStatus) {
        val message = messageDao.getMessage(payload.messageId) ?: return
        if (message.senderId != localUserId || message.receiverId != payload.senderId) return
        messageDao.advanceStatus(payload.messageId, status)
    }

    private fun sendReceipt(endpointId: String, localUserId: String, messageId: String, kind: P2pPayloadKind) {
        scope.launch {
            p2pConnectionManager.sendMessage(
                endpointId,
                P2pPayloadCodec.encode(P2pPayloadEnvelope(kind = kind, messageId = messageId, senderId = localUserId))
            )
        }
    }

    /** Everything that had to wait until this person was back in range. */
    private fun catchUp(localUserId: String, peerId: String, endpointId: String) {
        scope.launch {
            val groups = groupRepository.getSharedGroups(localUserId, peerId)
            groups.forEach { sendGroupSync(endpointId, localUserId, it, groupRepository.getGroupMemberIds(it.id)) }
            statusRepository.shareWith(endpointId)
            val groupIds = groups.map { it.id }.toSet()
            messageDao.getOutgoing(localUserId, DeliveryStatus.FAILED, TransportType.P2P)
                .filter { if (it.groupId != null) it.groupId in groupIds else it.receiverId == peerId }
                .forEach { deliver(it) }
        }
    }

    // endregion

    // region Read state

    override suspend fun markDirectRead(peerId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val peer = userRepository.findPeer(peerId)
        val unread = messageDao.getUnreadFrom(localUserId, peer?.id ?: peerId)
        unread.forEach { message ->
            if (!message.deliveryStatus.canAdvanceTo(DeliveryStatus.READ)) return@forEach
            messageDao.setStatus(message.id, DeliveryStatus.READ)
            if (message.transportType == TransportType.INTERNET) {
                internetSync.sendReceipt(message, localUserId, DeliveryStatus.READ)
            } else {
                peer?.endpointId?.let { sendReceipt(it, localUserId, message.id, P2pPayloadKind.READ_ACK) }
            }
        }
    }

    override suspend fun markGroupRead(groupId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        messageDao.markGroupRead(localUserId, groupId)
    }

    // endregion

    // region Groups

    override suspend fun createGroup(name: String, memberIds: Set<String>): String? {
        val localUserId = userRepository.getLocalUser()?.id ?: return null
        val now = System.currentTimeMillis()
        val group = ChatGroup(
            id = UUID.randomUUID().toString(),
            name = name,
            createdByUserId = localUserId,
            createdAt = now,
            updatedAt = now
        )
        val members = memberIds.toList() + localUserId
        groupRepository.saveGroup(group, members)
        announceGroup(localUserId, group, members, recipients = members)
        return group.id
    }

    override suspend fun updateGroupMembers(groupId: String, memberIds: Set<String>) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val group = groupRepository.getGroup(groupId)?.copy(updatedAt = System.currentTimeMillis()) ?: return
        val previous = groupRepository.getGroupMemberIds(groupId)
        val members = memberIds.toList() + localUserId
        groupRepository.saveGroup(group, members)
        // People who were removed need to hear about it too.
        announceGroup(localUserId, group, members, recipients = (previous + members).distinct())
    }

    override suspend fun leaveGroup(groupId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val group = groupRepository.getGroup(groupId)
        val others = groupRepository.getGroupMemberIds(groupId) - localUserId
        messageDao.deleteGroupMessages(groupId)
        groupRepository.deleteGroup(groupId)
        if (group != null) {
            announceGroup(localUserId, group.copy(updatedAt = System.currentTimeMillis()), others, recipients = others)
        }
    }

    /** Tells members in range right away; everyone else is told when they next connect. */
    private suspend fun announceGroup(
        localUserId: String,
        group: ChatGroup,
        memberIds: List<String>,
        recipients: List<String>
    ) {
        recipients.filter { it != localUserId }
            .mapNotNull { userRepository.findPeer(it)?.endpointId }
            .forEach { endpointId ->
                scope.launch { if (ensureConnected(endpointId)) sendGroupSync(endpointId, localUserId, group, memberIds) }
            }
    }

    private suspend fun sendGroupSync(
        endpointId: String,
        localUserId: String,
        group: ChatGroup,
        memberIds: List<String>
    ) {
        p2pConnectionManager.sendMessage(
            endpointId,
            P2pPayloadCodec.encode(
                P2pPayloadEnvelope(
                    kind = P2pPayloadKind.GROUP_SYNC,
                    messageId = "group-${group.id}",
                    senderId = localUserId,
                    groupId = group.id,
                    groupName = group.name,
                    memberIds = memberIds,
                    timestamp = group.updatedAt
                )
            )
        )
    }

    private suspend fun handleGroupSync(payload: P2pPayloadEnvelope) {
        val groupId = payload.groupId ?: return
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val existing = groupRepository.getGroup(groupId)
        if (existing == null) {
            if (localUserId !in payload.memberIds || payload.senderId !in payload.memberIds) return
        } else {
            if (payload.timestamp <= existing.updatedAt) return
            if (payload.senderId !in groupRepository.getGroupMemberIds(groupId)) return
        }
        groupRepository.saveGroup(
            ChatGroup(
                id = groupId,
                name = payload.groupName ?: existing?.name ?: "Group",
                createdByUserId = existing?.createdByUserId ?: payload.senderId,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = payload.timestamp
            ),
            payload.memberIds
        )
    }

    // endregion

    override suspend fun deleteDirectConversation(peerId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val peer = userRepository.findPeer(peerId)
        messageDao.deleteDirectConversation(localUserId, peer?.id ?: peerId)
        // Someone in range would be rediscovered at once, so only forget people who are away.
        if (peer != null && peer.endpointId == null) userRepository.deletePeer(peer.id)
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 20_000L
        const val IDENTITY_TIMEOUT_MS = 5_000L
    }
}
