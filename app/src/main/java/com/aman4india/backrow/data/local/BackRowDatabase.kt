package com.aman4india.backrow.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aman4india.backrow.domain.model.CarriedMessage
import com.aman4india.backrow.domain.model.ChatGroup
import com.aman4india.backrow.domain.model.ChatMessage
import com.aman4india.backrow.domain.model.ClassJoin
import com.aman4india.backrow.domain.model.GroupMemberCrossRef
import com.aman4india.backrow.domain.model.OutboxEntry
import com.aman4india.backrow.domain.model.SeenRelayEvent
import com.aman4india.backrow.domain.model.Status
import com.aman4india.backrow.domain.model.User

@Database(
    entities = [
        User::class, ChatMessage::class, ChatGroup::class, GroupMemberCrossRef::class, Status::class,
        OutboxEntry::class, SeenRelayEvent::class, CarriedMessage::class, ClassJoin::class
    ],
    version = 11,
    exportSchema = false
)
abstract class BackRowDatabase : RoomDatabase() {
    abstract val userDao: UserDao
    abstract val messageDao: MessageDao
    abstract val groupDao: GroupDao
    abstract val statusDao: StatusDao
    abstract val seenRelayEventDao: SeenRelayEventDao
    abstract val carriedMessageDao: CarriedMessageDao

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

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `outbox` (`messageId` TEXT NOT NULL, `peerId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`messageId`, `peerId`))"
                )
                // Messages that never went out used to be marked as failed. Queue them instead.
                val unsent = "m.transportType = 'P2P' AND m.deliveryStatus IN ('PENDING', 'FAILED') " +
                    "AND m.senderId IN (SELECT id FROM users WHERE isLocalUser = 1)"
                db.execSQL(
                    "INSERT INTO outbox SELECT m.id, m.receiverId FROM messages m WHERE m.groupId IS NULL AND $unsent"
                )
                db.execSQL(
                    "INSERT INTO outbox SELECT m.id, g.userId FROM messages m " +
                        "JOIN group_members g ON g.groupId = m.groupId WHERE g.userId != m.senderId AND $unsent"
                )
                db.execSQL("UPDATE messages SET deliveryStatus = 'PENDING' WHERE id IN (SELECT messageId FROM outbox)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `seen_relay_events` (`eventId` TEXT NOT NULL, " +
                        "`seenAt` INTEGER NOT NULL, PRIMARY KEY(`eventId`))"
                )
                db.execSQL("ALTER TABLE `outbox` ADD COLUMN `relayedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `users` ADD COLUMN `relayKey` TEXT")
                db.execSQL("ALTER TABLE `users` ADD COLUMN `relayKeyFromOwner` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `carried_messages` (`eventId` TEXT NOT NULL, " +
                        "`recipientKey` TEXT NOT NULL, `event` TEXT NOT NULL, `hops` INTEGER NOT NULL, " +
                        "`expiresAt` INTEGER NOT NULL, `receivedAt` INTEGER NOT NULL, `messageId` TEXT, " +
                        "PRIMARY KEY(`eventId`))"
                )
                db.execSQL("ALTER TABLE `outbox` ADD COLUMN `bridgedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `users` ADD COLUMN `pendingInvite` TEXT")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `users` ADD COLUMN `isBlocked` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chat_groups` ADD COLUMN `classCode` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `class_joins` (`code` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`hostId` TEXT, `hostKey` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`code`))"
                )
                // Age is gone. Older Android versions can't drop a column, so the table is copied without it.
                db.execSQL(
                    "CREATE TABLE `users_new` (`id` TEXT NOT NULL, `endpointId` TEXT, `name` TEXT NOT NULL, " +
                        "`about` TEXT NOT NULL, `profilePictureUri` TEXT, `shareProfileDuringDiscovery` INTEGER NOT NULL, " +
                        "`isLocalUser` INTEGER NOT NULL, `lastSeen` INTEGER NOT NULL, `relayKey` TEXT, " +
                        "`relayKeyFromOwner` INTEGER NOT NULL DEFAULT 0, `pendingInvite` TEXT, " +
                        "`isBlocked` INTEGER NOT NULL DEFAULT 0, `isContact` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))"
                )
                val kept = "id, endpointId, name, about, profilePictureUri, shareProfileDuringDiscovery, isLocalUser, " +
                    "lastSeen, relayKey, relayKeyFromOwner, pendingInvite, isBlocked"
                db.execSQL("INSERT INTO users_new ($kept, isContact) SELECT $kept, relayKeyFromOwner FROM users")
                db.execSQL("DROP TABLE users")
                db.execSQL("ALTER TABLE users_new RENAME TO users")
            }
        }

        val MIGRATIONS = arrayOf(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
            MIGRATION_10_11)
    }
}
