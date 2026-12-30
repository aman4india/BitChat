package com.aman4india.bitchat.data.repository

import android.net.Uri
import com.aman4india.bitchat.core.logging.P2pTraceLogger
import com.aman4india.bitchat.data.local.MessageDao
import com.aman4india.bitchat.data.local.UnreadCount
import com.aman4india.bitchat.data.media.MediaStorage
import com.aman4india.bitchat.data.nostr.IdentityStore
import com.aman4india.bitchat.domain.model.AddFriendResult
import com.aman4india.bitchat.domain.model.FriendLink
import com.aman4india.bitchat.domain.model.ChatGroup
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.DiscoveryProfileCodec
import com.aman4india.bitchat.domain.model.Introduction
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.RemoteCandidate
import com.aman4india.bitchat.domain.model.Status
import com.aman4india.bitchat.domain.model.TransportType
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.model.canAdvanceTo
import com.aman4india.bitchat.domain.model.messagePreview
import com.aman4india.bitchat.domain.repository.GroupRepository
import com.aman4india.bitchat.domain.repository.InternetRelay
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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
 * Stores conversations and speaks the BitChat protocol: identity, messages, receipts, group membership
 * and statuses. People in range are reached directly. Texts, receipts and group changes for everyone
 * else go through [InternetRelay] and [MessageBridge].
 */
