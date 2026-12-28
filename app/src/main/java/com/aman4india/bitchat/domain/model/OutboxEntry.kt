package com.aman4india.bitchat.domain.model

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * One person who still has to receive one of our messages. It is stored so it survives a restart,
 * and removed only once that person's phone confirms the message arrived.
 */
@Entity(tableName = "outbox", primaryKeys = ["messageId", "peerId"])
data class OutboxEntry(
    val messageId: String,
    val peerId: String,
    /** When an internet relay last accepted it, or 0. That doesn't mean it was received. */
    @ColumnInfo(defaultValue = "0") val relayedAt: Long = 0L,
    /** When it was last left for phones nearby to carry, or 0. */
    @ColumnInfo(defaultValue = "0") val bridgedAt: Long = 0L
)

/** A text that can go around instead of directly, because we know the recipient's key. */
data class RemoteCandidate(
    val messageId: String,
    val peerId: String,
    val relayKey: String,
    val endpointId: String?,
    val relayedAt: Long,
    val bridgedAt: Long
)
