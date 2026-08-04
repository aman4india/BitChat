package com.aman4india.bitchat.data.repository

import com.aman4india.bitchat.data.local.GroupDao
import com.aman4india.bitchat.domain.model.ChatGroup
import com.aman4india.bitchat.domain.model.GroupMemberCrossRef
import com.aman4india.bitchat.domain.model.GroupPreview
import com.aman4india.bitchat.domain.repository.GroupRepository
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject

class GroupRepositoryImpl @Inject constructor(
    private val groupDao: GroupDao
) : GroupRepository {

    override fun observeGroupsForUser(userId: String): Flow<List<GroupPreview>> {
        return groupDao.observeGroupsForUser(userId)
    }

    override suspend fun createGroup(name: String, createdByUserId: String, memberIds: List<String>): String {
        val groupId = UUID.randomUUID().toString()
        val distinctMemberIds = (memberIds + createdByUserId).distinct()
        val group = ChatGroup(
            id = groupId,
            name = name,
            createdByUserId = createdByUserId
        )
        val members = distinctMemberIds.map { userId ->
            GroupMemberCrossRef(groupId = groupId, userId = userId)
        }
        groupDao.createGroup(group, members)
        return groupId
    }

    override suspend fun getGroupMemberIds(groupId: String): List<String> {
        return groupDao.getGroupMemberIds(groupId)
    }

    override suspend fun updateGroupMembers(groupId: String, ownerUserId: String, memberIds: List<String>) {
        val distinctMemberIds = (memberIds + ownerUserId).distinct()
        val members = distinctMemberIds.map { userId ->
            GroupMemberCrossRef(groupId = groupId, userId = userId)
        }
        groupDao.replaceGroupMembers(groupId, members)
    }

    override suspend fun deleteGroup(groupId: String) {
        groupDao.deleteGroup(groupId)
    }
}

