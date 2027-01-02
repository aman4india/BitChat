package com.aman4india.backrow.data.repository

import android.content.Context
import com.aman4india.backrow.core.logging.P2pTraceLogger
import com.aman4india.backrow.data.nostr.toHex
import com.aman4india.backrow.core.permissions.NearbyPermissions
import com.aman4india.backrow.domain.repository.P2pConnectionManager
import com.aman4india.backrow.domain.repository.P2pConnectionState
import com.aman4india.backrow.domain.repository.P2pEvent
import com.aman4india.backrow.domain.repository.P2pPeer
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NearbyP2pConnectionManager @Inject constructor(
    @ApplicationContext private val context: Context
) : P2pConnectionManager {

    private val serviceId = context.packageName
    private val strategy = Strategy.P2P_CLUSTER

    // Nearby calls back on the main thread while messages are sent from background threads.
    private val outgoing = ConcurrentHashMap<Long, OutgoingPayload>()
    private val incomingFiles = ConcurrentHashMap<Long, Payload>()

    /** How each link was set up, from the moment it is offered until it is accepted. */
    private val offeredLinks = ConcurrentHashMap<String, ConnectionInfo>()

    private val _connectionState = MutableStateFlow(P2pConnectionState())
    override val connectionState: StateFlow<P2pConnectionState> = _connectionState.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<P2pPeer>>(emptyList())
    override val discoveredPeers: StateFlow<List<P2pPeer>> = _discoveredPeers.asStateFlow()

    private val _events = MutableSharedFlow<P2pEvent>(extraBufferCapacity = 256)
    override val events: Flow<P2pEvent> = _events.asSharedFlow()

    private var localEndpointName: String = "BackRow"

    override fun startAdvertising(localEndpointName: String) {
        this.localEndpointName = localEndpointName
        val client = clientOrReport("start_advertising") ?: return
        runCatching {
            client.stopAdvertising()
            client.startAdvertising(
                localEndpointName,
                serviceId,
                connectionLifecycleCallback,
                AdvertisingOptions.Builder().setStrategy(strategy).build()
            )
                .addOnSuccessListener { _connectionState.update { it.copy(isAdvertising = true, error = null) } }
                .addOnFailureListener { error ->
                    if (error.statusCode() != ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING) {
                        _connectionState.update { it.copy(isAdvertising = false) }
                        reportError("Other phones can't see you", "start_advertising_failed", error)
                    }
                }
        }.onFailure { reportError("Other phones can't see you", "start_advertising_exception", it) }
    }

    override fun startDiscovery() {
        val client = clientOrReport("start_discovery") ?: return
        runCatching {
            client.startDiscovery(
                serviceId,
                endpointDiscoveryCallback,
                DiscoveryOptions.Builder().setStrategy(strategy).build()
            )
                .addOnSuccessListener { _connectionState.update { it.copy(isDiscovering = true, error = null) } }
                .addOnFailureListener { error ->
                    if (error.statusCode() == ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING) {
                        _connectionState.update { it.copy(isDiscovering = true) }
                    } else {
                        _connectionState.update { it.copy(isDiscovering = false) }
                        reportError("Can't look for people nearby", "start_discovery_failed", error)
                    }
                }
        }.onFailure { reportError("Can't look for people nearby", "start_discovery_exception", it) }
    }

    override fun connect(endpointId: String) {
        val state = _connectionState.value
        if (endpointId.isBlank() || endpointId in state.connectedPeerIds || endpointId in state.connectingPeerIds) return
        val client = clientOrReport("connect") ?: return
        _connectionState.update { it.copy(connectingPeerIds = it.connectingPeerIds + endpointId) }
        runCatching {
            client.requestConnection(localEndpointName, endpointId, connectionLifecycleCallback)
                .addOnFailureListener { error ->
                    // The other side may have asked first, in which case the link is already on its way.
                    P2pTraceLogger.warn("connect_failed", "endpointId=$endpointId", error)
                    if (error.statusCode() == ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) {
                        markConnected(endpointId)
                    } else {
                        _connectionState.update { it.copy(connectingPeerIds = it.connectingPeerIds - endpointId) }
                    }
                }
        }.onFailure { error ->
            _connectionState.update { it.copy(connectingPeerIds = it.connectingPeerIds - endpointId) }
            P2pTraceLogger.warn("connect_exception", "endpointId=$endpointId", error)
        }
    }

    override suspend fun sendMessage(endpointId: String, message: String): Result<Unit> {
        val bytes = message.toByteArray(Charsets.UTF_8)
        if (bytes.size > ConnectionsClient.MAX_BYTES_DATA_SIZE) {
            return Result.failure(IllegalArgumentException("Message is too long to send"))
        }
        return sendPayload(endpointId, Payload.fromBytes(bytes))
    }

    override suspend fun sendFile(
        endpointId: String,
        file: File,
        describe: (token: String) -> String
    ): Result<Unit> {
        val payload = runCatching { Payload.fromFile(file) }.getOrElse { return Result.failure(it) }
        // A payload keeps its id on the other device, which makes it a reliable token.
        val described = sendMessage(endpointId, describe(payload.id.toString()))
        if (described.isFailure) return described
        return sendPayload(endpointId, payload)
    }

    override fun stopAll() {
        runCatching {
            Nearby.getConnectionsClient(context).apply {
                stopAdvertising()
                stopDiscovery()
                stopAllEndpoints()
            }
        }.onFailure { P2pTraceLogger.warn("stop_all_exception", "", it) }
        outgoing.values.forEach { it.result.complete(Result.failure(IllegalStateException("Stopped"))) }
        outgoing.clear()
        incomingFiles.clear()
        _discoveredPeers.value = emptyList()
        _connectionState.value = P2pConnectionState()
    }

    private fun markConnected(endpointId: String) {
        _connectionState.update {
            it.copy(
                connectedPeerIds = it.connectedPeerIds + endpointId,
                connectingPeerIds = it.connectingPeerIds - endpointId,
                error = null
            )
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            _discoveredPeers.update { peers ->
                peers.filterNot { it.endpointId == endpointId } + P2pPeer(endpointId, info.endpointName)
            }
        }

        override fun onEndpointLost(endpointId: String) {
            _discoveredPeers.update { peers -> peers.filterNot { it.endpointId == endpointId } }
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            val client = clientOrReport("accept_connection") ?: return
            offeredLinks[endpointId] = connectionInfo
            _connectionState.update { it.copy(connectingPeerIds = it.connectingPeerIds + endpointId) }
            runCatching {
                client.acceptConnection(endpointId, payloadCallback).addOnFailureListener { error ->
                    P2pTraceLogger.warn("accept_connection_failed", "endpointId=$endpointId", error)
                    _connectionState.update { it.copy(connectingPeerIds = it.connectingPeerIds - endpointId) }
                }
            }.onFailure { P2pTraceLogger.warn("accept_connection_exception", "endpointId=$endpointId", it) }
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            val link = offeredLinks.remove(endpointId)
            if (resolution.status.isSuccess) {
                markConnected(endpointId)
                val token = link?.rawAuthenticationToken?.takeIf { it.isNotEmpty() }?.toHex()
                _events.tryEmit(P2pEvent.Connected(endpointId, token, link?.isIncomingConnection == true))
            } else {
                P2pTraceLogger.warn("connection_rejected", "endpointId=$endpointId status=${resolution.status}")
                _connectionState.update { it.copy(connectingPeerIds = it.connectingPeerIds - endpointId) }
            }
        }

        override fun onDisconnected(endpointId: String) {
            _connectionState.update {
                it.copy(
                    connectedPeerIds = it.connectedPeerIds - endpointId,
                    connectingPeerIds = it.connectingPeerIds - endpointId
                )
            }
            outgoing.values.filter { it.endpointId == endpointId }.forEach {
                it.result.complete(Result.failure(IllegalStateException("Peer disconnected")))
            }
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes()
            if (bytes != null) {
                _events.tryEmit(P2pEvent.MessageReceived(endpointId, bytes.toString(Charsets.UTF_8)))
            } else if (payload.type == Payload.Type.FILE) {
                incomingFiles[payload.id] = payload
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            outgoing[update.payloadId]?.let { sending ->
                sending.lastProgressAt = System.currentTimeMillis()
                when (update.status) {
                    PayloadTransferUpdate.Status.SUCCESS -> sending.result.complete(Result.success(Unit))
                    PayloadTransferUpdate.Status.FAILURE,
                    PayloadTransferUpdate.Status.CANCELED ->
                        sending.result.complete(Result.failure(IllegalStateException("Transfer failed")))
                }
                return
            }

            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) return
            val payload = incomingFiles.remove(update.payloadId) ?: return
            if (update.status != PayloadTransferUpdate.Status.SUCCESS) return
            val uri = payload.asFile()?.asUri()
            if (uri == null) {
                P2pTraceLogger.warn("incoming_file_unreadable", "endpointId=$endpointId payloadId=${update.payloadId}")
                return
            }
            _events.tryEmit(P2pEvent.FileReceived(endpointId, update.payloadId.toString(), uri))
        }
    }

    /** Sends a payload and waits until the other device has received all of it. */
    private suspend fun sendPayload(endpointId: String, payload: Payload): Result<Unit> {
        if (endpointId !in _connectionState.value.connectedPeerIds) {
            return Result.failure(IllegalStateException("Peer is not connected"))
        }
        val client = clientOrReport("send_payload")
            ?: return Result.failure(IllegalStateException("Nearby is unavailable"))
        val sending = OutgoingPayload(endpointId)
        outgoing[payload.id] = sending
        try {
            runCatching { client.sendPayload(endpointId, payload).await() }.onFailure { error ->
                P2pTraceLogger.warn("send_payload_failed", "payloadId=${payload.id} endpointId=$endpointId", error)
                return Result.failure(error)
            }
            // A large file can take minutes, so only give up once the transfer stops moving.
            while (true) {
                withTimeoutOrNull(STALL_CHECK_MS) { sending.result.await() }?.let { return it }
                if (System.currentTimeMillis() - sending.lastProgressAt > STALL_TIMEOUT_MS) {
                    P2pTraceLogger.warn("send_payload_stalled", "payloadId=${payload.id} endpointId=$endpointId")
                    client.cancelPayload(payload.id)
                    return Result.failure(IllegalStateException("Transfer stalled"))
                }
            }
        } finally {
            outgoing.remove(payload.id)
        }
    }

    private fun clientOrReport(action: String): ConnectionsClient? {
        if (!NearbyPermissions.granted(context)) {
            P2pTraceLogger.warn("missing_permissions", "action=$action")
            return null
        }
        val code = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        if (code != ConnectionResult.SUCCESS) {
            reportError("Update Google Play services to chat with people nearby", "nearby_unavailable action=$action code=$code")
            return null
        }
        return runCatching { Nearby.getConnectionsClient(context) }
            .onFailure { reportError("Google Play services isn't responding", "client_unavailable action=$action", it) }
            .getOrNull()
    }

    private fun reportError(userMessage: String, event: String, error: Throwable? = null) {
        val hint = when (error?.statusCode()) {
            ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR, ConnectionsStatusCodes.STATUS_RADIO_ERROR ->
                ". Turn on Bluetooth and Wi-Fi, then scan again."
            ConnectionsStatusCodes.MISSING_SETTING_LOCATION_MUST_BE_ON -> ". Turn on Location, then scan again."
            else -> ". Scan again to retry."
        }
        _connectionState.update { it.copy(error = userMessage + hint) }
        P2pTraceLogger.warn(event, "message=$userMessage", error)
    }

    private fun Throwable.statusCode(): Int? = (this as? ApiException)?.statusCode

    private class OutgoingPayload(val endpointId: String) {
        val result = CompletableDeferred<Result<Unit>>()

        @Volatile
        var lastProgressAt: Long = System.currentTimeMillis()
    }

    private companion object {
        const val STALL_CHECK_MS = 2_000L
        const val STALL_TIMEOUT_MS = 15_000L
    }
}
