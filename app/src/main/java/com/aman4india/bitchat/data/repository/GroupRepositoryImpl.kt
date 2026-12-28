package com.aman4india.bitchat.data.repository

import com.aman4india.bitchat.data.local.GroupDao
import com.aman4india.bitchat.domain.model.ChatGroup
import com.aman4india.bitchat.domain.model.GroupMemberCrossRef
import com.aman4india.bitchat.domain.model.GroupPreview
import com.aman4india.bitchat.domain.repository.GroupRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GroupRepositoryImpl @Inject constructor(
    private val groupDao: GroupDao
) : GroupRepository {

    override fun observeGroupsForUser(userId: String): Flow<List<GroupPreview>> =
        groupDao.observeGroupsForUser(userId)

    override fun observeGroup(groupId: String): Flow<ChatGroup?> = groupDao.observeGroup(groupId)

    override fun observeGroupMemberIds(groupId: String): Flow<List<String>> =
        groupDao.observeGroupMemberIds(groupId)

    override suspend fun getGroup(groupId: String): ChatGroup? = groupDao.getGroup(groupId)

    override suspend fun getGroupMemberIds(groupId: String): List<String> =
        groupDao.getGroupMemberIds(groupId)

    override suspend fun getSharedGroups(userId: String, otherUserId: String): List<ChatGroup> =
        groupDao.getSharedGroups(userId, otherUserId)

    override suspend fun saveGroup(group: ChatGroup, memberIds: List<String>) {
        groupDao.saveGroup(group, memberIds.distinct().map { GroupMemberCrossRef(group.id, it) })
    }

    override suspend fun deleteGroup(groupId: String) = groupDao.deleteGroup(groupId)
}
