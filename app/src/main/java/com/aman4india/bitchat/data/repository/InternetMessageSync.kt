package com.aman4india.bitchat.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.aman4india.bitchat.data.local.GroupDao
import com.aman4india.bitchat.data.local.MessageDao
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import com.aman4india.bitchat.domain.model.MessageType
import com.aman4india.bitchat.domain.model.TransportType
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Exchanges messages marked [TransportType.INTERNET] through Firestore while there is a network. */
@Singleton
class InternetMessageSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val messageDao: MessageDao,
    private val groupDao: GroupDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val firestore: FirebaseFirestore? by lazy {
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context)
            FirebaseFirestore.getInstance()
        }.getOrNull()
    }
    private var listeners = emptyList<ListenerRegistration>()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    fun start(localUserId: String, onMessage: suspend (ChatMessage) -> Unit) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        networkCallback?.let(connectivity::unregisterNetworkCallback)
        listeners.forEach { it.remove() }
        listeners = emptyList()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return
                listen(localUserId, onMessage)
            }

            override fun onAvailable(network: Network) {
                scope.launch { uploadUnsent(localUserId) }
            }
        }
        networkCallback = callback
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
            .onFailure { Log.w(TAG, "Can't watch the network", it) }
    }

    @Synchronized
    private fun listen(localUserId: String, onMessage: suspend (ChatMessage) -> Unit) {
        val firestore = firestore ?: return
        if (listeners.isNotEmpty()) return

        suspend fun accept(message: ChatMessage) {
            if (message.senderId == localUserId) return
            onMessage(message)
            sendReceipt(message, localUserId, DeliveryStatus.DELIVERED)
        }

        listeners = listOf(
            firestore.collection(DIRECT_MESSAGES).whereEqualTo("receiverId", localUserId).onAdded { doc ->
                doc.toMessage(isGroup = false)?.let { accept(it) }
            },
            firestore.collection(GROUP_MESSAGES).whereArrayContains("participantIds", localUserId).onAdded { doc ->
                doc.toMessage(isGroup = true)?.let { accept(it) }
            },
            firestore.collection(RECEIPTS).whereEqualTo("senderId", localUserId).onAdded { doc ->
                val messageId = doc.getString("messageId") ?: return@onAdded
                val status = enumOrNull<DeliveryStatus>(doc.getString("status")) ?: return@onAdded
                messageDao.advanceStatus(messageId, status)
            }
        )
    }

    /** Handles each document once, rather than the whole result set again on every change. */
    private fun Query.onAdded(handle: suspend (DocumentSnapshot) -> Unit): ListenerRegistration =
        addSnapshotListener { snapshot: QuerySnapshot?, error ->
            if (error != null) Log.w(TAG, "Firestore listener stopped", error)
            val added = snapshot?.documentChanges.orEmpty().filter { it.type == DocumentChange.Type.ADDED }
            if (added.isEmpty()) return@addSnapshotListener
            scope.launch {
                added.forEach { change ->
                    runCatching { handle(change.document) }.onFailure { Log.w(TAG, "Skipped a document", it) }
                }
            }
        }

    private suspend fun uploadUnsent(localUserId: String) {
        val firestore = firestore ?: return
        val unsent = messageDao.getOutgoing(localUserId, DeliveryStatus.PENDING, TransportType.INTERNET) +
            messageDao.getOutgoing(localUserId, DeliveryStatus.FAILED, TransportType.INTERNET)
        unsent.forEach { message ->
            runCatching {
                val fields = mapOf(
                    "id" to message.id,
                    "senderId" to message.senderId,
                    "receiverId" to message.receiverId,
                    "content" to message.content,
                    "timestamp" to message.timestamp,
                    "messageType" to message.messageType.name,
                    "deliveryStatus" to DeliveryStatus.SENT.name,
                    "transportType" to TransportType.INTERNET.name
                )
                if (message.groupId != null) {
                    val group = mapOf(
                        "groupId" to message.groupId,
                        "participantIds" to groupDao.getGroupMemberIds(message.groupId)
                    )
                    firestore.collection(GROUP_MESSAGES).document(message.id).set(fields + group).await()
                } else {
                    firestore.collection(DIRECT_MESSAGES).document(message.id).set(fields).await()
                }
            }.onSuccess {
                messageDao.advanceStatus(message.id, DeliveryStatus.SENT)
            }.onFailure {
                Log.w(TAG, "Upload failed id=${message.id}", it)
                messageDao.advanceStatus(message.id, DeliveryStatus.FAILED)
            }
        }
    }

    fun sendReceipt(message: ChatMessage, localUserId: String, status: DeliveryStatus) {
        val firestore = firestore ?: return
        firestore.collection(RECEIPTS)
            .document("${message.id}_${localUserId}_${status.name}")
            .set(
                mapOf(
                    "messageId" to message.id,
                    "senderId" to message.senderId,
                    "receiverId" to localUserId,
                    "groupId" to message.groupId,
                    "status" to status.name,
                    "isGroupMessage" to message.isGroupMessage,
                    "timestamp" to System.currentTimeMillis()
                )
            )
            .addOnFailureListener { Log.w(TAG, "Receipt failed id=${message.id}", it) }
    }

    private fun DocumentSnapshot.toMessage(isGroup: Boolean): ChatMessage? {
        val groupId = if (isGroup) getString("groupId") ?: return null else null
        return ChatMessage(
            id = getString("id") ?: return null,
            senderId = getString("senderId") ?: return null,
            receiverId = groupId ?: getString("receiverId") ?: return null,
            content = getString("content").orEmpty(),
            timestamp = getLong("timestamp") ?: System.currentTimeMillis(),
            messageType = enumOrNull<MessageType>(getString("messageType")) ?: MessageType.TEXT,
            deliveryStatus = DeliveryStatus.DELIVERED,
            transportType = TransportType.INTERNET,
            isGroupMessage = isGroup,
            groupId = groupId
        )
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
        enumValues<T>().find { it.name == name }

    private companion object {
        const val TAG = "InternetMessageSync"
        const val DIRECT_MESSAGES = "direct_messages"
        const val GROUP_MESSAGES = "group_messages"
        const val RECEIPTS = "message_receipts"
    }
}
