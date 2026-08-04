package com.aman4india.bitchat.domain.repository

import com.aman4india.bitchat.domain.model.GroupPreview
import kotlinx.coroutines.flow.Flow

interface GroupRepository {
    fun observeGroupsForUser(userId: String): Flow<List<GroupPreview>>
    suspend fun createGroup(name: String, createdByUserId: String, memberIds: List<String>): String
    suspend fun getGroupMemberIds(groupId: String): List<String>
    suspend fun updateGroupMembers(groupId: String, ownerUserId: String, memberIds: List<String>)
    suspend fun deleteGroup(groupId: String)
}

