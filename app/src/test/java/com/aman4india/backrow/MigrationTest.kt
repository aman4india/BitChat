package com.aman4india.backrow

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aman4india.backrow.data.local.BackRowDatabase
import com.aman4india.backrow.domain.model.DeliveryStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    @Test
    fun `updating from version 4 keeps the profile, chats and groups`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = context.getDatabasePath("old.db").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            VERSION_4.forEach(old::execSQL)
            old.execSQL("INSERT INTO users VALUES ('me', NULL, 'Aman', 25, '', NULL, 1, 1, 1)")
            old.execSQL("INSERT INTO messages VALUES ('m1', 'p1', 'me', 'Hello', 1, 'TEXT', 'DELIVERED', 'P2P', 0, NULL)")
            old.execSQL(
                "INSERT INTO messages VALUES ('m2', 'p1', 'me', ?, 2, 'IMAGE', 'DELIVERED', 'P2P', 0, NULL)",
                arrayOf("data:image/png;base64," + "A".repeat(3_000_000))
            )
            old.execSQL("INSERT INTO chat_groups VALUES ('g1', 'Trek', 'me', 1)")
            old.execSQL("INSERT INTO group_members VALUES ('g1', 'me'), ('g1', 'p1'), ('g1', 'p2')")
            old.execSQL("INSERT INTO messages VALUES ('m3', 'me', 'p1', 'Unsent', 3, 'TEXT', 'FAILED', 'P2P', 0, NULL)")
            old.execSQL("INSERT INTO messages VALUES ('m4', 'me', 'g1', 'Unsent too', 4, 'TEXT', 'FAILED', 'P2P', 1, 'g1')")
            old.version = 4
        }

        val db = Room.databaseBuilder(context, BackRowDatabase::class.java, "old.db")
            .addMigrations(*BackRowDatabase.MIGRATIONS)
            .build()
        assertEquals("Aman", db.userDao.getLocalUser()?.name)
        assertEquals(listOf("Hello", "", "Unsent"), db.messageDao.getChatMessages("me", "p1").first().map { it.content })
        assertEquals("Trek", db.groupDao.getGroup("g1")?.name)
        assertEquals(listOf("m3", "m4"), db.messageDao.getWaitingFor("p1").map { it.id })
        assertEquals(listOf("m4"), db.messageDao.getWaitingFor("p2").map { it.id })
        assertEquals(DeliveryStatus.PENDING, db.messageDao.getMessage("m3")?.deliveryStatus)
        assertEquals(null, db.userDao.getLocalUser()?.relayKey)
        assertEquals(0, db.userDao.getUnconfirmedFriends().size)
        assertEquals(false, db.userDao.getLocalUser()?.isBlocked)
        assertEquals(null, db.groupDao.getGroup("g1")?.classCode)
        assertEquals(0, db.groupDao.getJoins().size)
        assertEquals(0, db.carriedMessageDao.getAll().size)
        assertEquals(false, db.seenRelayEventDao.contains("x"))
        db.close()
    }

    private companion object {
        val VERSION_4 = listOf(
            "CREATE TABLE `users` (`id` TEXT NOT NULL, `endpointId` TEXT, `name` TEXT NOT NULL, `age` INTEGER NOT NULL, `about` TEXT NOT NULL, `profilePictureUri` TEXT, `shareProfileDuringDiscovery` INTEGER NOT NULL, `isLocalUser` INTEGER NOT NULL, `lastSeen` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE `messages` (`id` TEXT NOT NULL, `senderId` TEXT NOT NULL, `receiverId` TEXT NOT NULL, `content` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `messageType` TEXT NOT NULL, `deliveryStatus` TEXT NOT NULL, `transportType` TEXT NOT NULL, `isGroupMessage` INTEGER NOT NULL, `groupId` TEXT, PRIMARY KEY(`id`))",
            "CREATE TABLE `chat_groups` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `createdByUserId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE `group_members` (`groupId` TEXT NOT NULL, `userId` TEXT NOT NULL, PRIMARY KEY(`groupId`, `userId`))",
            "CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT INTO room_master_table VALUES (42, '2bd6058826955c4feb8e10ecd776b325')"
        )
    }
}
