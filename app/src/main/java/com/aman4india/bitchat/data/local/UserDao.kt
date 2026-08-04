package com.aman4india.bitchat.data.local

import androidx.room.*
import com.aman4india.bitchat.domain.model.User
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE isLocalUser = 0 ORDER BY lastSeen DESC")
    fun getPeers(): Flow<List<User>>

    @Query("SELECT * FROM users WHERE isLocalUser = 1 LIMIT 1")
    suspend fun getLocalUser(): User?

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserById(userId: String): User?

    @Query("SELECT * FROM users WHERE endpointId = :endpointId ORDER BY lastSeen DESC LIMIT 1")
    suspend fun getUserByEndpointId(endpointId: String): User?

    @Upsert
    suspend fun upsertUser(user: User)

    @Delete
    suspend fun deleteUser(user: User)

    @Query("DELETE FROM users WHERE id = :userId")
    suspend fun deleteUserById(userId: String)

    @Query("UPDATE users SET endpointId = NULL WHERE endpointId = :endpointId AND id != :endpointId")
    suspend fun clearEndpointForStablePeer(endpointId: String)

    @Query("DELETE FROM users WHERE endpointId = :endpointId AND id = :endpointId AND isLocalUser = 0")
    suspend fun deleteTransientPeerByEndpointId(endpointId: String)
}
