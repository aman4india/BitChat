package com.aman4india.backrow.domain.model

import androidx.room.Entity

@Entity(tableName = "chat_groups")
data class ChatGroup(
    @androidx.room.PrimaryKey val id: String,
    val name: String,
    val createdByUserId: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** When the name or members last changed. The newest version wins when two devices sync. */
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = 0L,
    /** The secret that lets people in. Null for an ordinary group. See [ClassCode]. */
    val classCode: String? = null
)

/** Whoever started a class runs it. Once they have left, everyone does. */
fun ChatGroup.isRunBy(userId: String, memberIds: Collection<String>): Boolean =
    createdByUserId == userId || createdByUserId !in memberIds

@Entity(primaryKeys = ["groupId", "userId"], tableName = "group_members")
data class GroupMemberCrossRef(
    val groupId: String,
    val userId: String
)

data class GroupPreview(
    val id: String,
    val name: String,
    val memberCount: Int
)

