package com.aman4india.bitchat.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class P2pPeer(
    val endpointId: String,
    val endpointName: String
)

sealed interface P2pConnectionState {
    data object Idle : P2pConnectionState
    data object Advertising : P2pConnectionState
    data object Discovering : P2pConnectionState
    data class Active(val connectedPeerIds: Set<String>) : P2pConnectionState
    data class Error(val reason: String) : P2pConnectionState
}

sealed interface P2pEvent {
    data class PeerFound(val peer: P2pPeer) : P2pEvent
    data class PeerLost(val endpointId: String) : P2pEvent
    data class Connected(val endpointId: String) : P2pEvent
    data class Disconnected(val endpointId: String) : P2pEvent
    data class MessageReceived(val endpointId: String, val message: String) : P2pEvent
    data class FileReceived(val endpointId: String, val token: String, val fileUri: String) : P2pEvent
}

interface P2pConnectionManager {
    val connectionState: StateFlow<P2pConnectionState>
    val discoveredPeers: StateFlow<List<P2pPeer>>
    val events: Flow<P2pEvent>

    fun startAdvertising(localEndpointName: String)
    fun startDiscovery()
    fun connect(endpointId: String)
    suspend fun sendMessage(endpointId: String, message: String): Result<Unit>
    suspend fun sendFile(endpointId: String, fileUri: String, token: String): Result<Unit>
    suspend fun broadcastMessage(message: String): Result<Unit>
    fun disconnect(endpointId: String)
    fun stopAll()
}

