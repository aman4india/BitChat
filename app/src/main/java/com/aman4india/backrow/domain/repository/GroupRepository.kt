package com.aman4india.backrow.domain.repository

import com.aman4india.backrow.domain.model.ChatGroup
import com.aman4india.backrow.domain.model.ClassJoin
import com.aman4india.backrow.domain.model.GroupPreview
import kotlinx.coroutines.flow.Flow

interface GroupRepository {
    fun observeGroupsForUser(userId: String): Flow<List<GroupPreview>>
    fun observeGroup(groupId: String): Flow<ChatGroup?>
    fun observeGroupMemberIds(groupId: String): Flow<List<String>>
    suspend fun getGroup(groupId: String): ChatGroup?
    suspend fun getGroupMemberIds(groupId: String): List<String>
    suspend fun getSharedGroups(userId: String, otherUserId: String): List<ChatGroup>
    suspend fun saveGroup(group: ChatGroup, memberIds: List<String>)
    suspend fun addMembers(groupId: String, memberIds: List<String>)

    /** Groups that people join by code. */
    suspend fun getClasses(): List<ChatGroup>

    /** Classes nobody has let us into yet. */
    fun observeJoins(): Flow<List<ClassJoin>>
    suspend fun getJoins(): List<ClassJoin>
    suspend fun saveJoin(join: ClassJoin)
    suspend fun deleteJoin(code: String)
    suspend fun deleteGroup(groupId: String)
}
