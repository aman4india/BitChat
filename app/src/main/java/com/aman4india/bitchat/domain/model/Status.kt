package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A short text update that is shared with people in range and disappears after a day. */
@Entity(tableName = "statuses")
data class Status(
    @PrimaryKey val id: String,
    val userId: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val LIFETIME_MS = 24 * 60 * 60 * 1000L
        const val MAX_LENGTH = 200
    }
}
