package com.aman4india.bitchat.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.aman4india.bitchat.core.logging.P2pTraceLogger
import com.aman4india.bitchat.notifications.BitChatNotificationManager
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.P2pConnectionState
import com.aman4india.bitchat.domain.repository.P2pEvent
import com.aman4india.bitchat.domain.repository.P2pPeer
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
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
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.util.ArrayDeque
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NearbyP2pConnectionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationManager: BitChatNotificationManager
) : P2pConnectionManager {

    private val serviceId = context.packageName
    private val googleApiAvailability = GoogleApiAvailability.getInstance()
    private val strategy = Strategy.P2P_CLUSTER

    private val discoveredPeerMap = linkedMapOf<String, P2pPeer>()
    private val connectedPeerIds = linkedSetOf<String>()
    private val pendingIncomingFileTokensByEndpoint = mutableMapOf<String, ArrayDeque<String>>()
    private val incomingFilePayloadById = mutableMapOf<Long, Payload>()
    private val incomingPayloadTokenById = mutableMapOf<Long, String>()
    private val outgoingPayloadTrackers = mutableMapOf<Long, OutgoingPayloadTracker>()

    private val _connectionState = MutableStateFlow<P2pConnectionState>(P2pConnectionState.Idle)
    override val connectionState: StateFlow<P2pConnectionState> = _connectionState.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<P2pPeer>>(emptyList())
    override val discoveredPeers: StateFlow<List<P2pPeer>> = _discoveredPeers.asStateFlow()

    private val _events = MutableSharedFlow<P2pEvent>(extraBufferCapacity = 64)
    override val events: Flow<P2pEvent> = _events.asSharedFlow()

    private var localEndpointName: String = "BitChat"

    override fun startAdvertising(localEndpointName: String) {
        if (!hasNearbyPermissions()) {
            _connectionState.value = P2pConnectionState.Error("Missing permissions for Nearby advertising")
            return
        }
        val client = getConnectionsClientOrReport("start_advertising") ?: return
        this.localEndpointName = localEndpointName
        val options = AdvertisingOptions.Builder().setStrategy(strategy).build()
        runCatching {
            client.startAdvertising(localEndpointName, serviceId, connectionLifecycleCallback, options)
                .addOnSuccessListener {
                    _connectionState.value = P2pConnectionState.Advertising
                }
                .addOnFailureListener { error ->
                    _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to start advertising")
                    P2pTraceLogger.warn("start_advertising_failed", "endpointNameLength=${localEndpointName.length}", error)
                }
        }.onFailure { error ->
            setConnectionError("Failed to start advertising", "start_advertising_exception", error)
        }
    }

    override fun startDiscovery() {
        if (!hasNearbyPermissions()) {
            _connectionState.value = P2pConnectionState.Error("Missing permissions for Nearby discovery")
            return
        }
        val client = getConnectionsClientOrReport("start_discovery") ?: return
        val options = DiscoveryOptions.Builder().setStrategy(strategy).build()
        runCatching {
            client.startDiscovery(serviceId, endpointDiscoveryCallback, options)
                .addOnSuccessListener {
                    _connectionState.value = P2pConnectionState.Discovering
                }
                .addOnFailureListener { error ->
                    _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to start discovery")
                    P2pTraceLogger.warn("start_discovery_failed", "serviceId=$serviceId", error)
                }
        }.onFailure { error ->
            setConnectionError("Failed to start discovery", "start_discovery_exception", error)
        }
    }

    override fun connect(endpointId: String) {
        if (!hasNearbyPermissions()) {
            _connectionState.value = P2pConnectionState.Error("Missing permissions for Nearby connection")
            return
        }
        val client = getConnectionsClientOrReport("connect") ?: return
        runCatching {
            client.requestConnection(localEndpointName, endpointId, connectionLifecycleCallback)
                .addOnFailureListener { error ->
                    _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to request connection")
                    P2pTraceLogger.warn("connect_failed", "endpointId=$endpointId", error)
                }
        }.onFailure { error ->
            setConnectionError("Failed to request connection", "connect_exception endpointId=$endpointId", error)
        }
    }

    override suspend fun sendMessage(endpointId: String, message: String): Result<Unit> {
        P2pTraceLogger.debug(
            event = "send_message_attempt",
            details = "endpointId=$endpointId connected=${endpointId in connectedPeerIds} bytes=${message.toByteArray(Charsets.UTF_8).size}"
        )
        if (!hasNearbyPermissions()) {
            val error = IllegalStateException("Missing permissions for Nearby messaging")
            _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to send message")
            P2pTraceLogger.warn("send_message_rejected", "endpointId=$endpointId reason=missing_permissions", error)
            return Result.failure(error)
        }
        val payload = Payload.fromBytes(message.toByteArray(Charsets.UTF_8))
        P2pTraceLogger.debug("send_message_payload_created", "endpointId=$endpointId payloadId=${payload.id}")
        return sendPayloadWithConfirmation(setOf(endpointId), payload)
    }

    override suspend fun sendFile(endpointId: String, fileUri: String, token: String): Result<Unit> {
        P2pTraceLogger.debug(
            event = "send_file_attempt",
            details = "endpointId=$endpointId token=$token connected=${endpointId in connectedPeerIds}"
        )
        if (!hasNearbyPermissions()) {
            val error = IllegalStateException("Missing permissions for Nearby file transfer")
            _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to send file")
            P2pTraceLogger.warn("send_file_rejected", "endpointId=$endpointId token=$token reason=missing_permissions", error)
            return Result.failure(error)
        }
        val file = copyUriToCacheFile(fileUri, token)
        if (file == null) {
            val error = IllegalStateException("Unable to read selected file")
            _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to send file")
            P2pTraceLogger.warn("send_file_rejected", "endpointId=$endpointId token=$token reason=cache_copy_failed")
            return Result.failure(error)
        }

        val payload = Payload.fromFile(file)
        P2pTraceLogger.debug(
            "send_file_payload_created",
            "endpointId=$endpointId token=$token payloadId=${payload.id} cacheFile=${file.name} size=${file.length()}"
        )
        return sendPayloadWithConfirmation(setOf(endpointId), payload)
    }

    override suspend fun broadcastMessage(message: String): Result<Unit> {
        val endpointIds = connectedPeerIds.toSet()
        P2pTraceLogger.debug(
            "broadcast_attempt",
            "connectedCount=${endpointIds.size} endpoints=${endpointIds.joinToString(limit = 5, truncated = "...")}"
        )
        if (!hasNearbyPermissions()) {
            val error = IllegalStateException("Missing permissions for Nearby broadcasting")
            _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to broadcast message")
            P2pTraceLogger.warn("broadcast_rejected", "reason=missing_permissions", error)
            return Result.failure(error)
        }
        if (endpointIds.isEmpty()) {
            val error = IllegalStateException("No connected peers available for broadcast")
            P2pTraceLogger.warn("broadcast_rejected", "reason=no_connected_peers", error)
            return Result.failure(error)
        }
        val payload = Payload.fromBytes(message.toByteArray(Charsets.UTF_8))
        P2pTraceLogger.debug("broadcast_payload_created", "payloadId=${payload.id} targetCount=${endpointIds.size}")
        return sendPayloadWithConfirmation(endpointIds, payload)
    }

    override fun disconnect(endpointId: String) {
        runCatching {
            getConnectionsClientOrReport("disconnect")?.disconnectFromEndpoint(endpointId)
        }.onFailure { error ->
            setConnectionError("Failed to disconnect from endpoint", "disconnect_exception endpointId=$endpointId", error)
        }
        connectedPeerIds.remove(endpointId)
        _events.tryEmit(P2pEvent.Disconnected(endpointId))
        updateConnectionState()
    }

    override fun stopAll() {
        runCatching {
            getConnectionsClientOrReport("stop_all")?.apply {
                stopAdvertising()
                stopDiscovery()
                stopAllEndpoints()
            }
        }.onFailure { error ->
            setConnectionError("Failed to stop Nearby endpoints", "stop_all_exception", error)
        }
        discoveredPeerMap.clear()
        connectedPeerIds.clear()
        _discoveredPeers.value = emptyList()
        _connectionState.value = P2pConnectionState.Idle
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val peer = P2pPeer(endpointId = endpointId, endpointName = info.endpointName)
            discoveredPeerMap[endpointId] = peer
            _discoveredPeers.value = discoveredPeerMap.values.toList()
            _events.tryEmit(P2pEvent.PeerFound(peer))
        }

        override fun onEndpointLost(endpointId: String) {
            discoveredPeerMap.remove(endpointId)
            _discoveredPeers.value = discoveredPeerMap.values.toList()
            _events.tryEmit(P2pEvent.PeerLost(endpointId))
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            val client = getConnectionsClientOrReport("accept_connection") ?: return
            runCatching {
                client.acceptConnection(endpointId, payloadCallback)
                    .addOnFailureListener { error ->
                        _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to accept connection")
                        P2pTraceLogger.warn("accept_connection_failed", "endpointId=$endpointId", error)
                    }
            }.onFailure { error ->
                setConnectionError("Failed to accept connection", "accept_connection_exception endpointId=$endpointId", error)
            }
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            val isSuccess = resolution.status.isSuccess
            if (isSuccess) {
                connectedPeerIds.add(endpointId)
                _events.tryEmit(P2pEvent.Connected(endpointId))
                updateConnectionState()
            } else {
                _connectionState.value = P2pConnectionState.Error(
                    resolution.status.statusMessage ?: "Connection failed"
                )
            }
        }

        override fun onDisconnected(endpointId: String) {
            connectedPeerIds.remove(endpointId)
            _events.tryEmit(P2pEvent.Disconnected(endpointId))
            updateConnectionState()
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            payload.asBytes()?.let { payloadBytes ->
                val message = payloadBytes.toString(Charsets.UTF_8)
                val envelope = P2pPayloadCodec.decode(message)
                P2pTraceLogger.debug(
                    "incoming_bytes_payload",
                    "endpointId=$endpointId payloadId=${payload.id} kind=${envelope?.kind} messageId=${envelope?.messageId}"
                )
                if (envelope?.kind == P2pPayloadKind.DIRECT_MEDIA_FILE_META && !envelope.fileToken.isNullOrBlank()) {
                    val queue = pendingIncomingFileTokensByEndpoint.getOrPut(endpointId) { ArrayDeque() }
                    queue.addLast(envelope.fileToken)
                    P2pTraceLogger.debug(
                        "incoming_media_meta_queued",
                        "endpointId=$endpointId payloadId=${payload.id} token=${envelope.fileToken} queueSize=${queue.size}"
                    )
                }
                if (envelope != null) {
                    notificationManager.notifyIncomingP2pPayload(envelope)
                }
                _events.tryEmit(P2pEvent.MessageReceived(endpointId, message))
                return
            }

            payload.asFile()?.let {
                incomingFilePayloadById[payload.id] = payload
                val queue = pendingIncomingFileTokensByEndpoint[endpointId]
                val token = if (queue != null && queue.isNotEmpty()) queue.removeFirst() else payload.id.toString()
                incomingPayloadTokenById[payload.id] = token
                P2pTraceLogger.debug(
                    "incoming_file_payload_registered",
                    "endpointId=$endpointId payloadId=${payload.id} token=$token queueSize=${queue?.size ?: 0}"
                )
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            P2pTraceLogger.debug(
                "payload_transfer_update",
                "endpointId=$endpointId payloadId=${update.payloadId} status=${update.status} bytes=${update.bytesTransferred}/${update.totalBytes}"
            )
            val outgoingTracker = synchronized(outgoingPayloadTrackers) {
                outgoingPayloadTrackers[update.payloadId]
            }
            if (outgoingTracker != null) {
                when (update.status) {
                    PayloadTransferUpdate.Status.SUCCESS -> {
                        var shouldComplete = false
                        synchronized(outgoingPayloadTrackers) {
                            outgoingTracker.pendingEndpointIds.remove(endpointId)
                            P2pTraceLogger.debug(
                                "outgoing_payload_endpoint_confirmed",
                                "payloadId=${update.payloadId} endpointId=$endpointId remaining=${outgoingTracker.pendingEndpointIds.size}"
                            )
                            if (outgoingTracker.pendingEndpointIds.isEmpty()) {
                                outgoingPayloadTrackers.remove(update.payloadId)
                                shouldComplete = true
                            }
                        }
                        if (shouldComplete) {
                            P2pTraceLogger.info("outgoing_payload_confirmed", "payloadId=${update.payloadId}")
                            outgoingTracker.result.complete(Result.success(Unit))
                        }
                    }

                    PayloadTransferUpdate.Status.FAILURE,
                    PayloadTransferUpdate.Status.CANCELED -> {
                        val pendingEndpoints = synchronized(outgoingPayloadTrackers) {
                            outgoingTracker.pendingEndpointIds.toSet()
                        }
                        synchronized(outgoingPayloadTrackers) {
                            outgoingPayloadTrackers.remove(update.payloadId)
                        }
                        P2pTraceLogger.warn(
                            "outgoing_payload_failed",
                            "payloadId=${update.payloadId} endpointId=$endpointId status=${update.status} pending=${pendingEndpoints.joinToString()}"
                        )
                        if (!outgoingTracker.result.isCompleted) {
                            outgoingTracker.result.complete(
                                Result.failure(
                                    IllegalStateException(
                                        "Outgoing payload transfer failed with status=${update.status}"
                                    )
                                )
                            )
                        }
                    }

                    else -> Unit
                }
                return
            }

            if (update.status != PayloadTransferUpdate.Status.SUCCESS) return
            val payload = incomingFilePayloadById.remove(update.payloadId) ?: return
            val token = incomingPayloadTokenById.remove(update.payloadId) ?: return
            val file = payload.asFile()?.asJavaFile() ?: return
            P2pTraceLogger.info(
                "incoming_file_transfer_completed",
                "endpointId=$endpointId payloadId=${update.payloadId} token=$token file=${file.name} size=${file.length()}"
            )
            _events.tryEmit(
                P2pEvent.FileReceived(
                    endpointId = endpointId,
                    token = token,
                    fileUri = Uri.fromFile(file).toString()
                )
            )
        }
    }

    private fun updateConnectionState() {
        _connectionState.value = if (connectedPeerIds.isEmpty()) {
            P2pConnectionState.Idle
        } else {
            P2pConnectionState.Active(connectedPeerIds.toSet())
        }
    }

    private fun hasNearbyPermissions(): Boolean {
        val requiredPermissions = mutableListOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requiredPermissions += Manifest.permission.BLUETOOTH_SCAN
            requiredPermissions += Manifest.permission.BLUETOOTH_CONNECT
            requiredPermissions += Manifest.permission.BLUETOOTH_ADVERTISE
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requiredPermissions += Manifest.permission.NEARBY_WIFI_DEVICES
        }

        return requiredPermissions.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun isPlayServicesAvailable(): Boolean {
        val availability = googleApiAvailability.isGooglePlayServicesAvailable(context)
        return availability == ConnectionResult.SUCCESS
    }

    private fun getConnectionsClientOrReport(action: String): ConnectionsClient? {
        if (!isPlayServicesAvailable()) {
            val code = googleApiAvailability.isGooglePlayServicesAvailable(context)
            val reason = "Google Play services unavailable for Nearby (code=$code)"
            _connectionState.value = P2pConnectionState.Error(reason)
            P2pTraceLogger.warn("nearby_unavailable", "action=$action code=$code")
            return null
        }

        return runCatching { Nearby.getConnectionsClient(context) }
            .onFailure { error ->
                setConnectionError("Unable to access Nearby services", "connections_client_unavailable action=$action", error)
            }
            .getOrNull()
    }

    private fun setConnectionError(userMessage: String, event: String, error: Throwable) {
        val reason = if (error is SecurityException) {
            "$userMessage (security/broker error). Check Google Play services on this device."
        } else {
            error.message ?: userMessage
        }
        _connectionState.value = P2pConnectionState.Error(reason)
        P2pTraceLogger.warn(event, "reason=$reason", error)
    }

    private fun copyUriToCacheFile(fileUri: String, token: String): File? {
        val uri = runCatching { Uri.parse(fileUri) }.getOrNull() ?: return null
        val extension = runCatching {
            context.contentResolver.getType(uri)?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val safeExtension = extension?.let { ".$it" } ?: ""
        val tempFile = File(context.cacheDir, "nearby_out_$token$safeExtension")
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }
            tempFile
        }.getOrNull()
    }

    private suspend fun sendPayloadWithConfirmation(
        endpointIds: Set<String>,
        payload: Payload
    ): Result<Unit> {
        if (endpointIds.isEmpty()) {
            P2pTraceLogger.warn("send_payload_rejected", "payloadId=${payload.id} reason=no_connected_peers")
            return Result.failure(IllegalStateException("No connected peers available for payload"))
        }

        P2pTraceLogger.debug(
            "send_payload_tracker_created",
            "payloadId=${payload.id} targetCount=${endpointIds.size} targets=${endpointIds.joinToString(limit = 5, truncated = "...")}"
        )
        val tracker = OutgoingPayloadTracker(
            pendingEndpointIds = endpointIds.toMutableSet(),
            result = CompletableDeferred()
        )
        synchronized(outgoingPayloadTrackers) {
            outgoingPayloadTrackers[payload.id] = tracker
        }

        val sendResult = runCatching {
            val client = getConnectionsClientOrReport("send_payload")
                ?: throw IllegalStateException("Nearby connections client unavailable")
            if (endpointIds.size == 1) {
                client.sendPayload(endpointIds.first(), payload).await()
            } else {
                client.sendPayload(endpointIds.toList(), payload).await()
            }
        }
        if (sendResult.isFailure) {
            synchronized(outgoingPayloadTrackers) {
                outgoingPayloadTrackers.remove(payload.id)
            }
            val error = sendResult.exceptionOrNull() ?: IllegalStateException("Failed to send payload")
            _connectionState.value = P2pConnectionState.Error(error.message ?: "Failed to send payload")
            P2pTraceLogger.warn(
                "send_payload_api_failed",
                "payloadId=${payload.id} targetCount=${endpointIds.size} error=${error.message}",
                error
            )
            return Result.failure(error)
        }
        P2pTraceLogger.debug("send_payload_api_accepted", "payloadId=${payload.id} targetCount=${endpointIds.size}")

        return runCatching {
            withTimeout(PAYLOAD_CONFIRMATION_TIMEOUT_MS) {
                tracker.result.await().getOrThrow()
            }
        }.onFailure { error ->
            synchronized(outgoingPayloadTrackers) {
                outgoingPayloadTrackers.remove(payload.id)
            }
            _connectionState.value = P2pConnectionState.Error(error.message ?: "Payload confirmation timeout")
            P2pTraceLogger.warn(
                "send_payload_confirmation_failed",
                "payloadId=${payload.id} pending=${tracker.pendingEndpointIds.joinToString()} error=${error.message}",
                error
            )
        }
    }

    private data class OutgoingPayloadTracker(
        val pendingEndpointIds: MutableSet<String>,
        val result: CompletableDeferred<Result<Unit>>
    )

    private companion object {
        const val PAYLOAD_CONFIRMATION_TIMEOUT_MS = 15_000L
    }
}
