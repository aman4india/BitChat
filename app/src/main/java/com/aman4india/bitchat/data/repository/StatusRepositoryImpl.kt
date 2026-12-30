package com.aman4india.bitchat.data.repository

import com.aman4india.bitchat.data.local.StatusDao
import com.aman4india.bitchat.data.local.UserDao
import com.aman4india.bitchat.domain.model.P2pPayloadCodec
import com.aman4india.bitchat.domain.model.P2pPayloadEnvelope
import com.aman4india.bitchat.domain.model.P2pPayloadKind
import com.aman4india.bitchat.domain.model.Status
import com.aman4india.bitchat.domain.repository.P2pConnectionManager
import com.aman4india.bitchat.domain.repository.StatusRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatusRepositoryImpl @Inject constructor(
    private val statusDao: StatusDao,
    private val userDao: UserDao,
    private val p2pConnectionManager: P2pConnectionManager
) : StatusRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun observeRecent(): Flow<List<Status>> = statusDao.observeAll().map { statuses ->
        val expired = System.currentTimeMillis() - Status.LIFETIME_MS
        statuses.filter { it.createdAt > expired }
    }

    override suspend fun post(text: String) {
        val userId = userDao.getLocalUser()?.id ?: return
        val status = Status(
            id = UUID.randomUUID().toString(),
            userId = userId,
            text = text.trim().take(Status.MAX_LENGTH).ifBlank { return }
        )
        statusDao.insert(status)
        // Outlives the screen it was posted from.
        p2pConnectionManager.connectionState.value.connectedPeerIds.forEach { endpointId ->
            if (userDao.getUserByEndpointId(endpointId)?.isBlocked == true) return@forEach
            scope.launch { p2pConnectionManager.sendMessage(endpointId, encode(status)) }
        }
    }

    override suspend fun delete(statusId: String) = statusDao.delete(statusId)

    override suspend fun shareWith(endpointId: String) {
        val userId = userDao.getLocalUser()?.id ?: return
        statusDao.getFrom(userId, since = System.currentTimeMillis() - Status.LIFETIME_MS).forEach {
            p2pConnectionManager.sendMessage(endpointId, encode(it))
        }
    }

    override suspend fun receive(status: Status) {
        val now = System.currentTimeMillis()
        if (status.text.isBlank() || status.createdAt <= now - Status.LIFETIME_MS) return
        // A phone with a fast clock must not be able to post something that outlives a day.
        statusDao.insert(status.copy(text = status.text.take(Status.MAX_LENGTH), createdAt = minOf(status.createdAt, now)))
    }

    override suspend fun removeFrom(userId: String) = statusDao.deleteFrom(userId)

    override suspend fun removeExpired() =
        statusDao.deleteExpired(before = System.currentTimeMillis() - Status.LIFETIME_MS)

    private fun encode(status: Status) = P2pPayloadCodec.encode(
        P2pPayloadEnvelope(
            kind = P2pPayloadKind.STATUS,
            messageId = status.id,
            senderId = status.userId,
            content = status.text,
            timestamp = status.createdAt
        )
    )
}
