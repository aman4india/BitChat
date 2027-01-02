package com.aman4india.backrow.data.repository

import com.aman4india.backrow.domain.model.DiscoveryProfileCodec
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.P2pPeer
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * Connects to everyone in range at the same time, and reconnects whoever drops out. Each person is
 * handled on their own, so one phone that won't answer doesn't hold up the others.
 */
class AutoConnector(
    private val radio: P2pConnectionManager,
    private val localUserId: String,
    private val hasMessagesFor: suspend (endpointId: String) -> Boolean
) {
    suspend fun run(): Unit = coroutineScope {
        val links = mutableMapOf<String, Job>()
        radio.discoveredPeers.collect { peers ->
            val inRange = peers.map { it.endpointId }.toSet()
            (links.keys - inRange).forEach { links.remove(it)?.cancel() }
            peers.filter { it.endpointId !in links }.forEach { peer ->
                links[peer.endpointId] = launch { stayConnected(peer) }
            }
        }
    }

    private suspend fun stayConnected(peer: P2pPeer) {
        val id = peer.endpointId
        val headStart = headStartFor(peer)
        var pause = 0L
        while (true) {
            radio.connectionState.first { id !in it.connectedPeerIds && id !in it.connectingPeerIds }
            delay(headStart + pause)
            val now = radio.connectionState.value
            if (id in now.connectedPeerIds || id in now.connectingPeerIds) continue
            // Bluetooth has room for only a few links, so the last places go to people we owe a message.
            if (now.connectedPeerIds.size + now.connectingPeerIds.size >= MAX_LINKS && !hasMessagesFor(id)) {
                pause = FULL_PAUSE_MS
                continue
            }
            radio.connect(id)
            withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                radio.connectionState.first { id in it.connectedPeerIds || id !in it.connectingPeerIds }
            }
            val connected = id in radio.connectionState.value.connectedPeerIds
            pause = if (connected) MIN_PAUSE_MS else (pause * 2).coerceIn(MIN_PAUSE_MS, MAX_PAUSE_MS)
        }
    }

    /** Two phones calling each other at the same moment both fail, so one of them waits. */
    private fun headStartFor(peer: P2pPeer): Long {
        val theirId = DiscoveryProfileCodec.decode(peer.endpointName)?.userId
        return when {
            theirId.isNullOrBlank() -> Random.nextLong(SECOND_CALLER_MS / 3, SECOND_CALLER_MS)
            localUserId < theirId -> 0
            else -> SECOND_CALLER_MS
        }
    }

    companion object {
        const val MAX_LINKS = 7
        private const val SECOND_CALLER_MS = 3_000L
        private const val CONNECT_TIMEOUT_MS = 30_000L
        private const val MIN_PAUSE_MS = 2_000L
        private const val MAX_PAUSE_MS = 60_000L
        private const val FULL_PAUSE_MS = 10_000L
    }
}
