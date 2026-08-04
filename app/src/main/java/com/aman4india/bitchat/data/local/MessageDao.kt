package com.aman4india.bitchat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE (senderId = :userId AND receiverId = :peerId) OR (senderId = :peerId AND receiverId = :userId) ORDER BY timestamp ASC")
    fun getChatMessages(userId: String, peerId: String): Flow<List<ChatMessage>>

    @Query("SELECT * FROM messages WHERE groupId = :groupId ORDER BY timestamp ASC")
    fun getGroupMessages(groupId: String): Flow<List<ChatMessage>>

    @Query(
        "SELECT * FROM messages WHERE groupId IS NULL AND (senderId = :userId OR receiverId = :userId) ORDER BY timestamp DESC"
    )
    fun getAllDirectMessagesForUser(userId: String): Flow<List<ChatMessage>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessage)

    @Query("UPDATE messages SET deliveryStatus = :status WHERE id = :messageId")
    suspend fun updateMessageStatus(messageId: String, status: DeliveryStatus)

    @Query("SELECT * FROM messages WHERE senderId = :senderId AND deliveryStatus = :status")
    suspend fun getOutgoingMessagesByStatus(senderId: String, status: DeliveryStatus): List<ChatMessage>

    @Query("DELETE FROM messages WHERE ((senderId = :userId AND receiverId = :peerId) OR (senderId = :peerId AND receiverId = :userId))")
    suspend fun deleteDirectConversation(userId: String, peerId: String)

    @Query("DELETE FROM messages WHERE groupId = :groupId")
    suspend fun deleteGroupMessages(groupId: String)
}
