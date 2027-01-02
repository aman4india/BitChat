package com.aman4india.backrow.data.repository

import com.aman4india.backrow.data.nostr.IdentityStore
import com.aman4india.backrow.data.nostr.Nip44
import com.aman4india.backrow.data.nostr.hexToBytes
import com.aman4india.backrow.domain.model.ClassCode
import com.aman4india.backrow.domain.model.P2pPayloadCodec
import com.aman4india.backrow.domain.model.P2pPayloadEnvelope
import com.aman4india.backrow.domain.model.P2pPayloadKind
import com.aman4india.backrow.domain.model.hmac
import com.aman4india.backrow.domain.repository.GroupRepository
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.P2pEvent
import com.aman4india.backrow.domain.repository.UserRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lets classmates and friends recognise each other on a new link while strangers learn nothing.
 *
 * Both phones send a proof for every secret they have: the codes of their classes, and the key they share
 * with each person they know. Only a phone with the same secret can tell what a proof stands for. Proofs
 * are tied to the link's own token, so they are worthless when copied to another link.
 */
@Singleton
class Handshake @Inject constructor(
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    private val identity: IdentityStore,
    private val radio: P2pConnectionManager
) {
    private class Link(val token: String?, val isIncoming: Boolean) {
        val shown: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val received: MutableSet<String> = ConcurrentHashMap.newKeySet()

        @Volatile
        var isIntroduced = false

        /** Says which side it comes from, or a stranger could answer with our own proof. */
        fun proof(secret: ByteArray, ours: Boolean): String? =
            token?.let { hmac(secret, "link $it ${if (isIncoming == ours) "incoming" else "outgoing"}") }
    }

    private val links = ConcurrentHashMap<String, Link>()

    fun onConnected(event: P2pEvent.Connected) {
        links[event.endpointId] = Link(event.token, event.isIncoming)
    }

    /** Sends the proofs this link hasn't seen yet. */
    suspend fun prove(endpointId: String) {
        val link = links[endpointId] ?: return
        val proofs = secrets().mapNotNull { link.proof(it, ours = true) }.filter(link.shown::add)
        if (proofs.isEmpty()) return
        // Sorted, so the order says nothing about what each one is for.
        val payload = P2pPayloadEnvelope(P2pPayloadKind.PROOF, "proof", senderId = "", content = proofs.sorted().joinToString(","))
        radio.sendMessage(endpointId, P2pPayloadCodec.encode(payload)).onFailure { link.shown -= proofs.toSet() }
    }

    fun onProofs(endpointId: String, content: String) {
        val link = links[endpointId] ?: return
        content.split(',').take(MAX_PROOFS - link.received.size).forEach { link.received += it }
    }

    /** True if the other phone is in one of our classes, or belongs to someone we know. */
    suspend fun isKnown(endpointId: String): Boolean {
        val link = links[endpointId]?.takeIf { it.received.isNotEmpty() } ?: return false
        return secrets().any { link.hasProven(it) }
    }

    fun hasProvenCode(endpointId: String, code: String): Boolean =
        links[endpointId]?.let { it.received.isNotEmpty() && it.hasProven(ClassCode.key(code)) } ?: false

    fun hasProvenKey(endpointId: String, relayKey: String): Boolean =
        links[endpointId]?.let { it.received.isNotEmpty() && it.hasProven(sharedKey(relayKey)) } ?: false

    /** Runs [send] unless we already told this link who we are. */
    suspend fun introduceOnce(endpointId: String, send: suspend () -> Result<Unit>) {
        val link = links[endpointId] ?: return
        synchronized(link) {
            if (link.isIntroduced) return
            link.isIntroduced = true
        }
        send().onFailure { link.isIntroduced = false }
    }

    fun isIntroduced(endpointId: String): Boolean = links[endpointId]?.isIntroduced == true

    private fun Link.hasProven(secret: ByteArray) = proof(secret, ours = false) in received

    private suspend fun secrets(): List<ByteArray> {
        val codes = groupRepository.getClasses().mapNotNull { it.classCode } + groupRepository.getJoins().map { it.code }
        return codes.distinct().map(ClassCode::key) + userRepository.getKnownKeys().map(::sharedKey)
    }

    private fun sharedKey(relayKey: String) = Nip44.conversationKey(identity.keys.privateKey, relayKey.hexToBytes())

    private companion object {
        const val MAX_PROOFS = 2_000
    }
}
