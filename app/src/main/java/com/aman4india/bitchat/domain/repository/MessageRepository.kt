package com.aman4india.bitchat.domain.repository

import com.aman4india.bitchat.data.local.UnreadCount
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.MessageType
import kotlinx.coroutines.flow.Flow

interface MessageRepository {
    fun getDirectMessages(userId: String, peerId: String): Flow<List<ChatMessage>>
    fun getGroupMessages(groupId: String): Flow<List<ChatMessage>>
    fun getLatestMessages(userId: String): Flow<List<ChatMessage>>
    fun getUnreadCounts(userId: String): Flow<List<UnreadCount>>
    fun startSync(localUserId: String)
    fun stopSync()

    /** [content] is the text, or the URI of a file held by MediaStorage. */
    suspend fun sendDirect(peerId: String, content: String, type: MessageType)
    suspend fun sendToGroup(groupId: String, content: String, type: MessageType)
    suspend fun retry(messageId: String)
    suspend fun markDirectRead(peerId: String)
    suspend fun markGroupRead(groupId: String)
    suspend fun connect(peerId: String)

    suspend fun createGroup(name: String, memberIds: Set<String>): String?
    suspend fun updateGroupMembers(groupId: String, memberIds: Set<String>)
    suspend fun deleteDirectConversation(peerId: String)
    suspend fun leaveGroup(groupId: String)
}
