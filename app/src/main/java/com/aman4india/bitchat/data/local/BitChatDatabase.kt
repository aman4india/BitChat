package com.aman4india.bitchat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.aman4india.bitchat.domain.model.ChatGroup
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.GroupMemberCrossRef
import com.aman4india.bitchat.domain.model.User

@Database(
    entities = [User::class, ChatMessage::class, ChatGroup::class, GroupMemberCrossRef::class],
    version = 4,
    exportSchema = false
)
abstract class BitChatDatabase : RoomDatabase() {
    abstract val userDao: UserDao
    abstract val messageDao: MessageDao
    abstract val groupDao: GroupDao
}
