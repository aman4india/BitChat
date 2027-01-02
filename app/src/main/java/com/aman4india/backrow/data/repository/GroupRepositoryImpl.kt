package com.aman4india.backrow.data.repository

import com.aman4india.backrow.data.local.GroupDao
import com.aman4india.backrow.domain.model.ChatGroup
import com.aman4india.backrow.domain.model.ClassJoin
import com.aman4india.backrow.domain.model.GroupMemberCrossRef
import com.aman4india.backrow.domain.model.GroupPreview
import com.aman4india.backrow.domain.repository.GroupRepository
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

    override suspend fun addMembers(groupId: String, memberIds: List<String>) =
        groupDao.insertMembers(memberIds.map { GroupMemberCrossRef(groupId, it) })

    override suspend fun getClasses(): List<ChatGroup> = groupDao.getClasses()

    override fun observeJoins(): Flow<List<ClassJoin>> = groupDao.observeJoins()

    override suspend fun getJoins(): List<ClassJoin> = groupDao.getJoins()

    override suspend fun saveJoin(join: ClassJoin) = groupDao.insertJoin(join)

    override suspend fun deleteJoin(code: String) = groupDao.deleteJoin(code)

    override suspend fun deleteGroup(groupId: String) = groupDao.deleteGroup(groupId)
}