@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val messageDao: MessageDao,
    private val p2pConnectionManager: P2pConnectionManager,
    private val groupRepository: GroupRepository,
    private val userRepository: UserRepository,
    private val statusRepository: StatusRepository,
    private val internetRelay: InternetRelay,
    private val bridge: MessageBridge,
    private val identity: IdentityStore,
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
    /** Messages handed to a link, and whether they left. Stops one message being sent twice at once. */
    private val sentOnLink = ConcurrentHashMap<SendKey, Boolean>()
    private val relayRequests = Channel<Unit>(Channel.CONFLATED)
    private val bridgeRequests = Channel<Unit>(Channel.CONFLATED)
    /** When each friend request last left, by invite. */
    private val requestsRelayed = ConcurrentHashMap<String, Long>()
    private val requestsBridged = ConcurrentHashMap<String, Long>()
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
            userRepository.forgetAllEndpoints()
            messageDao.failUnreachable(localUserId)
            messageDao.cleanOutbox()
            statusRepository.removeExpired()
            launch { p2pConnectionManager.events.collect { handleEvent(localUserId, it) } }
            launch { trackPeersInRange(localUserId) }
            launch { AutoConnector(p2pConnectionManager, localUserId, ::hasWaitingMessages).run() }
            launch { retryRegularly() }
            launch { internetRelay.run { senderKey, body -> handleRemote(localUserId, senderKey, body, TransportType.INTERNET) } }
            launch { internetRelay.state.collect { relayRequests.trySend(Unit) } }
            launch { for (request in relayRequests) relayWaiting() }
            launch { for (request in bridgeRequests) bridgeWaiting() }
            launch { bridge.run(localUserId) }
        }
    }

    override fun stopSync() {
        syncedUserId = null
        syncJob?.cancel()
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

    /** Saves the message for everyone it is meant for, then sends it to those who are in range. */
    private suspend fun deliver(message: ChatMessage) {
        if (message.groupId == null && userRepository.isBlocked(message.receiverId)) return
        val recipients = message.groupId
            ?.let { groupRepository.getGroupMemberIds(it) - message.senderId }
            ?: listOf(message.receiverId)
        val status = if (recipients.isEmpty()) DeliveryStatus.FAILED else DeliveryStatus.PENDING
        messageDao.enqueue(message.copy(deliveryStatus = status, transportType = TransportType.P2P), recipients)
        recipients.forEach { peerId ->
            scope.launch {
                userRepository.findPeer(peerId)?.endpointId?.let { sendWaiting(it) }
                sendAround()
            }
        }
    }

    private val _newFriends = MutableSharedFlow<User>(extraBufferCapacity = 16)
    override val newFriends: Flow<User> = _newFriends.asSharedFlow()

    override suspend fun addFriend(link: FriendLink): AddFriendResult =
        userRepository.addFriend(link).also {
            if (it != AddFriendResult.ADDED && it != AddFriendResult.ALREADY_FRIENDS) return@also
            requestsRelayed.remove(link.invite)
            requestsBridged.remove(link.invite)
            sendAround()
        }

    override suspend fun removePerson(peerId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val peer = userRepository.findPeer(peerId) ?: return
        userRepository.removePeer(peer.id, groupRepository.getSharedGroups(localUserId, peer.id).isNotEmpty())
        messageDao.deleteDirectConversation(localUserId, peer.id)
        messageDao.cleanOutbox()
        statusRepository.removeFrom(peer.id)
        notificationManager.dismiss(peer.id)
    }

    override suspend fun setBlocked(peerId: String, blocked: Boolean) {
        val peer = userRepository.findPeer(peerId) ?: return
        userRepository.setBlocked(peer.id, blocked)
        if (!blocked) return
        // Texts to a shared group still go out, like to any other member.
        messageDao.getWaitingFor(peer.id).filter { it.groupId == null }.forEach { messageDao.giveUp(it.id) }
        statusRepository.removeFrom(peer.id)
        notificationManager.dismiss(peer.id)
    }

    /** Friend requests that are due, for people who aren't directly connected. */
    private suspend fun friendRequests(sentAt: Map<String, Long>, againAfterMs: Long): List<User> {
        val connected = p2pConnectionManager.connectionState.value.connectedPeerIds
        return userRepository.getUnconfirmedFriends().filter {
            it.endpointId !in connected && (sentAt[it.pendingInvite] ?: 0L) <= System.currentTimeMillis() - againAfterMs
        }
    }

    private suspend fun friendRequest(friend: User): String? {
        val localUser = userRepository.getLocalUser() ?: return null
        val request = P2pPayloadEnvelope(P2pPayloadKind.FRIEND_REQUEST, "friend-${friend.id}", localUser.id)
        return P2pPayloadCodec.encode(introduceTo(friend, request))
    }

    /** Someone who may not have added us yet ignores anything that doesn't come with their invite. */
    private suspend fun introduceTo(peer: User?, payload: P2pPayloadEnvelope): P2pPayloadEnvelope {
        val invite = peer?.pendingInvite ?: return payload
        return payload.copy(invite = invite, displayName = userRepository.getLocalUser()?.name)
    }

    /** Looks for texts that can't go directly and sends them over the internet and through people nearby. */
    private fun sendAround() {
        relayRequests.trySend(Unit)
        bridgeRequests.trySend(Unit)
    }

    private suspend fun textsForPeopleAway(): List<RemoteCandidate> = messageDao.getRemoteCandidates().filter {
        val links = p2pConnectionManager.connectionState.value
        it.endpointId !in links.connectedPeerIds && it.endpointId !in links.connectingPeerIds
    }

    /** Sends waiting texts over the internet to people we aren't directly connected to. */
    private suspend fun relayWaiting() {
        if (!internetRelay.state.value.isOnline) return
        for (friend in friendRequests(requestsRelayed, RELAY_AGAIN_MS)) {
            if (!internetRelay.send(friend.relayKey ?: continue, friendRequest(friend) ?: continue)) continue
            requestsRelayed[friend.pendingInvite ?: continue] = System.currentTimeMillis()
        }
        // Relays may drop a message, so one that was never confirmed is sent again after a while.
        for (candidate in textsForPeopleAway()) {
            if (candidate.relayedAt > System.currentTimeMillis() - RELAY_AGAIN_MS) continue
            val message = messageDao.getMessage(candidate.messageId) ?: continue
            val body = envelopeFor(message, candidate.peerId) ?: continue
            if (!internetRelay.send(candidate.relayKey, P2pPayloadCodec.encode(body))) continue
            messageDao.markRelayed(message.id, candidate.peerId, System.currentTimeMillis())
            messageDao.advanceStatus(message.id, DeliveryStatus.SENT)
        }
    }

    /** Leaves waiting texts with the bridge, which hands them to whoever is or comes nearby. */
    private suspend fun bridgeWaiting() {
        for (friend in friendRequests(requestsBridged, MessageBridge.CARRY_MS)) {
            bridge.post(friend.relayKey ?: continue, friendRequest(friend) ?: continue)
            requestsBridged[friend.pendingInvite ?: continue] = System.currentTimeMillis()
        }
        for (candidate in textsForPeopleAway()) {
            if (candidate.bridgedAt > System.currentTimeMillis() - MessageBridge.CARRY_MS) continue
            val message = messageDao.getMessage(candidate.messageId) ?: continue
            val body = envelopeFor(message, candidate.peerId) ?: continue
            messageDao.markBridged(message.id, candidate.peerId, System.currentTimeMillis())
            bridge.post(candidate.relayKey, P2pPayloadCodec.encode(body), message.id)
        }
    }

    /** Null, and no longer waiting, when the message is for a group this person has left. */
    private suspend fun envelopeFor(message: ChatMessage, peerId: String): P2pPayloadEnvelope? {
        val group = message.groupId?.let { groupRepository.getGroup(it) }
        val memberIds = group?.let { groupRepository.getGroupMemberIds(it.id) }.orEmpty()
        if (message.groupId != null && peerId !in memberIds) {
            messageDao.removeFromOutbox(message.id, peerId)
            return null
        }
        val payload = P2pPayloadEnvelope(
            kind = if (group != null) P2pPayloadKind.GROUP_MESSAGE else P2pPayloadKind.DIRECT_MESSAGE,
            messageId = message.id,
            senderId = message.senderId,
            receiverId = message.receiverId,
            groupId = group?.id,
            groupName = group?.name,
            memberIds = memberIds,
            introductions = introductionsFor(memberIds),
            content = message.content,
            displayName = sharedProfile()?.name,
            messageType = message.messageType,
            timestamp = message.timestamp
        )
        return introduceTo(userRepository.findPeer(peerId), payload)
    }

    /** Lets group members reach each other over the internet even if they never met. */
    private suspend fun introductionsFor(memberIds: List<String>): List<Introduction> {
        if (memberIds.isEmpty()) return emptyList()
        val others = userRepository.getPeers().first().filter { it.id in memberIds }
            .mapNotNull { peer -> peer.relayKey?.let { Introduction(peer.id, peer.name, it) } }
        val me = userRepository.getLocalUser()?.takeIf { it.id in memberIds }
            ?.let { Introduction(it.id, sharedProfile()?.name.orEmpty(), internetRelay.publicKey) }
        return (others + listOfNotNull(me)).take(MAX_INTRODUCTIONS)
    }

    private suspend fun hasWaitingMessages(endpointId: String): Boolean =
        messageDao.isAnythingWaitingFor(listOfNotNull(endpointId, userRepository.findPeer(endpointId)?.id))

    /** Sends everything stored for this person. What doesn't get through stays stored. */
    private suspend fun sendWaiting(endpointId: String) {
        if (!hasWaitingMessages(endpointId) || !ensureConnected(endpointId)) return
        // The other device ignores messages that aren't addressed to its permanent id.
        val peer = awaitIdentity(endpointId) ?: return
        messageDao.readdress(oldId = endpointId, newId = peer.id)
        for (message in messageDao.getWaitingFor(peer.id)) {
            if (message.messageType == MessageType.TEXT) {
                sendOne(endpointId, peer.id, message)
            } else {
                // A large file shouldn't hold up the texts written after it.
                scope.launch { sendOne(endpointId, peer.id, message) }
            }
        }
    }

    private suspend fun sendOne(endpointId: String, peerId: String, message: ChatMessage) {
        val payload = envelopeFor(message, peerId) ?: return
        val key = SendKey(endpointId, message.id)
        if (sentOnLink.putIfAbsent(key, false) != null) return
        runCatching { send(endpointId, message, payload).getOrThrow() }
            .onSuccess {
                sentOnLink[key] = true
                messageDao.advanceStatus(message.id, DeliveryStatus.SENT)
            }
            .onFailure { error ->
                sentOnLink.remove(key)
                if (error is IllegalArgumentException) messageDao.giveUp(message.id)
            }
    }

    /** A transfer can fail while the link stays up, and then no reconnect would trigger another try. */
    private suspend fun retryRegularly() {
        while (true) {
            delay(RETRY_INTERVAL_MS)
            p2pConnectionManager.connectionState.value.connectedPeerIds.forEach { endpointId ->
                scope.launch { sendWaiting(endpointId) }
            }
            sendAround()
            bridge.wake()
        }
    }

    private suspend fun send(endpointId: String, message: ChatMessage, payload: P2pPayloadEnvelope): Result<Unit> {
        if (message.messageType == MessageType.TEXT) {
            return p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(payload))
        }

        val uri = when {
            message.content.startsWith("data:") -> mediaStorage.importInline(message.content)
            message.content.isBlank() -> null
            else -> Uri.parse(message.content)
        } ?: return Result.failure(IllegalArgumentException("No file to send"))
        val file = File(uri.path.orEmpty())
        if (!file.isFile) return Result.failure(IllegalArgumentException("The file is gone"))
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
        }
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
    private suspend fun trackPeersInRange(localUserId: String) {
        var known = emptyMap<String, String>()
        combine(
            p2pConnectionManager.discoveredPeers,
            p2pConnectionManager.connectionState.map { it.connectedPeerIds }.distinctUntilChanged()
        ) { discovered, connected -> discovered to connected }.collect { (discovered, connected) ->
            val names = discovered.associate { it.endpointId to it.endpointName }
            // Someone who is no longer discoverable but still connected is still in range.
            val current = connected.associateWith { known[it].orEmpty() } + names
            val gone = known.keys - current.keys
            gone.forEach { userRepository.handlePeerOutOfRange(it) }
            if (gone.isNotEmpty()) {
                messageDao.failUnreachable(localUserId)
                messageDao.cleanOutbox()
                sendAround()
            }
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
                is P2pEvent.Connected -> {
                    // Whatever left on an earlier link without being confirmed has to go again.
                    sentOnLink.entries.removeIf { it.key.endpointId == event.endpointId && it.value }
                    bridge.onConnected(event.endpointId)
                    sendIdentity(event.endpointId)
                    scope.launch { sendWaiting(event.endpointId) }
                }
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
                        about = profile?.about,
                        relayKey = internetRelay.publicKey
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
        val isBlocked = userRepository.isBlocked(payload.senderId, payload.relayKey)
        if (isBlocked && payload.kind !in FROM_BLOCKED) return

        when (payload.kind) {
            P2pPayloadKind.DIRECT_MESSAGE, P2pPayloadKind.GROUP_MESSAGE -> {
                identify(event.endpointId, payload)
                val content = payload.content.orEmpty()
                val stored = if (content.startsWith("data:") && payload.messageType != MessageType.TEXT) {
                    mediaStorage.importInline(content)?.toString().orEmpty()
                } else {
                    content
                }
                acceptMessage(localUserId, payload, stored)
            }

            P2pPayloadKind.DIRECT_MEDIA_FILE_META ->
                payload.fileToken?.let { expectedFiles[fileKey(event.endpointId, it)] = payload }

            P2pPayloadKind.DELIVERY_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.DELIVERED)
            P2pPayloadKind.READ_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.READ)
            P2pPayloadKind.PROFILE_SHARE -> {
                val peer = identify(event.endpointId, payload) ?: return
                payload.relayKey?.let { userRepository.saveRelayKey(peer.id, it) }
                if (isBlocked) {
                    scope.launch { sendWaiting(event.endpointId) }
                } else {
                    catchUp(localUserId, peer.id, event.endpointId)
                }
            }

            P2pPayloadKind.GROUP_SYNC -> handleGroupSync(payload)
            // People on a direct link already know each other. These always come sealed.
            P2pPayloadKind.FRIEND_REQUEST, P2pPayloadKind.FRIEND_ACCEPT -> Unit
            P2pPayloadKind.BRIDGE -> bridge.accept(event.endpointId, payload) { senderKey, body ->
                handleRemote(localUserId, senderKey, body, TransportType.BRIDGE)
            }
            P2pPayloadKind.STATUS -> {
                identify(event.endpointId, payload)
                statusRepository.receive(
                    Status(payload.messageId, payload.senderId, payload.content.orEmpty(), payload.timestamp)
                )
            }
        }
    }

    /** [senderKey] is proven by the encryption; everything in [body] is only what the sender claims. */
    private suspend fun handleRemote(
        localUserId: String,
        senderKey: String,
        body: String,
        transport: TransportType
    ) {
        val payload = P2pPayloadCodec.decode(body) ?: return
        if (payload.kind !in FROM_BLOCKED && userRepository.isBlocked(payload.senderId, senderKey)) return
        var sender = userRepository.findPeer(payload.senderId)
        val wantsIn = payload.kind == P2pPayloadKind.FRIEND_REQUEST || sender?.relayKey == null
        if (wantsIn && payload.invite == identity.invite.value) {
            val isNew = userRepository.acceptFriend(payload.senderId, payload.displayName.orEmpty(), senderKey)
            sender = userRepository.findPeer(payload.senderId)
            if (isNew && sender != null) {
                _newFriends.tryEmit(sender)
                if (payload.kind == P2pPayloadKind.FRIEND_REQUEST) {
                    notificationManager.notifyIncoming(sender.id, false, sender.name, "Added you as a friend")
                }
            }
        }
        if (sender == null || sender.id != payload.senderId || sender.relayKey != senderKey) {
            P2pTraceLogger.warn("remote_from_stranger", "kind=${payload.kind} transport=$transport")
            return
        }
        // Whatever they send us shows that they have added us.
        if (sender.pendingInvite != null) userRepository.confirmFriend(sender.id, senderKey)
        when (payload.kind) {
            P2pPayloadKind.FRIEND_REQUEST -> sendByAnyRoute(
                sender.id,
                P2pPayloadEnvelope(P2pPayloadKind.FRIEND_ACCEPT, payload.messageId, localUserId),
                alsoBridge = transport == TransportType.BRIDGE
            )
            P2pPayloadKind.FRIEND_ACCEPT -> Unit
            P2pPayloadKind.DIRECT_MESSAGE, P2pPayloadKind.GROUP_MESSAGE ->
                if (payload.messageType == MessageType.TEXT) {
                    acceptMessage(localUserId, payload, payload.content.orEmpty(), transport)
                }
            P2pPayloadKind.DELIVERY_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.DELIVERED)
            P2pPayloadKind.READ_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.READ)
            P2pPayloadKind.GROUP_SYNC -> handleGroupSync(payload)
            // Identity is only accepted in person, and files and statuses only travel directly.
            P2pPayloadKind.PROFILE_SHARE, P2pPayloadKind.DIRECT_MEDIA_FILE_META, P2pPayloadKind.STATUS,
            P2pPayloadKind.BRIDGE -> Unit
        }
    }

    private suspend fun handleFile(localUserId: String, event: P2pEvent.FileReceived) {
        val payload = expectedFiles.remove(fileKey(event.endpointId, event.token)) ?: return
        val uri = mediaStorage.importReceived(event.fileUri, payload.fileName) ?: return
        identify(event.endpointId, payload)
        acceptMessage(localUserId, payload, uri.toString())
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
        payload: P2pPayloadEnvelope,
        content: String,
        transport: TransportType = TransportType.P2P
    ) {
        val groupId = payload.groupId
        if (groupId == null) {
            if (payload.receiverId != localUserId) return
        } else if (!isGroupMessageForUs(localUserId, groupId, payload)) {
            return
        } else {
            userRepository.introduce(payload.introductions)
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
                transportType = transport,
                isGroupMessage = groupId != null,
                groupId = groupId
            )
        )
        sendReceipt(payload.senderId, localUserId, payload.messageId, P2pPayloadKind.DELIVERY_ACK, transport)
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
        if (message.senderId != localUserId) return
        messageDao.removeFromOutbox(message.id, payload.senderId)
        // One member having a group message says nothing about the others.
        if (message.groupId == null && message.receiverId == payload.senderId) messageDao.advanceStatus(message.id, status)
    }

    /** [arrivedBy] is how the message came, and so a way that is known to work. */
    private fun sendReceipt(
        peerId: String,
        localUserId: String,
        messageId: String,
        kind: P2pPayloadKind,
        arrivedBy: TransportType
    ) {
        scope.launch {
            if (userRepository.isBlocked(peerId)) return@launch
            sendByAnyRoute(
                peerId,
                P2pPayloadEnvelope(kind = kind, messageId = messageId, senderId = localUserId),
                alsoBridge = arrivedBy == TransportType.BRIDGE
            )
        }
    }

    /** Directly if there is a link, otherwise over the internet or through people nearby if we know their key. */
    private suspend fun sendByAnyRoute(peerId: String, payload: P2pPayloadEnvelope, alsoBridge: Boolean = false) {
        val peer = userRepository.findPeer(peerId) ?: return
        val body = P2pPayloadCodec.encode(introduceTo(peer, payload))
        val link = peer.endpointId?.takeIf { it in p2pConnectionManager.connectionState.value.connectedPeerIds }
        if (link != null && p2pConnectionManager.sendMessage(link, body).isSuccess) return
        val key = peer.relayKey ?: return
        if (!internetRelay.send(key, body) || alsoBridge) bridge.post(key, body)
    }

    /** Everything that had to wait until this person was back in range. */
    private fun catchUp(localUserId: String, peerId: String, endpointId: String) {
        scope.launch {
            val groups = groupRepository.getSharedGroups(localUserId, peerId)
            groups.forEach {
                val sync = groupSync(localUserId, it, groupRepository.getGroupMemberIds(it.id))
                p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(sync))
            }
            statusRepository.shareWith(endpointId)
            sendWaiting(endpointId)
            bridge.wake()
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
            sendReceipt(message.senderId, localUserId, message.id, P2pPayloadKind.READ_ACK, message.transportType)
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

    /** Tells everyone we can reach right away; the rest are told when they next connect. */
    private suspend fun announceGroup(
        localUserId: String,
        group: ChatGroup,
        memberIds: List<String>,
        recipients: List<String>
    ) {
        val payload = groupSync(localUserId, group, memberIds)
        recipients.filter { it != localUserId }.forEach { peerId ->
            scope.launch {
                userRepository.findPeer(peerId)?.endpointId?.let { ensureConnected(it) }
                sendByAnyRoute(peerId, payload)
            }
        }
    }

    private suspend fun groupSync(localUserId: String, group: ChatGroup, memberIds: List<String>) = P2pPayloadEnvelope(
        kind = P2pPayloadKind.GROUP_SYNC,
        messageId = "group-${group.id}",
        senderId = localUserId,
        groupId = group.id,
        groupName = group.name,
        memberIds = memberIds,
        introductions = introductionsFor(memberIds),
        timestamp = group.updatedAt
    )

    private suspend fun handleGroupSync(payload: P2pPayloadEnvelope) {
        val groupId = payload.groupId ?: return
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val existing = groupRepository.getGroup(groupId)
        if (existing == null) {
            if (localUserId !in payload.memberIds || payload.senderId !in payload.memberIds) return
        } else {
            if (payload.senderId !in groupRepository.getGroupMemberIds(groupId)) return
            if (payload.timestamp <= existing.updatedAt) {
                // Nothing new about the group, but the sender may know keys that we don't.
                userRepository.introduce(payload.introductions)
                return
            }
        }
        userRepository.introduce(payload.introductions)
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
        // Someone in range would be rediscovered at once, and someone with a key can still write to us.
        if (peer != null && peer.endpointId == null && peer.relayKey == null && !peer.isBlocked) userRepository.deletePeer(peer.id)
    }

    private data class SendKey(val endpointId: String, val messageId: String)

    private companion object {
        const val CONNECT_TIMEOUT_MS = 20_000L
        const val IDENTITY_TIMEOUT_MS = 5_000L
        const val RETRY_INTERVAL_MS = 30_000L
        const val RELAY_AGAIN_MS = 12 * 60 * 60 * 1000L
        const val MAX_INTRODUCTIONS = 60

        /**
         * What still counts from a blocked person: confirmations of our own texts to a shared group, who
         * they are, and sealed parcels they carry for others.
         */
        val FROM_BLOCKED = setOf(
            P2pPayloadKind.DELIVERY_ACK, P2pPayloadKind.READ_ACK, P2pPayloadKind.PROFILE_SHARE, P2pPayloadKind.BRIDGE
        )
    }
}
