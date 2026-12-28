package com.aman4india.bitchat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aman4india.bitchat.domain.model.ChatGroup
import com.aman4india.bitchat.domain.model.ChatMessage
import com.aman4india.bitchat.domain.model.GroupMemberCrossRef
import com.aman4india.bitchat.domain.model.Status
import com.aman4india.bitchat.domain.model.User

@Database(
    entities = [User::class, ChatMessage::class, ChatGroup::class, GroupMemberCrossRef::class, Status::class],
    version = 5,
    exportSchema = false
)
abstract class BitChatDatabase : RoomDatabase() {
    abstract val userDao: UserDao
    abstract val messageDao: MessageDao
    abstract val groupDao: GroupDao
    abstract val statusDao: StatusDao

    companion object {
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `statuses` (`id` TEXT NOT NULL, `userId` TEXT NOT NULL, " +
                        "`text` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
                db.execSQL("ALTER TABLE `chat_groups` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                // Media used to be stored inline. Rows beyond SQLite's 2 MB cursor window cannot be
                // read back at all, and crash the chat that holds them.
                db.execSQL("UPDATE messages SET content = '' WHERE messageType != 'TEXT' AND length(content) > 1000000")
            }
        }
    }
}
