package com.aman4india.bitchat.data.repository

import com.aman4india.bitchat.data.local.UserDao
import com.aman4india.bitchat.domain.model.User
import com.aman4india.bitchat.domain.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class UserRepositoryImpl @Inject constructor(
    private val userDao: UserDao
) : UserRepository {
    override fun getPeers(): Flow<List<User>> = userDao.getPeers()

    override suspend fun getLocalUser(): User? = userDao.getLocalUser()

    override suspend fun saveLocalUser(user: User) {
        userDao.upsertUser(user.copy(isLocalUser = true, endpointId = null))
    }

    override suspend fun getUserById(userId: String): User? = userDao.getUserById(userId)

    override suspend fun upsertPeer(user: User) {
        userDao.upsertUser(user.copy(isLocalUser = false))
    }

    override suspend fun reconcilePeerIdentity(
        endpointId: String,
        stableId: String?,
        name: String,
        age: Int,
        about: String,
        profilePictureUri: String?
    ): User {
        val normalizedStableId = stableId?.takeIf { it.isNotBlank() }
        val existingEndpointUser = userDao.getUserByEndpointId(endpointId)
        val targetId = normalizedStableId ?: existingEndpointUser?.id ?: endpointId
        val existingById = userDao.getUserById(targetId)

        val merged = (existingById ?: existingEndpointUser)?.copy(
            id = targetId,
            endpointId = endpointId,
            name = if (name.isBlank()) (existingById ?: existingEndpointUser)?.name.orEmpty() else name,
            age = if (age == 0) (existingById ?: existingEndpointUser)?.age ?: 0 else age,
            about = if (about.isBlank()) (existingById ?: existingEndpointUser)?.about.orEmpty() else about,
            profilePictureUri = profilePictureUri ?: (existingById ?: existingEndpointUser)?.profilePictureUri,
            isLocalUser = false,
            shareProfileDuringDiscovery = false,
            lastSeen = System.currentTimeMillis()
        ) ?: User(
            id = targetId,
            endpointId = endpointId,
            name = if (name.isBlank()) "BitChat User" else name,
            age = age,
            about = about,
            profilePictureUri = profilePictureUri,
            shareProfileDuringDiscovery = false,
            isLocalUser = false
        )

        userDao.upsertUser(merged)
        if (existingEndpointUser != null && existingEndpointUser.id != merged.id) {
            userDao.deleteUserById(existingEndpointUser.id)
        }
        return merged
    }

    override suspend fun handlePeerDisconnected(endpointId: String) {
        if (endpointId.isBlank()) return
        // Keep durable/stable peers, but clear stale endpoint and remove transient endpoint-only rows.
        userDao.clearEndpointForStablePeer(endpointId)
        userDao.deleteTransientPeerByEndpointId(endpointId)
    }

    override suspend fun deletePeer(userId: String) {
        userDao.deleteUserById(userId)
    }
}
