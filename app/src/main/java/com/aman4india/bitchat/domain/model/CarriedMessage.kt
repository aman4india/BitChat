package com.aman4india.bitchat.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** An encrypted message on its way to someone out of range: our own, or one we carry for others. */
@Entity(tableName = "carried_messages")
data class CarriedMessage(
    @PrimaryKey val eventId: String,
    val recipientKey: String,
    /** The sealed message. Only the recipient can read it. */
    val event: String,
    /** How many phones have carried it, including this one. 0 for our own. */
    val hops: Int,
    val expiresAt: Long,
    val receivedAt: Long,
    /** The chat message inside, when it is our own. */
    val messageId: String? = null
)
