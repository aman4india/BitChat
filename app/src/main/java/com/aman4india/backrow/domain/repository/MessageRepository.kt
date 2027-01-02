package com.aman4india.backrow.domain.repository

import com.aman4india.backrow.data.local.UnreadCount
import com.aman4india.backrow.domain.model.AddFriendResult
import com.aman4india.backrow.domain.model.ChatMessage
import com.aman4india.backrow.domain.model.ClassLink
import com.aman4india.backrow.domain.model.FriendLink
import com.aman4india.backrow.domain.model.MessageType
import com.aman4india.backrow.domain.model.User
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

    /** People who just opened our link. */
    val newFriends: Flow<User>

    /** Adds the owner of [link] and asks their phone to add us, however long that takes to reach them. */
    suspend fun addFriend(link: FriendLink): AddFriendResult

    /** Deletes the chat and the person. */
    suspend fun removePerson(peerId: String)

    /** Ignores everything from this person, by any route, without telling them. */
    suspend fun setBlocked(peerId: String, blocked: Boolean)

    suspend fun createGroup(name: String, memberIds: Set<String>): String?
    suspend fun updateGroupMembers(groupId: String, memberIds: Set<String>)

    /** Starts a class that others join by code, and returns its id. */
    suspend fun createClass(name: String): String?

    /** Asks to be let in, for as long as it takes. Returns the class's id if we are in it already. */
    suspend fun joinClass(link: ClassLink): String?

    /** Stops the old code from working. Only for whoever runs the class. */
    suspend fun renewClassCode(groupId: String)
    suspend fun removeFromClass(groupId: String, memberId: String)

    suspend fun deleteDirectConversation(peerId: String)
    suspend fun leaveGroup(groupId: String)
}
