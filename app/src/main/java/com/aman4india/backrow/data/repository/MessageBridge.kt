package com.aman4india.backrow.data.repository

import com.aman4india.backrow.data.local.CarriedMessageDao
import com.aman4india.backrow.data.local.MessageDao
import com.aman4india.backrow.data.local.SeenRelayEventDao
import com.aman4india.backrow.data.nostr.GiftWrap
import com.aman4india.backrow.data.nostr.IdentityStore
import com.aman4india.backrow.data.nostr.NostrEvent
import com.aman4india.backrow.data.nostr.isPublicKey
import com.aman4india.backrow.domain.model.CarriedMessage
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.P2pPayloadCodec
import com.aman4india.backrow.domain.model.P2pPayloadEnvelope
import com.aman4india.backrow.domain.model.P2pPayloadKind
import com.aman4india.backrow.domain.model.SeenRelayEvent
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.UserRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reaches people out of range through the phones in between. Every phone keeps the messages it is
 * handed for a while and offers them to whoever it meets, until one of them is the recipient.
 * Carriers see who a message is for, but can't read it.
 */
@Singleton
class MessageBridge @Inject constructor(
    private val carriedDao: CarriedMessageDao,
    private val seenEvents: SeenRelayEventDao,
    private val messageDao: MessageDao,
    private val userRepository: UserRepository,
    private val p2pConnectionManager: P2pConnectionManager,
    private val identity: IdentityStore
) {
    private data class Handover(val endpointId: String, val eventId: String)

    private val requests = Channel<Unit>(Channel.CONFLATED)

    /** What each link has already been given, or gave us. */
    private val handedOver: MutableSet<Handover> = ConcurrentHashMap.newKeySet()

    suspend fun run() {
        for (request in requests) runCatching { passOn() }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
        }
    }

    fun wake() {
        requests.trySend(Unit)
    }

    /** A new link may have missed whatever was sent over the last one. */
    fun onConnected(endpointId: String) {
        handedOver.removeIf { it.endpointId == endpointId }
    }

    /** Seals [body] and leaves it to be carried. [messageId] is the chat message in it, if any. */
    suspend fun post(recipientKey: String, body: String, messageId: String? = null) {
        val event = GiftWrap.wrap(body, identity.keys, recipientKey)
        val now = System.currentTimeMillis()
        carriedDao.insertIfNew(
            CarriedMessage(event.id, recipientKey, event.toJson().toString(), 0, now + CARRY_MS, now, messageId)
        )
        wake()
    }

    /**
     * Takes a message from a neighbour. [onMessage] is called if it turns out to be for us. Its isDirect is
     * true if the neighbour wrote it and didn't know yet that this link leads to us.
     */
    suspend fun accept(
        endpointId: String,
        payload: P2pPayloadEnvelope,
        onMessage: suspend (senderKey: String, body: String, isDirect: Boolean) -> Unit
    ) {
        val text = payload.content?.takeIf { it.length <= MAX_EVENT_CHARS } ?: return
        val now = System.currentTimeMillis()
        // A neighbour can't make us keep something longer than we would keep our own.
        val expiresAt = minOf(payload.expiresAt, now + CARRY_MS)
        val hops = payload.hops + 1
        if (payload.hops < 0 || expiresAt <= now) return
        val event = NostrEvent.fromJson(JSONObject(text))
        if (event.kind != GiftWrap.KIND_WRAP || !event.isAuthentic()) return
        val recipientKey = event.tags.firstOrNull { it.size >= 2 && it[0] == "p" }?.get(1) ?: return
        handedOver += Handover(endpointId, event.id)

        if (recipientKey == identity.keys.publicHex) {
            if (seenEvents.contains(event.id)) return
            GiftWrap.open(event, identity.keys)?.let { onMessage(it.senderKey, it.content, payload.hops == 0) }
            seenEvents.insert(SeenRelayEvent(event.id, now))
        } else if (hops <= MAX_CARRIERS && isPublicKey(recipientKey)) {
            val message = CarriedMessage(event.id, recipientKey, event.toJson().toString(), hops, expiresAt, now)
            if (carriedDao.insertIfNew(message) == -1L) carriedDao.shortenRoute(event.id, hops)
            carriedDao.trimForeign(MAX_CARRIED)
            wake()
        }
    }

    private suspend fun passOn() {
        carriedDao.deleteFinished(System.currentTimeMillis())
        val messages = carriedDao.getAll()
        if (messages.isEmpty()) return
        val peers = userRepository.getPeers().first()
        for (message in messages) {
            val connected = p2pConnectionManager.connectionState.value.connectedPeerIds
            val recipient = peers.filter { it.endpointId in connected && it.relayKey == message.recipientKey }.mapNotNull { it.endpointId }
            val receivers = when {
                // Our own chat messages go to a connected recipient directly, not through here.
                recipient.isNotEmpty() -> if (message.messageId == null) recipient else emptyList()
                // Also phones that haven't said who they are. One of them may be the recipient.
                message.hops < MAX_CARRIERS -> connected
                else -> emptyList()
            }
            for (receiver in receivers) {
                val handover = Handover(receiver, message.eventId)
                if (!handedOver.add(handover)) continue
                val payload = P2pPayloadEnvelope(
                    kind = P2pPayloadKind.BRIDGE,
                    messageId = message.eventId,
                    senderId = "",
                    content = message.event,
                    hops = message.hops,
                    expiresAt = message.expiresAt
                )
                if (p2pConnectionManager.sendMessage(handover.endpointId, P2pPayloadCodec.encode(payload)).isFailure) {
                    handedOver -= handover
                } else {
                    message.messageId?.let { messageDao.advanceStatus(it, DeliveryStatus.SENT) }
                }
            }
        }
    }

    companion object {
        /** The most phones a message may pass through between the sender and the recipient. */
        const val MAX_CARRIERS = 3
        const val CARRY_MS = 24 * 60 * 60 * 1000L
        private const val MAX_CARRIED = 200
        private const val MAX_EVENT_CHARS = 100_000
    }
}
