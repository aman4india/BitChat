package com.aman4india.backrow.data.repository

import android.net.Uri
import com.aman4india.backrow.core.logging.P2pTraceLogger
import com.aman4india.backrow.data.local.MessageDao
import com.aman4india.backrow.data.local.UnreadCount
import com.aman4india.backrow.data.media.MediaStorage
import com.aman4india.backrow.data.nostr.IdentityStore
import com.aman4india.backrow.domain.model.AddFriendResult
import com.aman4india.backrow.domain.model.FriendLink
import com.aman4india.backrow.domain.model.ChatGroup
import com.aman4india.backrow.domain.model.ChatMessage
import com.aman4india.backrow.domain.model.ClassCode
import com.aman4india.backrow.domain.model.ClassJoin
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.DiscoveryProfileCodec
import com.aman4india.backrow.domain.model.Introduction
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.P2pPayloadCodec
import com.aman4india.backrow.domain.model.P2pPayloadEnvelope
import com.aman4india.backrow.domain.model.P2pPayloadKind
import com.aman4india.backrow.domain.model.RemoteCandidate
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.domain.model.TransportType
import com.aman4india.backrow.domain.model.User
import com.aman4india.backrow.domain.model.canAdvanceTo
import com.aman4india.backrow.domain.model.isPermanentId
import com.aman4india.backrow.domain.model.isRunBy
import com.aman4india.backrow.domain.model.messagePreview
import com.aman4india.backrow.domain.repository.GroupRepository
import com.aman4india.backrow.domain.repository.InternetRelay
import com.aman4india.backrow.domain.repository.MessageRepository
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.P2pEvent
import com.aman4india.backrow.domain.repository.StatusRepository
import com.aman4india.backrow.domain.repository.UserRepository
import com.aman4india.backrow.notifications.BackRowNotificationManager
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
 * Stores conversations and speaks the BackRow protocol: identity, messages, receipts, group membership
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
    private val handshake: Handshake,
    private val mediaStorage: MediaStorage,
    private val notificationManager: BackRowNotificationManager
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
    /** When each friend request or class request last left, by its secret. */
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
            launch { bridge.run() }
        }
    }

    override fun stopSync() {
        syncedUserId = null
        syncJob?.cancel()
    }

    // region Sending

    override suspend fun sendDirect(peerId: String, content: String, type: MessageType) {
        val localUser = userRepository.getLocalUser() ?: return
        val receiverId = userRepository.findPeer(peerId)?.id ?: peerId
        userRepository.markContact(receiverId)
        deliver(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                senderId = localUser.id,
                receiverId = receiverId,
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
            greetEveryone()
            sendAround()
        }

    override suspend fun removePerson(peerId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val peer = userRepository.findPeer(peerId) ?: return
        userRepository.removePeer(peer.id, groupRepository.getSharedGroups(localUserId, peer.id).isNotEmpty())
        mediaStorage.delete(messageDao.deleteDirectConversation(localUserId, peer.id))
        messageDao.cleanOutbox()
        statusRepository.removeFrom(peer.id)
        notificationManager.dismiss(peer.id)
    }

    override suspend fun setBlocked(peerId: String, blocked: Boolean) {
        val peer = userRepository.findPeer(peerId) ?: return
        userRepository.setBlocked(peer.id, blocked)
        if (!blocked) {
            greetEveryone()
            return
        }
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
        for (join in classRequests(requestsRelayed, RELAY_AGAIN_MS)) {
            if (!internetRelay.send(join.hostKey ?: continue, classRequest(join.code) ?: continue)) continue
            requestsRelayed[join.code] = System.currentTimeMillis()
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
        for (join in classRequests(requestsBridged, MessageBridge.CARRY_MS)) {
            bridge.post(join.hostKey ?: continue, classRequest(join.code) ?: continue)
            requestsBridged[join.code] = System.currentTimeMillis()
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
        val localUser = userRepository.getLocalUser() ?: return null
        // In a class everyone has the list already, and with so many people it would weigh down each text.
        val listed = if (group?.classCode != null) emptyList() else memberIds
        val payload = P2pPayloadEnvelope(
            kind = if (group != null) P2pPayloadKind.GROUP_MESSAGE else P2pPayloadKind.DIRECT_MESSAGE,
            messageId = message.id,
            senderId = message.senderId,
            receiverId = message.receiverId,
            groupId = group?.id,
            groupName = group?.name,
            memberIds = listed,
            introductions = introductionsFor(listed),
            // Lets members in who haven't heard of us yet, because we joined through someone else.
            classProof = group?.classCode?.let { ClassCode.proof(it, localUser.id, internetRelay.publicKey) },
            relayKey = internetRelay.publicKey.takeIf { group?.classCode != null },
            content = message.content,
            displayName = localUser.name,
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
            ?.let { Introduction(it.id, it.name, internetRelay.publicKey) }
        return (others + listOfNotNull(me)).take(MAX_INTRODUCTIONS)
    }

    private suspend fun hasWaitingMessages(endpointId: String): Boolean =
        messageDao.isAnythingWaitingFor(listOfNotNull(endpointId, userRepository.findPeer(endpointId)?.id))

    /** Sends everything stored for this person. What doesn't get through stays stored. */
    private suspend fun sendWaiting(endpointId: String) {
        if (!hasWaitingMessages(endpointId) || !ensureConnected(endpointId)) return
        // We chose to write to them, so they may know who we are.
        introduceOurselves(endpointId)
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
                // People who keep to themselves stay out of sight, unless they turn out to know us.
                val profile = DiscoveryProfileCodec.decode(name)
                if (profile?.userId == null) return@forEach
                userRepository.reconcilePeerIdentity(
                    endpointId = endpointId,
                    stableId = profile.userId,
                    name = profile.name,
                    about = profile.about.orEmpty()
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
                    bridge.wake()
                    handshake.onConnected(event)
                    scope.launch { greet(localUserId, event.endpointId) }
                    scope.launch { sendWaiting(event.endpointId) }
                }
                is P2pEvent.MessageReceived -> handlePayload(localUserId, event)
                is P2pEvent.FileReceived -> handleFile(localUserId, event)
            }
        }.onFailure { P2pTraceLogger.warn("p2p_event_failed", "event=${event::class.simpleName}", it) }
    }

    /**
     * Shows a link which secrets we have, and once the other side has shown one of them too, who we are.
     * Called again whenever either side has something new to show.
     */
    private suspend fun greet(localUserId: String, endpointId: String) {
        handshake.prove(endpointId)
        val isKnown = handshake.isKnown(endpointId)
        if (isKnown || userRepository.getLocalUser()?.shareProfileDuringDiscovery == true) introduceOurselves(endpointId)
        if (!isKnown) return
        for (join in groupRepository.getJoins()) {
            if (!handshake.hasProvenCode(endpointId, join.code)) continue
            p2pConnectionManager.sendMessage(endpointId, classRequest(join.code) ?: continue)
        }
        val peer = userRepository.findPeer(endpointId)
        if (peer != null && !peer.isBlocked) catchUp(localUserId, peer.id, endpointId)
    }

    /** People already in range may recognise a secret we have only just got. */
    private fun greetEveryone() {
        scope.launch {
            val localUserId = userRepository.getLocalUser()?.id ?: return@launch
            p2pConnectionManager.connectionState.value.connectedPeerIds.forEach { greet(localUserId, it) }
        }
    }

    private suspend fun introduceOurselves(endpointId: String) {
        val localUser = userRepository.getLocalUser() ?: return
        handshake.introduceOnce(endpointId) {
            p2pConnectionManager.sendMessage(
                endpointId,
                P2pPayloadCodec.encode(
                    P2pPayloadEnvelope(
                        kind = P2pPayloadKind.PROFILE_SHARE,
                        messageId = "profile-${localUser.id}",
                        senderId = localUser.id,
                        displayName = localUser.name,
                        about = localUser.about,
                        relayKey = internetRelay.publicKey
                    )
                )
            )
        }
    }

    private suspend fun handlePayload(localUserId: String, event: P2pEvent.MessageReceived) {
        val payload = P2pPayloadCodec.decode(event.message) ?: return
        // These two don't say who is on the other end of the link.
        if (payload.kind == P2pPayloadKind.PROOF) {
            handshake.onProofs(event.endpointId, payload.content.orEmpty())
            scope.launch { if (handshake.isKnown(event.endpointId)) greet(localUserId, event.endpointId) }
            return
        }
        if (payload.kind == P2pPayloadKind.BRIDGE) {
            bridge.accept(event.endpointId, payload) { senderKey, body, isDirect ->
                handleRemote(localUserId, senderKey, body, TransportType.BRIDGE, isDirect)
            }
            return
        }
        if (payload.senderId.isBlank() || payload.senderId == localUserId) return
        val isBlocked = userRepository.isBlocked(payload.senderId, payload.relayKey)
        if (isBlocked && payload.kind !in FROM_BLOCKED) return
        val admittedTo = admit(localUserId, payload, payload.relayKey)

        when (payload.kind) {
            P2pPayloadKind.DIRECT_MESSAGE, P2pPayloadKind.GROUP_MESSAGE -> {
                identify(event.endpointId, payload)
                val content = payload.content.orEmpty()
                if (content.startsWith("data:") && payload.messageType != MessageType.TEXT) {
                    acceptFile(localUserId, payload, mediaStorage.importInline(content)?.toString().orEmpty())
                } else {
                    acceptMessage(localUserId, payload, content)
                }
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
                    // Now that we have their key, we may have something to show them.
                    scope.launch { handshake.prove(event.endpointId) }
                }
            }

            P2pPayloadKind.GROUP_SYNC -> {
                // Nearby anyone can claim to be a classmate, so changes to a class need proof.
                val code = payload.groupId?.let { groupRepository.getGroup(it) }?.classCode
                val sender = userRepository.findPeer(payload.senderId)
                if (code == null || sender != null && isMemberFor(event.endpointId, sender, code)) handleGroupSync(payload)
            }
            // People on a direct link already know each other. These always come sealed.
            P2pPayloadKind.FRIEND_REQUEST, P2pPayloadKind.FRIEND_ACCEPT -> Unit
            P2pPayloadKind.CLASS_JOIN -> if (admittedTo != null) {
                identify(event.endpointId, payload)
                welcome(localUserId, admittedTo, payload, TransportType.P2P)
            }
            P2pPayloadKind.CLASS_LEAVE -> {
                val key = userRepository.findPeer(payload.senderId)?.relayKey
                if (key != null && handshake.hasProvenKey(event.endpointId, key)) handleClassLeave(payload)
            }
            P2pPayloadKind.PROOF, P2pPayloadKind.BRIDGE -> Unit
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
        transport: TransportType,
        isDirect: Boolean = false
    ) {
        val payload = P2pPayloadCodec.decode(body) ?: return
        if (payload.kind !in FROM_BLOCKED && userRepository.isBlocked(payload.senderId, senderKey)) return
        if (payload.kind == P2pPayloadKind.GROUP_SYNC && payload.classCode != null &&
            groupRepository.getJoins().any { it.code == payload.classCode }
        ) {
            // Whoever answers our request to join is in the class, so they are no stranger.
            val name = payload.introductions.find { it.id == payload.senderId }?.name.orEmpty()
            userRepository.introduce(listOf(Introduction(payload.senderId, name, senderKey)))
        }
        val admittedTo = admit(localUserId, payload, senderKey)
        var sender = userRepository.findPeer(payload.senderId)
        val wantsIn = payload.kind == P2pPayloadKind.FRIEND_REQUEST || sender?.relayKey == null
        if (wantsIn && payload.invite == identity.invite.value) {
            val isNew = userRepository.acceptFriend(payload.senderId, payload.displayName.orEmpty(), senderKey)
            sender = userRepository.findPeer(payload.senderId)
            if (isNew && sender != null) {
                _newFriends.tryEmit(sender)
                greetEveryone()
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
                    acceptMessage(localUserId, payload, payload.content.orEmpty(), transport, isDirect)
                }
            P2pPayloadKind.DELIVERY_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.DELIVERED)
            P2pPayloadKind.READ_ACK -> handleReceipt(localUserId, payload, DeliveryStatus.READ)
            P2pPayloadKind.GROUP_SYNC -> handleGroupSync(payload)
            P2pPayloadKind.CLASS_JOIN -> admittedTo?.let { welcome(localUserId, it, payload, transport) }
            P2pPayloadKind.CLASS_LEAVE -> handleClassLeave(payload)
            // Identity is only accepted in person, and files and statuses only travel directly.
            P2pPayloadKind.PROFILE_SHARE, P2pPayloadKind.DIRECT_MEDIA_FILE_META, P2pPayloadKind.STATUS,
            P2pPayloadKind.BRIDGE, P2pPayloadKind.PROOF -> Unit
        }
    }

    private suspend fun handleFile(localUserId: String, event: P2pEvent.FileReceived) {
        val payload = expectedFiles.remove(fileKey(event.endpointId, event.token)) ?: return
        val uri = mediaStorage.importReceived(event.fileUri, payload.fileName) ?: return
        identify(event.endpointId, payload)
        acceptFile(localUserId, payload, uri.toString())
    }

    /** A file that comes again, or isn't for us, is not kept. */
    private suspend fun acceptFile(localUserId: String, payload: P2pPayloadEnvelope, content: String) {
        acceptMessage(localUserId, payload, content)
        if (messageDao.getMessage(payload.messageId)?.content != content) mediaStorage.delete(listOf(content))
    }

    private fun fileKey(endpointId: String, token: String) = "$endpointId/$token"

    private suspend fun identify(endpointId: String, payload: P2pPayloadEnvelope): User? =
        userRepository.reconcilePeerIdentity(
            endpointId = endpointId,
            stableId = payload.senderId,
            name = payload.displayName.orEmpty(),
            about = payload.about.orEmpty()
        )

    private suspend fun acceptMessage(
        localUserId: String,
        payload: P2pPayloadEnvelope,
        content: String,
        transport: TransportType = TransportType.P2P,
        isDirect: Boolean = false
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
                transportType = if (isDirect) TransportType.P2P else transport,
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
            if (localUserId !in members && payload.classProof != null) sayWeLeft(localUserId, groupId, payload.senderId)
            return localUserId in members && payload.senderId in members
        }
        // Nobody is added to a class by others.
        if (payload.classProof != null) {
            sayWeLeft(localUserId, groupId, payload.senderId)
            return false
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
        val link = peer.endpointId?.takeIf {
            it in p2pConnectionManager.connectionState.value.connectedPeerIds &&
                (payload.classCode == null || isMemberFor(it, peer, payload.classCode))
        }
        if (link != null && p2pConnectionManager.sendMessage(link, body).isSuccess) return
        val key = peer.relayKey ?: return
        if (!internetRelay.send(key, body) || alsoBridge) bridge.post(key, body)
    }

    /** Everything that had to wait until this person was back in range. */
    private fun catchUp(localUserId: String, peerId: String, endpointId: String) {
        scope.launch {
            val groups = groupRepository.getSharedGroups(localUserId, peerId)
            val peer = userRepository.findPeer(peerId)
            groups.forEach {
                // Nearby anyone can claim to be a classmate, and this contains the code and everyone's name.
                if (it.classCode != null && (peer == null || !isMemberFor(endpointId, peer, it.classCode))) return@forEach
                val sync = groupSync(localUserId, it, groupRepository.getGroupMemberIds(it.id))
                p2pConnectionManager.sendMessage(endpointId, P2pPayloadCodec.encode(sync))
            }
            if (handshake.isIntroduced(endpointId)) statusRepository.shareWith(endpointId)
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
        if (group.classCode != null) return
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
        mediaStorage.delete(messageDao.deleteGroupConversation(groupId))
        groupRepository.deleteGroup(groupId)
        if (group != null) {
            announceGroup(localUserId, group.copy(updatedAt = maxOf(System.currentTimeMillis(), group.updatedAt + 1)), others, recipients = others)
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
        createdBy = group.createdByUserId,
        classCode = group.classCode,
        timestamp = group.updatedAt
    )

    private suspend fun handleGroupSync(payload: P2pPayloadEnvelope) {
        val groupId = payload.groupId ?: return
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val existing = groupRepository.getGroup(groupId)
        if (payload.classCode != null || existing?.classCode != null) {
            handleClassSync(localUserId, groupId, existing, payload)
            return
        }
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
                createdByUserId = existing?.createdByUserId ?: payload.createdBy ?: payload.senderId,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = payload.timestamp
            ),
            payload.memberIds
        )
    }

    // endregion

    // region Classes

    override suspend fun createClass(name: String): String? {
        val localUserId = userRepository.getLocalUser()?.id ?: return null
        val now = System.currentTimeMillis()
        val group = ChatGroup(UUID.randomUUID().toString(), name, localUserId, now, now, ClassCode.create())
        groupRepository.saveGroup(group, listOf(localUserId))
        return group.id
    }

    override suspend fun joinClass(link: ClassLink): String? {
        groupRepository.getClasses().find { it.classCode == link.code }?.let { return it.id }
        // Typing the code after opening the link must not lose whom to ask.
        val earlier = groupRepository.getJoins().find { it.code == link.code && link.hostKey == null }
        groupRepository.saveJoin(earlier ?: ClassJoin(link.code, link.name, link.hostId, link.hostKey))
        requestsRelayed.remove(link.code)
        requestsBridged.remove(link.code)
        greetEveryone()
        sendAround()
        return null
    }

    override suspend fun renewClassCode(groupId: String) = changeClass(groupId, removed = null)

    override suspend fun removeFromClass(groupId: String, memberId: String) = changeClass(groupId, memberId)

    /** Always with a new code, because someone who was removed still has the old one. */
    private suspend fun changeClass(groupId: String, removed: String?) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val old = groupRepository.getGroup(groupId)?.takeIf { it.classCode != null } ?: return
        val previous = groupRepository.getGroupMemberIds(groupId)
        if (!old.isRunBy(localUserId, previous) || removed == localUserId) return
        val group = old.copy(classCode = ClassCode.create(), updatedAt = maxOf(System.currentTimeMillis(), old.updatedAt + 1))
        val members = previous - setOfNotNull(removed)
        groupRepository.saveGroup(group, members)
        if (removed != null) {
            // They are told that they are out, but not the new code or who is left.
            val goodbye = groupSync(localUserId, group, emptyList()).copy(classCode = null)
            scope.launch { sendByAnyRoute(removed, goodbye) }
        }
        announceGroup(localUserId, group, members, recipients = members)
    }

    /** Requests that are due, for classes whose link said whom to ask. */
    private suspend fun classRequests(sentAt: Map<String, Long>, againAfterMs: Long): List<ClassJoin> =
        groupRepository.getJoins().filter {
            it.hostKey != null && (sentAt[it.code] ?: 0L) <= System.currentTimeMillis() - againAfterMs
        }

    private suspend fun classRequest(code: String): String? =
        userRepository.getLocalUser()?.let { P2pPayloadCodec.encode(classEntry(it, code, groupId = null)) }

    /** With a [groupId] it only tells a member that we are in. Without, it asks them for the class. */
    private fun classEntry(localUser: User, code: String, groupId: String?) = P2pPayloadEnvelope(
        kind = P2pPayloadKind.CLASS_JOIN,
        messageId = "join",
        senderId = localUser.id,
        groupId = groupId,
        displayName = localUser.name,
        relayKey = internetRelay.publicKey,
        classProof = ClassCode.proof(code, localUser.id, internetRelay.publicKey)
    )

    /** Makes the sender a member if they have shown that they have the code. Null if they haven't. */
    private suspend fun admit(localUserId: String, payload: P2pPayloadEnvelope, senderKey: String?): ChatGroup? {
        if (payload.classProof == null || senderKey == null) return null
        val group = groupRepository.getClasses().find {
            (payload.groupId == null || payload.groupId == it.id) &&
                payload.classProof == ClassCode.proof(it.classCode ?: return@find false, payload.senderId, senderKey)
        } ?: return null
        val members = groupRepository.getGroupMemberIds(group.id)
        if (payload.senderId in members) return group
        if (members.size >= ClassCode.MAX_MEMBERS || !isPermanentId(payload.senderId)) return null
        userRepository.introduce(listOf(Introduction(payload.senderId, payload.displayName.orEmpty(), senderKey)))
        // Someone with the code could still claim to be a person we know.
        if (userRepository.findPeer(payload.senderId)?.relayKey != senderKey) return null
        groupRepository.addMembers(group.id, listOf(payload.senderId))
        return group
    }

    /** Sends the class to someone who asked for it. */
    private suspend fun welcome(
        localUserId: String,
        group: ChatGroup,
        request: P2pPayloadEnvelope,
        arrivedBy: TransportType
    ) {
        if (request.groupId != null) return
        val sync = groupSync(localUserId, group, groupRepository.getGroupMemberIds(group.id))
        scope.launch { sendByAnyRoute(request.senderId, sync, alsoBridge = arrivedBy == TransportType.BRIDGE) }
    }

    /** True if this link has shown that it is [peer], or that it has the code. */
    private fun isMemberFor(endpointId: String, peer: User, code: String): Boolean =
        handshake.hasProvenCode(endpointId, code) ||
            peer.relayKey?.let { handshake.hasProvenKey(endpointId, it) } == true

    /**
     * People join through different members at the same time, so lists with the same code are merged. Only
     * leaving, removing and a new code make a newer version, which replaces the older one.
     */
    private suspend fun handleClassSync(
        localUserId: String,
        groupId: String,
        existing: ChatGroup?,
        payload: P2pPayloadEnvelope
    ) {
        val code = payload.classCode
        val members = groupRepository.getGroupMemberIds(groupId)
        if (existing == null || localUserId !in members) {
            val join = groupRepository.getJoins().find { it.code == code }
            if (join != null && code != null) enterClass(localUserId, groupId, code, payload)
            else if (existing == null && localUserId in payload.memberIds) {
                sayWeLeft(localUserId, groupId, payload.senderId)
            }
            return
        }
        if (payload.senderId !in members) return
        userRepository.introduce(payload.introductions)
        val isSameCode = code == existing.classCode
        when {
            payload.timestamp < existing.updatedAt -> Unit
            payload.timestamp == existing.updatedAt ->
                if (isSameCode) {
                    val room = ClassCode.MAX_MEMBERS - members.size
                    groupRepository.addMembers(groupId, (payload.memberIds - members.toSet()).take(room.coerceAtLeast(0)))
                }
            else -> groupRepository.saveGroup(
                existing.copy(name = payload.groupName ?: existing.name, updatedAt = payload.timestamp, classCode = code),
                // Removing someone always changes the code. If it is the same, they just don't know us yet.
                if (isSameCode) payload.memberIds + localUserId else payload.memberIds
            )
        }
    }

    /** They still count us in, because word of our leaving was lost or an old list was merged. */
    private suspend fun sayWeLeft(localUserId: String, groupId: String, peerId: String) {
        // It may be a class that is only just letting us in.
        if (groupRepository.getJoins().isNotEmpty()) return
        val payload = P2pPayloadEnvelope(P2pPayloadKind.CLASS_LEAVE, "leave", localUserId, groupId = groupId)
        scope.launch { sendByAnyRoute(peerId, payload) }
    }

    private suspend fun handleClassLeave(payload: P2pPayloadEnvelope) {
        val group = payload.groupId?.let { groupRepository.getGroup(it) }?.takeIf { it.classCode != null } ?: return
        val members = groupRepository.getGroupMemberIds(group.id)
        if (payload.senderId !in members) return
        groupRepository.saveGroup(
            group.copy(updatedAt = maxOf(System.currentTimeMillis(), group.updatedAt + 1)),
            members - payload.senderId
        )
    }

    private suspend fun enterClass(localUserId: String, groupId: String, code: String, payload: P2pPayloadEnvelope) {
        val localUser = userRepository.getLocalUser() ?: return
        userRepository.introduce(payload.introductions)
        val group = ChatGroup(
            id = groupId,
            name = payload.groupName ?: "Class",
            createdByUserId = payload.createdBy ?: payload.senderId,
            updatedAt = payload.timestamp,
            classCode = code
        )
        groupRepository.saveGroup(group, payload.memberIds + payload.senderId + localUserId)
        groupRepository.deleteJoin(code)
        notificationManager.notifyIncoming(groupId, true, group.name, "You're in the class")
        val hello = classEntry(localUser, code, groupId)
        (payload.memberIds - localUserId - payload.senderId).forEach { scope.launch { sendByAnyRoute(it, hello) } }
        greetEveryone()
    }

    // endregion

    override suspend fun deleteDirectConversation(peerId: String) {
        val localUserId = userRepository.getLocalUser()?.id ?: return
        val peer = userRepository.findPeer(peerId)
        mediaStorage.delete(messageDao.deleteDirectConversation(localUserId, peer?.id ?: peerId))
        // Someone in range would be rediscovered at once, and someone with a key can still write to us.
        if (peer != null && peer.endpointId == null && peer.relayKey == null && !peer.isBlocked) userRepository.deletePeer(peer.id)
    }

    private data class SendKey(val endpointId: String, val messageId: String)

    private companion object {
        const val CONNECT_TIMEOUT_MS = 20_000L
        const val IDENTITY_TIMEOUT_MS = 5_000L
        const val RETRY_INTERVAL_MS = 30_000L
        const val RELAY_AGAIN_MS = 12 * 60 * 60 * 1000L
        const val MAX_INTRODUCTIONS = ClassCode.MAX_MEMBERS

        /**
         * What still counts from a blocked person: confirmations of our own texts to a shared group, who
         * they are, and sealed parcels they carry for others.
         */
        val FROM_BLOCKED = setOf(
            P2pPayloadKind.DELIVERY_ACK, P2pPayloadKind.READ_ACK, P2pPayloadKind.PROFILE_SHARE, P2pPayloadKind.BRIDGE
        )
    }
}
