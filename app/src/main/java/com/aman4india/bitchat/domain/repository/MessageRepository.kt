package com.aman4india.bitchat.domain.repository

import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.DeliveryStatus
import kotlinx.coroutines.flow.Flow

interface MessageRepository {
    fun getDirectMessages(userId: String, peerId: String): Flow<List<ChatMessage>>
    fun getGroupMessages(groupId: String): Flow<List<ChatMessage>>
    fun getAllDirectMessagesForUser(userId: String): Flow<List<ChatMessage>>
    fun startHybridSync(localUserId: String)
    suspend fun sendDirectMessage(message: ChatMessage, peerEndpointId: String)
    suspend fun sendGroupMessage(message: ChatMessage)
    suspend fun deleteDirectConversation(localUserId: String, peerId: String)
    suspend fun deleteGroupMessages(groupId: String)
    suspend fun insertMessage(message: ChatMessage)
    suspend fun updateDeliveryStatus(messageId: String, status: DeliveryStatus)
}

