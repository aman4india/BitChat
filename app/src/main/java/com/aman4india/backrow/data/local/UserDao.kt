package com.aman4india.backrow.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.aman4india.backrow.domain.model.User
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE isLocalUser = 0 ORDER BY lastSeen DESC")
    fun getPeers(): Flow<List<User>>

    @Query("SELECT * FROM users WHERE isLocalUser = 1 LIMIT 1")
    suspend fun getLocalUser(): User?

    @Query("SELECT * FROM users WHERE isLocalUser = 1 LIMIT 1")
    fun observeLocalUser(): Flow<User?>

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserById(userId: String): User?

    @Query("SELECT * FROM users WHERE endpointId = :endpointId AND isLocalUser = 0 ORDER BY lastSeen DESC LIMIT 1")
    suspend fun getUserByEndpointId(endpointId: String): User?

    @Upsert
    suspend fun upsertUser(user: User)

    /** The first key someone gives us stays: another phone claiming to be them must not replace it. */
    @Query("UPDATE users SET relayKey = :key, relayKeyFromOwner = 1 WHERE id = :userId AND isLocalUser = 0 AND (relayKey IS NULL OR relayKeyFromOwner = 0)")
    suspend fun setKeyFromOwner(userId: String, key: String)

    @Query("UPDATE users SET relayKey = :key WHERE id = :userId AND isLocalUser = 0 AND relayKey IS NULL")
    suspend fun setKeyFromGroup(userId: String, key: String)

    @Query("SELECT * FROM users WHERE pendingInvite IS NOT NULL AND relayKey IS NOT NULL AND isLocalUser = 0")
    suspend fun getUnconfirmedFriends(): List<User>

    @Query("UPDATE users SET pendingInvite = NULL WHERE id = :userId AND relayKey = :key AND pendingInvite IS NOT NULL")
    suspend fun confirmFriend(userId: String, key: String)

    @Query("UPDATE users SET isContact = 1 WHERE id = :userId AND isLocalUser = 0")
    suspend fun markContact(userId: String)

    /** Keys of contacts and of everyone we share a group with. */
    @Query(
        """
        SELECT DISTINCT relayKey FROM users WHERE relayKey IS NOT NULL AND isLocalUser = 0 AND isBlocked = 0 AND (
            isContact = 1 OR id IN (
                SELECT other.userId FROM group_members other
                JOIN group_members me ON me.groupId = other.groupId
                JOIN users u ON u.id = me.userId AND u.isLocalUser = 1
            )
        )
        """
    )
    suspend fun getKnownKeys(): List<String>

    /** Also true for a blocked person's key under another id. */
    @Query("SELECT EXISTS(SELECT 1 FROM users WHERE isBlocked = 1 AND (id = :userId OR relayKey = :key))")
    suspend fun isBlocked(userId: String, key: String?): Boolean

    @Query("UPDATE users SET isBlocked = :blocked, pendingInvite = NULL WHERE id = :userId AND isLocalUser = 0")
    suspend fun setBlocked(userId: String, blocked: Boolean)

    /** People who were removed while in range, and could only be forgotten once they left. */
    @Query("DELETE FROM users WHERE endpointId = :endpointId AND lastSeen = 0 AND relayKey IS NULL AND isBlocked = 0 AND isLocalUser = 0")
    suspend fun deleteRemovedPeer(endpointId: String)

    @Query("DELETE FROM users WHERE id = :userId AND isLocalUser = 0")
    suspend fun deletePeerById(userId: String)

    // A peer is stored under its endpoint id until it tells us its permanent id. The queries below
    // carry the conversation and group memberships across when that happens.

    @Query("UPDATE messages SET receiverId = :newId WHERE receiverId = :oldId AND groupId IS NULL")
    suspend fun moveSentMessages(oldId: String, newId: String)

    @Query("UPDATE OR REPLACE outbox SET peerId = :newId WHERE peerId = :oldId")
    suspend fun moveOutbox(oldId: String, newId: String)

    @Query("UPDATE messages SET senderId = :newId WHERE senderId = :oldId")
    suspend fun moveReceivedMessages(oldId: String, newId: String)

    @Query("UPDATE OR REPLACE group_members SET userId = :newId WHERE userId = :oldId")
    suspend fun moveGroupMemberships(oldId: String, newId: String)

    @Transaction
    suspend fun replacePeer(oldId: String, user: User) {
        upsertUser(user)
        moveSentMessages(oldId, user.id)
        moveOutbox(oldId, user.id)
        moveReceivedMessages(oldId, user.id)
        moveGroupMemberships(oldId, user.id)
        deletePeerById(oldId)
    }

    @Query("DELETE FROM users WHERE endpointId = :endpointId AND id = :endpointId AND isLocalUser = 0")
    suspend fun deleteTransientPeer(endpointId: String)

    @Query("UPDATE users SET endpointId = NULL, lastSeen = :now WHERE endpointId = :endpointId AND isLocalUser = 0")
    suspend fun clearEndpoint(endpointId: String, now: Long)

    @Query("DELETE FROM users WHERE id = endpointId AND isLocalUser = 0")
    suspend fun deleteAllTransientPeers()

    @Query("UPDATE users SET endpointId = NULL WHERE isLocalUser = 0")
    suspend fun clearAllEndpoints()
}
