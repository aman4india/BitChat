package com.aman4india.backrow.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.aman4india.backrow.domain.model.ChatMessage
import com.aman4india.backrow.domain.model.DeliveryStatus
import com.aman4india.backrow.domain.model.OutboxEntry
import com.aman4india.backrow.domain.model.RemoteCandidate
import com.aman4india.backrow.domain.model.canAdvanceTo
import kotlinx.coroutines.flow.Flow

data class UnreadCount(val conversationId: String, val count: Int)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE groupId IS NULL AND ((senderId = :userId AND receiverId = :peerId) OR (senderId = :peerId AND receiverId = :userId)) ORDER BY timestamp ASC")
    fun getChatMessages(userId: String, peerId: String): Flow<List<ChatMessage>>

    @Query("SELECT * FROM messages WHERE groupId = :groupId ORDER BY timestamp ASC")
    fun getGroupMessages(groupId: String): Flow<List<ChatMessage>>

    /** The newest message of every direct and group conversation. */
    @Query(
        """
        SELECT * FROM messages m WHERE m.id = (
            SELECT latest.id FROM messages latest
            WHERE COALESCE(latest.groupId, CASE WHEN latest.senderId = :userId THEN latest.receiverId ELSE latest.senderId END)
                = COALESCE(m.groupId, CASE WHEN m.senderId = :userId THEN m.receiverId ELSE m.senderId END)
            ORDER BY latest.timestamp DESC, latest.id DESC LIMIT 1
        )
        """
    )
    fun getLatestMessages(userId: String): Flow<List<ChatMessage>>

    @Query(
        """
        SELECT COALESCE(groupId, senderId) AS conversationId, COUNT(*) AS count
        FROM messages
        WHERE senderId != :userId AND deliveryStatus != 'READ'
        GROUP BY COALESCE(groupId, senderId)
        """
    )
    fun getUnreadCounts(userId: String): Flow<List<UnreadCount>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessage)

    /** Returns -1 when the message was already stored. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(message: ChatMessage): Long

    @Query("SELECT * FROM messages WHERE id = :messageId")
    suspend fun getMessage(messageId: String): ChatMessage?

    @Query("UPDATE messages SET deliveryStatus = :status WHERE id = :messageId")
    suspend fun setStatus(messageId: String, status: DeliveryStatus)

    @Transaction
    suspend fun advanceStatus(messageId: String, status: DeliveryStatus) {
        val current = getMessage(messageId)?.deliveryStatus ?: return
        if (current.canAdvanceTo(status)) setStatus(messageId, status)
    }

    // region Outbox

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOutbox(entries: List<OutboxEntry>)

    /** Stores a message together with everyone it still has to reach. */
    @Transaction
    suspend fun enqueue(message: ChatMessage, peerIds: List<String>) {
        insertMessage(message)
        insertOutbox(peerIds.map { OutboxEntry(message.id, it) })
    }

    @Query("SELECT m.* FROM messages m JOIN outbox o ON o.messageId = m.id WHERE o.peerId = :peerId ORDER BY m.timestamp ASC")
    suspend fun getWaitingFor(peerId: String): List<ChatMessage>

    @Query("SELECT EXISTS(SELECT 1 FROM outbox o JOIN messages m ON m.id = o.messageId WHERE o.peerId IN (:peerIds))")
    suspend fun isAnythingWaitingFor(peerIds: List<String>): Boolean

    @Query(
        """
        SELECT o.messageId, o.peerId, u.relayKey, u.endpointId, o.relayedAt, o.bridgedAt FROM outbox o
        JOIN messages m ON m.id = o.messageId
        JOIN users u ON u.id = o.peerId
        WHERE u.relayKey IS NOT NULL AND m.messageType = 'TEXT'
        ORDER BY m.timestamp ASC
        """
    )
    suspend fun getRemoteCandidates(): List<RemoteCandidate>

    @Query("UPDATE outbox SET relayedAt = :now WHERE messageId = :messageId AND peerId = :peerId")
    suspend fun markRelayed(messageId: String, peerId: String, now: Long)

    @Query("UPDATE outbox SET bridgedAt = :now WHERE messageId = :messageId AND peerId = :peerId")
    suspend fun markBridged(messageId: String, peerId: String, now: Long)

    @Query("DELETE FROM outbox WHERE messageId = :messageId AND peerId = :peerId")
    suspend fun removeFromOutbox(messageId: String, peerId: String)

    @Query("DELETE FROM outbox WHERE messageId = :messageId")
    suspend fun removeAllFromOutbox(messageId: String)

    /** For a message that can never be sent, however long we wait. */
    @Transaction
    suspend fun giveUp(messageId: String) {
        removeAllFromOutbox(messageId)
        advanceStatus(messageId, DeliveryStatus.FAILED)
    }

    @Query("UPDATE OR REPLACE outbox SET peerId = :newId WHERE peerId = :oldId")
    suspend fun moveOutbox(oldId: String, newId: String)

    @Query("UPDATE messages SET receiverId = :newId WHERE receiverId = :oldId AND groupId IS NULL")
    suspend fun moveSentMessages(oldId: String, newId: String)

    /** Points messages written before we knew someone's permanent id at that id. */
    @Transaction
    suspend fun readdress(oldId: String, newId: String) {
        moveSentMessages(oldId, newId)
        moveOutbox(oldId, newId)
    }

    /** Someone who left before telling us their permanent id can't be recognised when they return. */
    @Query("UPDATE messages SET deliveryStatus = 'FAILED' WHERE senderId = :userId AND deliveryStatus = 'PENDING' AND transportType = 'P2P' AND groupId IS NULL AND receiverId NOT IN (SELECT id FROM users)")
    suspend fun failUnreachable(userId: String)

    @Query("DELETE FROM outbox WHERE messageId NOT IN (SELECT id FROM messages WHERE deliveryStatus != 'FAILED')")
    suspend fun cleanOutbox()

    // endregion

    @Query("SELECT * FROM messages WHERE senderId = :peerId AND receiverId = :userId AND groupId IS NULL AND deliveryStatus != 'READ'")
    suspend fun getUnreadFrom(userId: String, peerId: String): List<ChatMessage>

    @Query("UPDATE messages SET deliveryStatus = 'READ' WHERE groupId = :groupId AND senderId != :userId AND deliveryStatus != 'READ'")
    suspend fun markGroupRead(userId: String, groupId: String)

    @Query("SELECT content FROM messages WHERE messageType != 'TEXT' AND groupId IS NULL AND ((senderId = :userId AND receiverId = :peerId) OR (senderId = :peerId AND receiverId = :userId))")
    suspend fun getDirectFiles(userId: String, peerId: String): List<String>

    @Query("DELETE FROM messages WHERE groupId IS NULL AND ((senderId = :userId AND receiverId = :peerId) OR (senderId = :peerId AND receiverId = :userId))")
    suspend fun deleteDirectMessages(userId: String, peerId: String)

    /** Returns the files that were in the chat, which have to be deleted too. */
    @Transaction
    suspend fun deleteDirectConversation(userId: String, peerId: String): List<String> =
        getDirectFiles(userId, peerId).also { deleteDirectMessages(userId, peerId) }

    @Query("SELECT content FROM messages WHERE messageType != 'TEXT' AND groupId = :groupId")
    suspend fun getGroupFiles(groupId: String): List<String>

    @Query("DELETE FROM messages WHERE groupId = :groupId")
    suspend fun deleteGroupMessages(groupId: String)

    /** Returns the files that were in the chat, which have to be deleted too. */
    @Transaction
    suspend fun deleteGroupConversation(groupId: String): List<String> =
        getGroupFiles(groupId).also { deleteGroupMessages(groupId) }
}
