package com.aman4india.bitchat.domain.model

import androidx.room.Entity

/**
 * One person who still has to receive one of our messages. It is stored so it survives a restart,
 * and removed only once that person's phone confirms the message arrived.
 */
@Entity(tableName = "outbox", primaryKeys = ["messageId", "peerId"])
data class OutboxEntry(val messageId: String, val peerId: String)
