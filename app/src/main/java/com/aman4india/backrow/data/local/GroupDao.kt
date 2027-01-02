package com.aman4india.backrow.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.aman4india.backrow.domain.model.ChatGroup
import com.aman4india.backrow.domain.model.ClassJoin
import com.aman4india.backrow.domain.model.GroupMemberCrossRef
import com.aman4india.backrow.domain.model.GroupPreview
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: ChatGroup)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<GroupMemberCrossRef>)

    @Query(
        """
        SELECT g.id, g.name, COUNT(m.userId) AS memberCount
        FROM chat_groups g
        INNER JOIN group_members self_member ON self_member.groupId = g.id AND self_member.userId = :userId
        LEFT JOIN group_members m ON m.groupId = g.id
        GROUP BY g.id, g.name
        ORDER BY g.createdAt DESC
        """
    )
    fun observeGroupsForUser(userId: String): Flow<List<GroupPreview>>

    @Query("SELECT * FROM chat_groups WHERE id = :groupId")
    fun observeGroup(groupId: String): Flow<ChatGroup?>

    @Query("SELECT * FROM chat_groups WHERE id = :groupId")
    suspend fun getGroup(groupId: String): ChatGroup?

    @Query("SELECT * FROM chat_groups WHERE classCode IS NOT NULL")
    suspend fun getClasses(): List<ChatGroup>

    @Query("SELECT * FROM class_joins ORDER BY createdAt DESC")
    fun observeJoins(): Flow<List<ClassJoin>>

    @Query("SELECT * FROM class_joins")
    suspend fun getJoins(): List<ClassJoin>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJoin(join: ClassJoin)

    @Query("DELETE FROM class_joins WHERE code = :code")
    suspend fun deleteJoin(code: String)

    @Query("SELECT userId FROM group_members WHERE groupId = :groupId")
    fun observeGroupMemberIds(groupId: String): Flow<List<String>>

    @Query(
        "SELECT g.* FROM chat_groups g " +
            "INNER JOIN group_members a ON a.groupId = g.id AND a.userId = :userId " +
            "INNER JOIN group_members b ON b.groupId = g.id AND b.userId = :otherUserId"
    )
    suspend fun getSharedGroups(userId: String, otherUserId: String): List<ChatGroup>

    @Query("SELECT userId FROM group_members WHERE groupId = :groupId")
    suspend fun getGroupMemberIds(groupId: String): List<String>

    @Query("DELETE FROM group_members WHERE groupId = :groupId")
    suspend fun deleteMembersForGroup(groupId: String)

    @Query("DELETE FROM chat_groups WHERE id = :groupId")
    suspend fun deleteGroupById(groupId: String)

    @Transaction
    suspend fun saveGroup(group: ChatGroup, members: List<GroupMemberCrossRef>) {
        insertGroup(group)
        deleteMembersForGroup(group.id)
        insertMembers(members)
    }

    @Transaction
    suspend fun deleteGroup(groupId: String) {
        deleteMembersForGroup(groupId)
        deleteGroupById(groupId)
    }
}

