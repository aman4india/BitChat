package com.aman4india.backrow.data.repository

import com.aman4india.backrow.data.local.UserDao
import com.aman4india.backrow.data.nostr.isPublicKey
import com.aman4india.backrow.domain.model.AddFriendResult
import com.aman4india.backrow.domain.model.DEFAULT_DISPLAY_NAME
import com.aman4india.backrow.domain.model.FriendLink
import com.aman4india.backrow.domain.model.Introduction
import com.aman4india.backrow.domain.model.User
import com.aman4india.backrow.domain.model.cleanName
import com.aman4india.backrow.domain.model.isPermanentId
import com.aman4india.backrow.domain.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

class UserRepositoryImpl @Inject constructor(
    private val userDao: UserDao
) : UserRepository {
    // Discovery, profile shares and incoming messages all update the same rows.
    private val identityMutex = Mutex()

    override fun getPeers(): Flow<List<User>> = userDao.getPeers()

    override fun observeLocalUser(): Flow<User?> = userDao.observeLocalUser()

    override fun observePeer(peerId: String): Flow<User?> = userDao.getPeers()
        .map { peers -> peers.find { it.id == peerId } ?: peers.find { it.endpointId == peerId } }
        .distinctUntilChanged()

    override suspend fun getLocalUser(): User? = userDao.getLocalUser()

    override suspend fun saveLocalUser(user: User) {
        userDao.upsertUser(user.copy(isLocalUser = true, endpointId = null))
    }

    override suspend fun findPeer(idOrEndpointId: String): User? =
        userDao.getUserById(idOrEndpointId)?.takeIf { !it.isLocalUser }
            ?: userDao.getUserByEndpointId(idOrEndpointId)

    override suspend fun reconcilePeerIdentity(
        endpointId: String,
        stableId: String?,
        name: String,
        about: String
    ): User? = identityMutex.withLock {
        val byEndpoint = userDao.getUserByEndpointId(endpointId)
        val targetId = stableId?.takeIf { it.isNotBlank() } ?: byEndpoint?.id ?: endpointId
        val existing = userDao.getUserById(targetId) ?: byEndpoint
        if (existing?.isLocalUser == true) return null

        val now = System.currentTimeMillis()
        val merged = existing?.copy(
            id = targetId,
            endpointId = endpointId,
            name = name.ifBlank { existing.name },
            about = about.ifBlank { existing.about },
            lastSeen = now
        ) ?: User(
            id = targetId,
            endpointId = endpointId,
            name = name.ifBlank { DEFAULT_DISPLAY_NAME },
            about = about,
            profilePictureUri = null,
            shareProfileDuringDiscovery = false,
            lastSeen = now
        )

        when {
            byEndpoint == null || byEndpoint.id == merged.id -> userDao.upsertUser(merged)
            byEndpoint.id == endpointId -> userDao.replacePeer(oldId = byEndpoint.id, user = merged)
            else -> {
                // The endpoint now belongs to a different known person.
                userDao.clearEndpoint(endpointId, byEndpoint.lastSeen)
                userDao.upsertUser(merged)
            }
        }
        merged
    }

    // Locked, because reconcilePeerIdentity writes back the whole row and would undo it.
    override suspend fun saveRelayKey(peerId: String, key: String) = identityMutex.withLock {
        if (isPublicKey(key)) {
            userDao.setKeyFromOwner(peerId, key)
            // On a direct link both sides introduce themselves, so they have our key as well.
            userDao.confirmFriend(peerId, key)
        }
    }

    override suspend fun addFriend(link: FriendLink): AddFriendResult = identityMutex.withLock {
        val existing = userDao.getUserById(link.id)
        when {
            existing?.isLocalUser == true -> AddFriendResult.YOURSELF
            !isPermanentId(link.id) || !isPublicKey(link.key) -> AddFriendResult.INVALID
            // Keys passed on by group members may be wrong, but one from the owner must never be replaced.
            existing?.relayKeyFromOwner == true && existing.relayKey != link.key -> AddFriendResult.DIFFERENT_KEY
            else -> {
                // Also asks someone we have already, because they may have removed us. Adding a blocked
                // person is a clear enough sign to unblock them.
                userDao.upsertUser(
                    (existing ?: awayPerson(link.id, link.name))
                        .copy(relayKey = link.key, relayKeyFromOwner = true, pendingInvite = link.invite, isBlocked = false, isContact = true)
                )
                if (existing?.relayKeyFromOwner == true && existing.pendingInvite == null) AddFriendResult.ALREADY_FRIENDS else AddFriendResult.ADDED
            }
        }
    }

    override suspend fun acceptFriend(id: String, name: String, key: String): Boolean = identityMutex.withLock {
        val existing = userDao.getUserById(id)
        // Unlike in person, anyone could claim to be someone we know, so the key has to match.
        if (existing?.isLocalUser == true || existing?.relayKey.let { it != null && it != key }) return false
        if (!isPermanentId(id) || !isPublicKey(key) || userDao.isBlocked(id, key)) return false
        userDao.upsertUser((existing ?: awayPerson(id, name)).copy(relayKey = key, relayKeyFromOwner = true, isContact = true))
        existing?.relayKey == null
    }

    private fun awayPerson(id: String, name: String) = User(
        id = id,
        name = name.cleanName(),
        about = "",
        profilePictureUri = null,
        shareProfileDuringDiscovery = false,
        lastSeen = 0L
    )

    // Locked for the same reason as saveRelayKey.
    override suspend fun markContact(peerId: String) = identityMutex.withLock { userDao.markContact(peerId) }

    override suspend fun getKnownKeys(): List<String> = userDao.getKnownKeys()

    override suspend fun isBlocked(peerId: String, key: String?): Boolean = userDao.isBlocked(peerId, key)

    override suspend fun setBlocked(peerId: String, blocked: Boolean) = identityMutex.withLock {
        userDao.setBlocked(peerId, blocked)
    }

    override suspend fun removePeer(peerId: String, inSharedGroup: Boolean) = identityMutex.withLock {
        val peer = userDao.getUserById(peerId)?.takeIf { !it.isLocalUser } ?: return
        val forgotten = peer.copy(relayKeyFromOwner = false, pendingInvite = null, lastSeen = 0L, isContact = false)
        when {
            // The group still needs their name and key, as if another member had introduced them.
            inSharedGroup -> userDao.upsertUser(forgotten)
            // The open link refers to them, so they go when it does.
            peer.endpointId != null -> userDao.upsertUser(forgotten.copy(relayKey = null))
            else -> userDao.deletePeerById(peerId)
        }
    }

    override suspend fun getUnconfirmedFriends(): List<User> = userDao.getUnconfirmedFriends()

    override suspend fun confirmFriend(peerId: String, key: String) = identityMutex.withLock {
        userDao.confirmFriend(peerId, key)
    }

    override suspend fun introduce(people: List<Introduction>) = identityMutex.withLock {
        people.filter { it.id.isNotBlank() && isPublicKey(it.relayKey) }.forEach { person ->
            if (userDao.getUserById(person.id) != null) {
                userDao.setKeyFromGroup(person.id, person.relayKey)
            } else {
                userDao.upsertUser(
                    awayPerson(person.id, person.name).copy(relayKey = person.relayKey)
                )
            }
        }
    }

    override suspend fun handlePeerOutOfRange(endpointId: String) = identityMutex.withLock {
        if (endpointId.isBlank()) return
        // Someone who never identified themselves cannot be reached again under this endpoint id.
        userDao.deleteTransientPeer(endpointId)
        userDao.deleteRemovedPeer(endpointId)
        userDao.clearEndpoint(endpointId, System.currentTimeMillis())
    }

    override suspend fun forgetAllEndpoints() = identityMutex.withLock {
        userDao.deleteAllTransientPeers()
        userDao.clearAllEndpoints()
    }

    override suspend fun deletePeer(userId: String) {
        userDao.deletePeerById(userId)
    }
}
