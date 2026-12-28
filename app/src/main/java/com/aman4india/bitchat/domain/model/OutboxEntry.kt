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
    @ColumnInfo(defaultValue = "0") val relayedAt: Long = 0L
)

/** A text that can go over the internet, because we know the recipient's key. */
data class RelayCandidate(val messageId: String, val peerId: String, val relayKey: String, val endpointId: String?)
