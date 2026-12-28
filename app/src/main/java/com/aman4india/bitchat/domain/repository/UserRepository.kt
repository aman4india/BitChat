package com.aman4india.bitchat.domain.repository

import com.aman4india.bitchat.domain.model.Introduction
import com.aman4india.bitchat.domain.model.User
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    fun getPeers(): Flow<List<User>>
    fun observeLocalUser(): Flow<User?>

    /**
     * Follows one peer. [peerId] may be an endpoint id from before the peer identified itself; the
     * flow then switches to the permanent record once there is one.
     */
    fun observePeer(peerId: String): Flow<User?>
    suspend fun getLocalUser(): User?
    suspend fun saveLocalUser(user: User)
    suspend fun findPeer(idOrEndpointId: String): User?

    /** Records what [endpointId] says about itself. Returns null if it claims to be this device. */
    suspend fun reconcilePeerIdentity(
        endpointId: String,
        stableId: String?,
        name: String = "",
        age: Int = 0,
        about: String = ""
    ): User?
    /** Keeps the key someone handed us in person. */
    suspend fun saveRelayKey(peerId: String, key: String)

    /** Learns how to reach the other members of a group. Never overrides what they told us themselves. */
    suspend fun introduce(people: List<Introduction>)
    suspend fun handlePeerOutOfRange(endpointId: String)
    suspend fun forgetAllEndpoints()
    suspend fun deletePeer(userId: String)
}
