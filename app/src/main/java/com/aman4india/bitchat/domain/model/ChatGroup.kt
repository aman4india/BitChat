package com.aman4india.bitchat.domain.model

import androidx.room.Entity

@Entity(tableName = "chat_groups")
data class ChatGroup(
    @androidx.room.PrimaryKey val id: String,
    val name: String,
    val createdByUserId: String,
    val createdAt: Long = System.currentTimeMillis()
)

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

