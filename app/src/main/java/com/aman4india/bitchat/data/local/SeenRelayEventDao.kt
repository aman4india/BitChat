package com.aman4india.bitchat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aman4india.bitchat.domain.model.SeenRelayEvent

@Dao
interface SeenRelayEventDao {
    @Query("SELECT EXISTS(SELECT 1 FROM seen_relay_events WHERE eventId = :eventId)")
    suspend fun contains(eventId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: SeenRelayEvent)

    @Query("DELETE FROM seen_relay_events WHERE seenAt < :before")
    suspend fun deleteOlderThan(before: Long)
}
