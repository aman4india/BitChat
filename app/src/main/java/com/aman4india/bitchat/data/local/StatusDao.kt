package com.aman4india.bitchat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aman4india.bitchat.domain.model.Status
import kotlinx.coroutines.flow.Flow

@Dao
interface StatusDao {
    @Query("SELECT * FROM statuses ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Status>>

    @Query("SELECT * FROM statuses WHERE userId = :userId AND createdAt > :since ORDER BY createdAt ASC")
    suspend fun getFrom(userId: String, since: Long): List<Status>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(status: Status)

    @Query("DELETE FROM statuses WHERE userId = :userId")
    suspend fun deleteFrom(userId: String)

    @Query("DELETE FROM statuses WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM statuses WHERE createdAt <= :before")
    suspend fun deleteExpired(before: Long)
}
