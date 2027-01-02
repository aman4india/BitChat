package com.aman4india.backrow.domain.repository

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

data class P2pPeer(
    val endpointId: String,
    val endpointName: String
)

/**
 * Advertising, discovery and each link run independently of one another, so a problem with one of
 * them ([error]) never hides the links that are still up.
 */
data class P2pConnectionState(
    val isAdvertising: Boolean = false,
    val isDiscovering: Boolean = false,
    val connectedPeerIds: Set<String> = emptySet(),
    val connectingPeerIds: Set<String> = emptySet(),
    val error: String? = null
)

sealed interface P2pEvent {
    /**
     * [token] is a secret that only the two ends of this link have, and [isIncoming] is true for exactly
     * one of them.
     */
    data class Connected(val endpointId: String, val token: String?, val isIncoming: Boolean) : P2pEvent
    data class MessageReceived(val endpointId: String, val message: String) : P2pEvent
    data class FileReceived(val endpointId: String, val token: String, val fileUri: Uri) : P2pEvent
}

interface P2pConnectionManager {
    val connectionState: StateFlow<P2pConnectionState>
    val discoveredPeers: StateFlow<List<P2pPeer>>
    val events: Flow<P2pEvent>

    /** Makes this device visible as [localEndpointName], replacing any earlier name. */
    fun startAdvertising(localEndpointName: String)
    fun startDiscovery()
    fun connect(endpointId: String)
    suspend fun sendMessage(endpointId: String, message: String): Result<Unit>

    /**
     * Sends [file], preceded by the message [describe] builds from the transfer's token. The
     * receiver gets the same token with the file, which ties the two together.
     */
    suspend fun sendFile(endpointId: String, file: File, describe: (token: String) -> String): Result<Unit>
    fun stopAll()
}
