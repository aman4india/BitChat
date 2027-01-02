package com.aman4india.backrow.domain.repository

import com.aman4india.backrow.domain.model.AddFriendResult
import com.aman4india.backrow.domain.model.FriendLink
import com.aman4india.backrow.domain.model.Introduction
import com.aman4india.backrow.domain.model.User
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
        about: String = ""
    ): User?
    /** Keeps the key someone handed us in person. */
    suspend fun saveRelayKey(peerId: String, key: String)

    /** Learns how to reach the other members of a group. Never overrides what they told us themselves. */
    suspend fun introduce(people: List<Introduction>)
    /** Adds the owner of a link we opened. They are told by [MessageRepository.addFriend]. */
    suspend fun addFriend(link: FriendLink): AddFriendResult

    /** Adds someone who opened our link. False if we knew them already, or have another key for them. */
    suspend fun acceptFriend(id: String, name: String, key: String): Boolean

    /** Remembers that we chose to write to this person, who may then recognise us nearby. */
    suspend fun markContact(peerId: String)

    /** Keys of the people who may recognise us nearby. */
    suspend fun getKnownKeys(): List<String>

    /** True if this person, or whoever holds [key], was blocked. */
    suspend fun isBlocked(peerId: String, key: String? = null): Boolean
    suspend fun setBlocked(peerId: String, blocked: Boolean)

    /** Forgets someone, or as much as possible while they are in range or [inSharedGroup]. */
    suspend fun removePeer(peerId: String, inSharedGroup: Boolean)

    /** People we added who may not know it yet. */
    suspend fun getUnconfirmedFriends(): List<User>
    suspend fun confirmFriend(peerId: String, key: String)
    suspend fun handlePeerOutOfRange(endpointId: String)
    suspend fun forgetAllEndpoints()
    suspend fun deletePeer(userId: String)
}
