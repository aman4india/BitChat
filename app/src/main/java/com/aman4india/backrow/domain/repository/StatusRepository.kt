package com.aman4india.backrow.domain.repository

import com.aman4india.backrow.domain.model.Status
import kotlinx.coroutines.flow.Flow

interface StatusRepository {
    /** Statuses from the last day, newest first. */
    fun observeRecent(): Flow<List<Status>>
    suspend fun post(text: String)
    suspend fun delete(statusId: String)

    /** Sends this device's current statuses to someone who just connected. */
    suspend fun shareWith(endpointId: String)
    suspend fun receive(status: Status)
    suspend fun removeFrom(userId: String)
    suspend fun removeExpired()
}
