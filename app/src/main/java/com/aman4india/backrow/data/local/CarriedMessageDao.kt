package com.aman4india.backrow.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aman4india.backrow.domain.model.CarriedMessage

@Dao
interface CarriedMessageDao {
    /** Returns -1 if it is already here. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(message: CarriedMessage): Long

    @Query("SELECT * FROM carried_messages ORDER BY receivedAt ASC")
    suspend fun getAll(): List<CarriedMessage>

    /** A copy that took a shorter way can still travel further. */
    @Query("UPDATE carried_messages SET hops = :hops WHERE eventId = :eventId AND hops > :hops")
    suspend fun shortenRoute(eventId: String, hops: Int)

    /** Drops what is too old, and our own messages that were confirmed or deleted. */
    @Query(
        """
        DELETE FROM carried_messages WHERE expiresAt < :now OR (messageId IS NOT NULL AND NOT EXISTS(
            SELECT 1 FROM outbox o JOIN users u ON u.id = o.peerId
            WHERE o.messageId = carried_messages.messageId AND u.relayKey = carried_messages.recipientKey
        ))
        """
    )
    suspend fun deleteFinished(now: Long)

    /** Keeps only the newest [limit] messages that belong to others. */
    @Query(
        """
        DELETE FROM carried_messages WHERE hops > 0 AND eventId NOT IN (
            SELECT eventId FROM carried_messages WHERE hops > 0 ORDER BY receivedAt DESC LIMIT :limit
        )
        """
    )
    suspend fun trimForeign(limit: Int)
}
