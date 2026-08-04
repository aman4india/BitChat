package com.aman4india.bitchat.domain.repository

import com.aman4india.bitchat.domain.model.User
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    fun getPeers(): Flow<List<User>>
    suspend fun getLocalUser(): User?
    suspend fun saveLocalUser(user: User)
    suspend fun getUserById(userId: String): User?
    suspend fun upsertPeer(user: User)
    suspend fun reconcilePeerIdentity(
        endpointId: String,
        stableId: String?,
        name: String,
        age: Int,
        about: String,
        profilePictureUri: String?
    ): User
    suspend fun handlePeerDisconnected(endpointId: String)
    suspend fun deletePeer(userId: String)
}
